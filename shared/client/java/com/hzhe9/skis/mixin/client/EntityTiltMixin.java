package com.hzhe9.skis.mixin.client;

import com.hzhe9.skis.SkisMod;
import com.hzhe9.skis.SkiAir;
import com.hzhe9.skis.SnowboardControl;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
public abstract class EntityTiltMixin {
	@Inject(method = "setupRotations", at = @At("TAIL"))
	private void skis$boardTilt(
			LivingEntityRenderState state, PoseStack poseStack, float bodyRot, float scale, CallbackInfo ci) {
		if (!(state instanceof AvatarRenderState avatar)
				|| !SkisMod.isSkiFeet(avatar.feetEquipment)) {
			return;
		}
		if (avatar.feetEquipment.getItem() == SkisMod.SNOWBOARD) {
			float tilt = SnowboardControl.tiltValue(avatar.id, true);
			if (tilt != 0.0F) {
				poseStack.mulPose(Axis.XP.rotationDegrees(-tilt * SnowboardControl.tiltDegrees()));
			}
		}
		float flip = SkiAir.angleDegrees(avatar.id, partialTick());
		if (flip == 0.0F) {
			return;
		}
		poseStack.translate(0.0D, SkiAir.FLIP_PIVOT_HEIGHT, 0.0D);
		poseStack.mulPose(Axis.XP.rotationDegrees(flip));
		poseStack.translate(0.0D, -SkiAir.FLIP_PIVOT_HEIGHT, 0.0D);
	}

	private static float partialTick() {
		return Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false);
	}
}
