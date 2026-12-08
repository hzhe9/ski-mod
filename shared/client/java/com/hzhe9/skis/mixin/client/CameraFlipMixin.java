package com.hzhe9.skis.mixin.client;

import com.hzhe9.skis.SkiAir;
import com.hzhe9.skis.SkisMod;
import net.minecraft.client.Camera;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CameraFlipMixin {
	@Shadow
	protected abstract void setRotation(float yRot, float xRot);

	@Shadow
	protected abstract void setPosition(double x, double y, double z);

	@Shadow
	public abstract Vec3 getPosition();

	@Shadow
	public abstract float getXRot();

	@Shadow
	public abstract float getYRot();

	@Inject(method = "setup(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/world/entity/Entity;ZZF)V", at = @At("TAIL"))
	private void skis$flipFirstPersonCamera(BlockGetter level, Entity entity, boolean detached, boolean thirdPersonReverse, float partialTick, CallbackInfo ci) {
		Minecraft client = Minecraft.getInstance();
		if (!client.options.getCameraType().isFirstPerson()) {
			return;
		}
		Entity cameraEntity = ((Camera) (Object) this).getEntity();
		if (!(cameraEntity instanceof Player player)
				|| !SkisMod.isSkiFeet(player.getItemBySlot(EquipmentSlot.FEET))) {
			return;
		}
		float flip = SkiAir.angleDegrees(player.getId(), partialTick);
		if (flip == 0.0F) {
			return;
		}
		this.setRotation(this.getYRot(), this.getXRot() - flip);
		this.skis$orbitPosition(player, partialTick, flip);
	}

	private void skis$orbitPosition(Player player, float partialTick, float flip) {
		double pivotX = Mth.lerp(partialTick, player.xo, player.getX());
		double pivotY = Mth.lerp(partialTick, player.yo, player.getY()) + SkiAir.FLIP_PIVOT_HEIGHT;
		double pivotZ = Mth.lerp(partialTick, player.zo, player.getZ());

		double bodyYaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
		double theta = Math.toRadians(bodyYaw);
		double backX = Math.sin(theta);
		double backZ = -Math.cos(theta);

		Vec3 current = this.getPosition();
		double dx = current.x - pivotX;
		double dy = current.y - pivotY;
		double dz = current.z - pivotZ;
		double up = dy;
		double alongBack = dx * backX + dz * backZ;
		double latX = dx - alongBack * backX;
		double latZ = dz - alongBack * backZ;

		double rad = Math.toRadians(flip);
		double cos = Math.cos(rad);
		double sin = Math.sin(rad);
		double newUp = up * cos - alongBack * sin;
		double newBack = up * sin + alongBack * cos;

		this.setPosition(
				pivotX + latX + newBack * backX,
				pivotY + newUp,
				pivotZ + latZ + newBack * backZ);
	}
}
