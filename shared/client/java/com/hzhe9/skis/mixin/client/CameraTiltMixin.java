package com.hzhe9.skis.mixin.client;

import com.hzhe9.skis.SnowboardControl;
import net.minecraft.client.Camera;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CameraTiltMixin {
	@Shadow
	private Entity entity;

	@Unique
	private double skis$offsetX;
	@Unique
	private double skis$offsetY;
	@Unique
	private double skis$offsetZ;
	@Unique
	private boolean skis$offsetValid;

	@Inject(method = "alignWithEntity", at = @At("HEAD"))
	private void skis$primeEyeOffset(float partialTick, CallbackInfo ci) {
		this.skis$eyeOffset(partialTick);
	}

	@Unique
	private void skis$eyeOffset(float partialTick) {
		this.skis$offsetValid = false;
		if (!(this.entity instanceof Player player) || !SnowboardControl.isSnowboard(player)) {
			return;
		}
		float tilt = SnowboardControl.tiltValue(player.getId(), partialTick, true);
		if (tilt == 0.0F) {
			return;
		}
		double eye = player.getEyeHeight();
		double rad = Math.toRadians(tilt * SnowboardControl.tiltDegrees());
		double forward = eye * Math.sin(rad);
		double dy = eye * (Math.cos(rad) - 1.0D);
		float bodyYaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
		Vec3 front = SnowboardControl.front(bodyYaw);
		this.skis$offsetX = front.x * forward;
		this.skis$offsetY = dy;
		this.skis$offsetZ = front.z * forward;
		this.skis$offsetValid = true;
	}

	@ModifyArg(
			method = "alignWithEntity",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;setPosition(DDD)V"),
			index = 0
	)
	private double skis$eyeX(double x) {
		return this.skis$offsetValid ? x + this.skis$offsetX : x;
	}

	@ModifyArg(
			method = "alignWithEntity",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;setPosition(DDD)V"),
			index = 1
	)
	private double skis$eyeY(double y) {
		return this.skis$offsetValid ? y + this.skis$offsetY : y;
	}

	@ModifyArg(
			method = "alignWithEntity",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;setPosition(DDD)V"),
			index = 2
	)
	private double skis$eyeZ(double z) {
		return this.skis$offsetValid ? z + this.skis$offsetZ : z;
	}

	@ModifyArg(
			method = "alignWithEntity",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/client/Camera;setPosition(Lnet/minecraft/world/phys/Vec3;)V"
			)
	)
	private Vec3 skis$eyeVec(Vec3 pos) {
		return this.skis$offsetValid
				? pos.add(this.skis$offsetX, this.skis$offsetY, this.skis$offsetZ)
				: pos;
	}
}
