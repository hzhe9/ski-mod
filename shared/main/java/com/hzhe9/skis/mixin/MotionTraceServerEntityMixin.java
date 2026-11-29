package com.hzhe9.skis.mixin;

import com.hzhe9.skis.SkisMod;
import com.hzhe9.skis.SnowboardControl;

import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * <b>只读追踪（前缀 {@code skis-motion-trace-srv}，定位完随日志一起删）</b>：服务端<b>发包那一刻</b> ——
 * {@code ServerEntity#sendChanges()} 的 HEAD。{@code sendChanges} 是实体 tick 里
 * {@code hurtMarked → ClientboundSetEntityMotionPacket} 的发送点，这里打的速度就是<b>发出去的那一份</b>：
 * 与服务端日志里「自己掰完的值」一比，就知道是服务端在掰完、发之前又被写回，还是客户端那头的问题。
 *
 * <p><b>只读</b>：不 cancel、不改速度、不写任何表。只在 {@code entity} 是 {@code ServerPlayer}、
 * 是双板（{@code !SnowboardControl.isSnowboard}）、且 {@link SkisMod#isSkiMotionActive} 为真时打。
 * 字段固定：{@code send, velAngle(%.1f), speed(%.3f), hurtMarked}（{@code 1/0}，读 {@code player.hurtMarked}）。
 */
@Mixin(ServerEntity.class)
public abstract class MotionTraceServerEntityMixin {
	@Shadow
	@Final
	private Entity entity;

	@Inject(method = "sendChanges", at = @At("HEAD"))
	private void skis$traceSendChanges(CallbackInfo ci) {
		if (!(this.entity instanceof ServerPlayer player)) {
			return;
		}
		if (SnowboardControl.isSnowboard(player) || !SkisMod.isSkiMotionActive(player)) {
			return;
		}
		Vec3 motion = player.getDeltaMovement();
		float velAngle = (float) Math.toDegrees(Math.atan2(-motion.x, motion.z));
		float speed = (float) motion.horizontalDistance();
		SkisMod.LOGGER.info(String.format(java.util.Locale.ROOT,
				"[skis-motion-trace-srv] send, velAngle(%.1f), speed(%.3f), hurtMarked(%d)",
				velAngle, speed, player.hurtMarked ? 1 : 0));
	}
}
