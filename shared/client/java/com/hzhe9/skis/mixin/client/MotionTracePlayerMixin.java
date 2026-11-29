package com.hzhe9.skis.mixin.client;

import com.hzhe9.skis.SkisMod;
import com.hzhe9.skis.SnowboardControl;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * <b>只读追踪（前缀 {@code skis-motion-trace}，定位完随日志一起删）</b>：客户端<b>实体 tick 边界</b> ——
 * {@code LocalPlayer#aiStep()} 的 HEAD 打 {@code aiStep-in}、RETURN 打 {@code aiStep-out}。
 * {@code aiStep} 内部会跑 {@code travel()} 与位置上报，回正也在其中（{@code LocalPlayerJumpMixin} 的 HEAD，
 * 与本类的 HEAD 共存）：本 tick 掰对的方向是不是在同一个方法里又被写回去，看这两行就够。
 *
 * <p><b>只读</b>：不 cancel、不改速度、不写任何表、不动任何状态。只在双板且
 * {@link SkisMod#isSkiMotionActive} 为真时打。字段固定：{@code phase, velAngle(%.1f), speed(%.3f)}。
 */
@Mixin(LocalPlayer.class)
public abstract class MotionTracePlayerMixin {
	@Inject(method = "aiStep", at = @At("HEAD"))
	private void skis$traceAiStepIn(CallbackInfo ci) {
		skis$traceAiStep("aiStep-in");
	}

	@Inject(method = "aiStep", at = @At("RETURN"))
	private void skis$traceAiStepOut(CallbackInfo ci) {
		skis$traceAiStep("aiStep-out");
	}

	private void skis$traceAiStep(String phase) {
		LocalPlayer self = (LocalPlayer) (Object) this;
		if (!SkisMod.isSkiMotionActive(self) || SnowboardControl.isSnowboard(self)) {
			return;
		}
		Vec3 motion = self.getDeltaMovement();
		float velAngle = (float) Math.toDegrees(Math.atan2(-motion.x, motion.z));
		float speed = (float) motion.horizontalDistance();
		SkisMod.LOGGER.info(String.format(java.util.Locale.ROOT,
				"[skis-motion-trace] %s, velAngle(%.1f), speed(%.3f)", phase, velAngle, speed));
	}
}
