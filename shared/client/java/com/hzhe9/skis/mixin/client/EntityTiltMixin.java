package com.hzhe9.skis.mixin.client;

import com.hzhe9.skis.SkiAir;
import com.hzhe9.skis.SkisMod;
import com.hzhe9.skis.SnowboardControl;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
public abstract class EntityTiltMixin {
	@Inject(method = "setupRotations", at = @At("TAIL"))
	private void skis$boardTilt(LivingEntity entity, PoseStack poseStack, float ageInTicks,
			float rotationYaw, float partialTick, CallbackInfo ci) {
		if (!(entity instanceof Player player)) {
			return;
		}
		ItemStack feet = player.getItemBySlot(EquipmentSlot.FEET);
		if (!SkisMod.isSkiFeet(feet)) {
			return;
		}
		if (feet.getItem() == SkisMod.SNOWBOARD) {
			float tilt = SnowboardControl.tiltValue(player.getId(), true);
			if (tilt != 0.0F) {
				poseStack.mulPose(Axis.XP.rotationDegrees(-tilt * SnowboardControl.tiltDegrees()));
			}
		}
		float flip = SkiAir.angleDegrees(player.getId(), partialTick);
		if (flip == 0.0F) {
			return;
		}
		poseStack.translate(0.0D, SkiAir.FLIP_PIVOT_HEIGHT, 0.0D);
		poseStack.mulPose(Axis.XP.rotationDegrees(flip));
		poseStack.translate(0.0D, -SkiAir.FLIP_PIVOT_HEIGHT, 0.0D);
	}
}
