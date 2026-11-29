package com.hzhe9.skis.mixin.client;

import com.hzhe9.skis.SkisMod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * <b>只读追踪（前缀 {@code skis-motion-trace}，定位完随日志一起删）</b>：客户端<b>收到速度包那一刻</b> ——
 * {@code ClientPacketListener#handleSetEntityMotion} 的 HEAD。{@code ClientboundSetEntityMotionPacket}
 * 是服务端 {@code hurtMarked} 触发的<b>整份覆盖</b>（{@code Entity#lerpMotion}），这里打的是包里的
 * 速度向量（不是玩家的当前速度），所以能直接看出「服务端发出去的方向」与「客户端掰好的方向」差多少。
 *
 * <p><b>只读</b>：不 cancel、不重写包、不动玩家状态。只在包里的 {@code id()} 等于本机玩家
 * {@code getId()} 时打（其它实体的速度包一律不打），不按双板 / 滑行过滤 —— 写回本身发生在哪些 tick 都要看。
 * 字段固定：{@code pkt-motion, velAngle(%.1f), speed(%.3f)}，取自包内水平分量。
 */
@Mixin(ClientPacketListener.class)
public abstract class MotionTraceClientPacketMixin {
	@Inject(method = "handleSetEntityMotion", at = @At("HEAD"))
	private void skis$traceSetEntityMotion(ClientboundSetEntityMotionPacket packet, CallbackInfo ci) {
		LocalPlayer self = Minecraft.getInstance().player;
		if (self == null || packet.id() != self.getId()) {
			return;
		}
		Vec3 movement = packet.movement();
		float velAngle = (float) Math.toDegrees(Math.atan2(-movement.x, movement.z));
		float speed = (float) movement.horizontalDistance();
		SkisMod.LOGGER.info(String.format(java.util.Locale.ROOT,
				"[skis-motion-trace] pkt-motion, velAngle(%.1f), speed(%.3f)", velAngle, speed));
	}
}
