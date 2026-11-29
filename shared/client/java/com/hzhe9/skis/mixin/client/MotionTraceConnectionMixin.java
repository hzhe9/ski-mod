package com.hzhe9.skis.mixin.client;

import com.hzhe9.skis.SkisMod;
import com.hzhe9.skis.SnowboardControl;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.Connection;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * <b>只读追踪（前缀 {@code skis-motion-trace}，定位完随日志一起删）</b>：
 * 客户端<b>收包队列边界</b> —— {@code Connection#tick()} 的 HEAD 打 {@code pkt-before}、
 * TAIL 打 {@code pkt-after}。{@code tick()} 第一件事就是 {@code flushQueue()}（把网络线程收到的包
 * 在自己线程上跑掉），所以这两行夹住的正好是「本 tick 收到的所有包」的处理过程：
 * 包把 {@code deltaMovement} 写成什么，就看 {@code pkt-before → pkt-after} 之间的变化。
 *
 * <p><b>只读</b>：不 cancel、不改速度、不写任何表。只在 {@code Minecraft#getInstance()#player}
 * 非空、是双板、且 {@link SkisMod#isSkiMotionActive} 为真时打，每 tick 正好两行。
 * 字段固定：{@code phase, velAngle(%.1f), speed(%.3f)}，{@code velAngle} ＝
 * {@code atan2(-motion.x, motion.z)} 度、{@code speed} ＝ 水平速度长度。
 */
@Mixin(Connection.class)
public abstract class MotionTraceConnectionMixin {
	@Inject(method = "tick", at = @At("HEAD"))
	private void skis$tracePacketQueueBefore(CallbackInfo ci) {
		skis$tracePacketQueue("pkt-before");
	}

	@Inject(method = "tick", at = @At("TAIL"))
	private void skis$tracePacketQueueAfter(CallbackInfo ci) {
		skis$tracePacketQueue("pkt-after");
	}

	private static void skis$tracePacketQueue(String phase) {
		LocalPlayer self = Minecraft.getInstance().player;
		if (self == null || !SkisMod.isSkiMotionActive(self) || SnowboardControl.isSnowboard(self)) {
			return;
		}
		Vec3 motion = self.getDeltaMovement();
		float velAngle = (float) Math.toDegrees(Math.atan2(-motion.x, motion.z));
		float speed = (float) motion.horizontalDistance();
		SkisMod.LOGGER.info(String.format(java.util.Locale.ROOT,
				"[skis-motion-trace] %s, velAngle(%.1f), speed(%.3f)", phase, velAngle, speed));
	}
}
