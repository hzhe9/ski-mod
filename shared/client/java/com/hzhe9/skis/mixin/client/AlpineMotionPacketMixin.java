package com.hzhe9.skis.mixin.client;

import com.hzhe9.skis.AlpineSkiControl;
import com.hzhe9.skis.SkisMod;
import com.hzhe9.skis.SnowboardControl;

import java.util.Locale;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * <b>双板：收到速度包时保留客户端自己的水平方向，只采用包里的速度大小与 y。</b>
 *
 * <p>为什么必须这样做：{@code ClientboundSetEntityMotionPacket} 是服务端 {@code hurtMarked} 触发的
 * <b>整份速度覆盖</b>（{@code Entity#lerpMotion}）。服务端手里那份双板速度方向会长期不前进（恒定在某个角度），
 * 而它几乎每 tick 都把这份死值整份下发 —— 客户端在 END / START / {@code aiStep} 里做的一切回正
 * （每 tick 转几度）都会被这个包原样盖回去，客户端永远回不到正确朝向。已用追踪日志确认该现象。
 *
 * <p>因此本注入<b>只改方向、不改大小</b>：HEAD 记下本机玩家当前的水平单位方向；RETURN（原版已把
 * {@code deltaMovement} 写成包里的值）再按「客户端方向 × 包里水平模长，y 用包里的」写回。
 * 这样服务端的速度量级 / 竖直分量照旧生效，方向交给客户端自己逐步回正。
 *
 * <p><b>例外：刹车 / 保持段</b>（{@link AlpineSkiControl#isBrakingInput} 或
 * {@link AlpineSkiControl#isBrakeHolding}）整份恢复包头那一刻的客户端速度，<b>完全不用包里的值</b> ——
 * 客户端权威下这个包只是本机速度的回声，套用它会把客户端每 tick 的减速抹平（刹到某个速度就固定）。
 *
 * <p><b>作用范围</b>：只对本机玩家、只在双板（{@code !SnowboardControl.isSnowboard}）、
 * 且 {@link SkisMod#isSkiMotionActive} 为真时生效。<b>单板不走这条路</b>（单板的方向逻辑在
 * {@code SnowboardControl}，不受此包影响）；其它实体的速度包一律不碰。
 */
@Mixin(ClientPacketListener.class)
public abstract class AlpineMotionPacketMixin {

	/** 本机玩家当前的水平单位方向（HEAD 记录；RETURN 用后清空，避免串到下一个包）。 */
	@Unique
	private static double skis$pendingDirX;
	@Unique
	private static double skis$pendingDirZ;
	/** 是否有一个已记录、等待 RETURN 消费的方向。 */
	@Unique
	private static boolean skis$pendingDir;
	/**
	 * <b>包头那一刻客户端的完整速度向量</b>（刹车 / 保持段整份恢复用）。
	 *
	 * <p>为什么要存：客户端权威下服务端手里的速度只是本机速度的回声，包里传下来的大小与客户端这一 tick
	 * 刚算好的速度不同步。刹车 / 保持段每秒 tick 的减速（{@code applyBrake}）只在客户端发生，一旦又套用
	 * 包里的值，减速就被抹平 —— 表现为「刹到某个速度就固定不动」。所以这两段一律整份恢复本字段。
	 */
	@Unique
	private static Vec3 skis$pendingVelocity = Vec3.ZERO;
	/** 是否已记下一个等待 RETURN 消费的完整速度向量（与 {@link #skis$pendingDir} 独立：水平速度近 0 时只记速度）。 */
	@Unique
	private static boolean skis$pendingVel;

	@Inject(method = "handleSetEntityMotion", at = @At("HEAD"))
	private void skis$captureLocalHeading(ClientboundSetEntityMotionPacket packet, CallbackInfo ci) {
		skis$pendingDir = false;
		skis$pendingVel = false;
		LocalPlayer self = Minecraft.getInstance().player;
		if (self == null || packet.id() != self.getId()) {
			return;
		}
		if (!SkisMod.isSkiMotionActive(self) || SnowboardControl.isSnowboard(self)) {
			return;
		}
		Vec3 vel = self.getDeltaMovement();
		// 完整速度向量：刹车 / 保持段在 RETURN 里整份恢复，不用包里的任何分量。
		skis$pendingVelocity = vel;
		skis$pendingVel = true;
		double sqr = vel.x * vel.x + vel.z * vel.z;
		if (sqr <= 1.0E-6) {
			return;
		}
		double mag = Math.sqrt(sqr);
		skis$pendingDirX = vel.x / mag;
		skis$pendingDirZ = vel.z / mag;
		skis$pendingDir = true;
	}

	@Inject(method = "handleSetEntityMotion", at = @At("RETURN"))
	private void skis$restoreLocalHeading(ClientboundSetEntityMotionPacket packet, CallbackInfo ci) {
		if (!skis$pendingVel) {
			return;
		}
		skis$pendingVel = false;
		LocalPlayer self = Minecraft.getInstance().player;
		if (self == null || packet.id() != self.getId()) {
			return;
		}
		if (!SkisMod.isSkiMotionActive(self) || SnowboardControl.isSnowboard(self)) {
			return;
		}
		// 刹车 / 保持段：整份恢复包头那一刻的速度，不改写、不缩放、不换方向。
		// 客户端权威下服务端发的移动包只是本机速度的回声，刹车期间应用它会把每 tick 的减速抹掉
		// （净效果是被钉在某个速度上），所以这两段一律不用包里的值。
		if (AlpineSkiControl.isBrakingInput(self, self.input.keyPresses)
				|| AlpineSkiControl.isBrakeHolding(self)) {
			self.setDeltaMovement(skis$pendingVelocity);
			skis$pendingDir = false;
			return;
		}
		if (!skis$pendingDir) {
			return;
		}
		skis$pendingDir = false;
		Vec3 vel = self.getDeltaMovement();
		double mag = Math.sqrt(vel.x * vel.x + vel.z * vel.z);
		if (mag <= 1.0E-6) {
			return;
		}
		self.setDeltaMovement(skis$pendingDirX * mag, vel.y, skis$pendingDirZ * mag);
		// [skis-brake-dbg] 临时诊断（定位后整段删）：只在这一处真的改写后打一行 ——
		// magIn ＝ 包里传下来的水平大小，magOut ＝ 写回后的客户端水平速度，
		// dirKeep ＝ 写回后的方向与包里方向是否基本同向（点积 &gt; 0.999）。
		Vec3 pktMotion = packet.movement();
		double magIn = pktMotion.horizontalDistance();
		Vec3 after = self.getDeltaMovement();
		boolean dirKeep = magIn <= 1.0E-6
				|| (skis$pendingDirX * pktMotion.x + skis$pendingDirZ * pktMotion.z) / magIn > 0.999;
		SkisMod.LOGGER.info(String.format(Locale.ROOT,
				"[skis-brake-dbg] K pkt id=%d magIn=%.4f magOut=%.4f dirKeep=%b",
				packet.id(), magIn, after.horizontalDistance(), dirKeep));
	}
}
