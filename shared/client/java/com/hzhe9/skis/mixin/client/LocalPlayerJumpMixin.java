package com.hzhe9.skis.mixin.client;

import com.hzhe9.skis.AlpineSkiControl;
import com.hzhe9.skis.SkiAir;
import com.hzhe9.skis.SkisMod;
import com.hzhe9.skis.SnowboardControl;
import com.hzhe9.skis.client.SkisClient;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * <b>起跳冲量写进实体 tick 里（{@code travel()} 之前）</b> —— 原版是「这一 tick 写速度 → 这一 tick 立刻位移」
 * （{@code LivingEntity#aiStep}：jump 段先调 {@code jumpFromGround()}，同方法后面才 {@code travel(input)}）。
 *
 * <p>以前 {@code SkiAir.tryJump} 挂在客户端 {@code END_CLIENT_TICK}：那时玩家已经 tick / 位移完，
 * 冲量要到<b>下一 tick</b> 才生效；而服务端的 {@code hurtMarked → ClientboundSetEntityMotionPacket}
 * （{@code Entity#lerpMotion} 是<b>整份覆盖</b> {@code deltaMovement}）常常在下一 tick 开始前就到了 ——
 * 穿板滑行时按空格看着"完全没反应"就是这个。
 *
 * <p>所以起跳挪到 {@code LocalPlayer#aiStep} 的 {@code HEAD}：它在 {@code super.aiStep()}
 * （＝{@code LivingEntity#aiStep}，起跳 / travel 都在里面）之前，冲量与位移同 tick。
 *
 * <p><b>双板速度方向回正（{@link AlpineSkiControl#alignVelocity(net.minecraft.world.entity.Entity,
 * com.hzhe9.skis.util.SkiKeys)}）也挂在这里</b>，原因同一个坑，都跟服务端速度包的发送时机有关：
 * 服务端发的是实体 tick 里的 {@code ServerEntity#sendChanges}，所以客户端必须在实体 tick 内
 * （travel / 上报位置之前）把方向掰好，这一 tick 的位移与上报的位置才对得上；
 * {@code END_CLIENT_TICK} / {@code START_CLIENT_TICK} 相对那个发送点都晚了一步 ——
 * 每份包带的是回正前的方向，客户端下一 tick 又被写回去。
 *
 * <p>HEAD 处读到的是<b>上一 tick 的键态</b>（{@code input.tick()} 在 aiStep 内部才跑）——
 * 可接受：{@link SkiAir#tryJump} 本来就有 {@code JUMP_BUFFER_TICKS}（5 tick）输入缓冲，晚一 tick 也照发；
 * 回正只用键态里的前进 / 后退判据，晚一 tick 的差别在一两度以内。
 */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerJumpMixin {
	@Inject(method = "aiStep", at = @At("HEAD"))
	private void skis$jumpBeforeTravel(CallbackInfo ci) {
		LocalPlayer self = (LocalPlayer) (Object) this;
		// 1.20.1 的 LocalPlayer.input 是公开字段（jumping = 空格），永不为 null
		boolean holdingJump = self.input != null && self.input.jumping;
		SkiAir.tryJump(self, SkiAir.tuning(self), holdingJump, self.onGround());
		// <b>刹车斜坡起点</b>：无条件记下本 tick 进 aiStep 那一刻（travel 之前）的速度 ——
		// HEAD 处的键态是上一 tick 的，不能拿它判「这一 tick 是否在刹」（实测按下那一 tick 仍判 false）。
		if (SkisMod.isSkiMotionActive(self)) {
			SkisClient.recordTickStart(self);
		}
		// 双板：<b>刹车</b>（按下即线性减速、掉多少留多少）—— 必须先于回正、且都在 travel 之前：
		// ① 回正在刹车 tick 本来就跳过（isBrakingInput），保持段也要跳过（canAlignOnGround 里查保持表），
		//    所以刹车排在前面不会与回正抢速度方向；
		// ② 本机玩家是客户端权威，客户端这一 tick 写下去的速度就是本 tick 真正用于位移的速度 ——
		//    排在 aiStep HEAD 才落在 travel 前面；travel 之后还有一份线性斜坡接管
		//    （SkisClient#tickBrakeAfterTravel，见本类末尾的 RETURN 注入）。
		// 服务端另有一份（SkiGlide.applyMomentumSkis，给其他玩家看 + 管动量账本）。
		// 1.20.1 没有 26.2 的 Input 记录，键态由 LocalPlayer#input 打包成 SkiKeys。
		if (!SnowboardControl.isSnowboard(self) && SkisMod.isSkiMotionActive(self)) {
			AlpineSkiControl.applyBrake(self, SkisClient.keysOf(self));
		}
		// 双板：速度方向朝身体轴线限幅回正 —— 只对本机玩家跑（位置是**客户端权威**，本机速度才是
		// 真正用于位移的那个；服务端那份写入要算出误差才发 SetEntityMotion，客户端撞墙
		// 把方向裁歪时服务端没有误差、不发包，所以这里也必须自己再掰一次（同一份实现）。
		// 1.20.1 没有 26.2 的 {@code Input} 记录，键态由 LocalPlayer#input 打包成 SkiKeys
		// （与发给服务端那份快照同一个工厂 SkisClient#keysOf，判据完全一致）。
		// 单板有自己的 carve 回正（SnowboardControl#alignCarveHeading），这里不碰。
		if (!SnowboardControl.isSnowboard(self) && SkisMod.isSkiMotionActive(self)) {
			AlpineSkiControl.alignVelocity(self, SkisClient.keysOf(self));
		}
	}

	/**
	 * <b>刹车：位移之后的斜坡接管</b>（{@link SkisClient#tickBrakeAfterTravel}，双板 S / W、单板反向 A / D）。
	 *
	 * <p><b>必须在 {@code travel()} 之后</b>：原版 {@code travel()} 每 tick 先按 WASD 推一把、再按地面摩擦
	 * 吃掉约 45% 速度，写在 HEAD（{@code applyBrake} 那一份）的速度同一 tick 就被碾过（实测 0.2951 →
	 * 0.1023 → 0.0194）。RETURN 是这一 tick 的最后一个写点：写下去的速度就是下一 tick 的起点。输入已在
	 * {@code ClientInputMixin} 里整份清零，所以这里写多少就是多少。
	 */
	@Inject(method = "aiStep", at = @At("RETURN"))
	private void skis$brakeRampAfterTravel(CallbackInfo ci) {
		LocalPlayer self = (LocalPlayer) (Object) this;
		// 只本机；两块板都走这一条（单板的反向 A / D 刹车就在里面）
		if (SkisMod.isSkiMotionActive(self)) {
			SkisClient.tickBrakeAfterTravel(self);
		}
	}
}
