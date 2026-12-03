package com.hzhe9.skis.mixin.client;

import com.hzhe9.skis.SkisMod;
import com.hzhe9.skis.SnowboardControl;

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
 * <b>收到速度包时保留客户端自己的水平方向（双板）或整份速度（刹车段，两块板）。</b>
 *
 * <p>为什么必须这样做：{@code ClientboundSetEntityMotionPacket} 是服务端 {@code hurtMarked} 触发的
 * <b>整份速度覆盖</b>（{@code Entity#lerpMotion}）。服务端手里那份双板速度方向会长期不前进（恒定在某个角度），
 * 而它几乎每 tick 都把这份死值整份下发 —— 客户端在 {@code aiStep} 里做的回正（每 tick 转几度）
 * 都会被这个包原样盖回去。
 *
 * <p>因此本注入<b>只改方向、不改大小</b>：HEAD 记下本机玩家当前的水平单位方向；RETURN（原版已把
 * {@code deltaMovement} 写成包里的值）再按「客户端方向 × 包里水平模长，y 用包里的」写回。
 * 这样服务端的速度量级 / 竖直分量照旧生效，方向交给客户端自己逐步回正。
 *
 * <p><b>作用范围</b>：只对本机玩家、只在双板（{@code !SnowboardControl.isSnowboard}）、
 * 且 {@link SkisMod#isSkiMotionActive} 为真时生效。<b>单板不走这条路</b>（单板的方向逻辑在
 * {@code SnowboardControl}，不受此包影响）；其它实体的速度包一律不碰。
 *
 * <p><b>1.20.1 的真实签名（javap 确认）</b>：
 * {@code ClientPacketListener#handleSetEntityMotion(ClientboundSetEntityMotionPacket)}（返回 void），
 * 包侧访问器是 {@code getId()}（{@code getXa/getYa/getZa} 是 1/8000 定点整数，本类不用它们 ——
 * 大小与 y 一律从处理后的 {@code getDeltaMovement()} 读）。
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
	/** 包头那一刻的完整速度向量（刹车段整份恢复用，单板 / 双板共用）。 */
	@Unique
	private static Vec3 skis$pendingVelocity = Vec3.ZERO;
	@Unique
	private static boolean skis$pendingVel;

	@Inject(method = "handleSetEntityMotion", at = @At("HEAD"))
	private void skis$captureLocalHeading(ClientboundSetEntityMotionPacket packet, CallbackInfo ci) {
		skis$pendingDir = false;
		skis$pendingVel = false;
		LocalPlayer self = Minecraft.getInstance().player;
		if (self == null || packet.getId() != self.getId()) {
			return;
		}
		if (!SkisMod.isSkiMotionActive(self)) {
			return;
		}
		Vec3 vel = self.getDeltaMovement();
		skis$pendingVelocity = vel;
		skis$pendingVel = true;
		if (SnowboardControl.isSnowboard(self)) {
			return;   // 单板只记整份速度（刹车段用），不做双板那套方向记录
		}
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
		if (self == null || packet.getId() != self.getId()) {
			return;
		}
		if (!SkisMod.isSkiMotionActive(self)) {
			return;
		}
		boolean board = SnowboardControl.isSnowboard(self);
		// 刹车 / 保持段：整份恢复包头那一刻的速度 —— 包只是服务端手里的回声，
		// 套用它会把客户端每 tick 的减速抹平（表现为「刹到某个速度就固定」）。
		com.hzhe9.skis.util.SkiKeys keys = com.hzhe9.skis.client.SkisClient.keysOf(self);
		boolean braking = board
				? SnowboardControl.isBrakingInput(self, keys, true)
				: com.hzhe9.skis.AlpineSkiControl.isBrakingInput(self, keys);
		if (braking || (!board && com.hzhe9.skis.AlpineSkiControl.isBrakeHolding(self))) {
			self.setDeltaMovement(skis$pendingVelocity);
			skis$pendingDir = false;
			return;
		}
		if (board) {
			return;   // 单板不走双板那套方向回正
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
	}
}
