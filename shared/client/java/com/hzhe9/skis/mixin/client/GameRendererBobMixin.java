package com.hzhe9.skis.mixin.client;

import com.hzhe9.skis.SkisMod;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.EquipmentSlot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class GameRendererBobMixin {
	@Inject(method = "bobView", at = @At("HEAD"), cancellable = true)
	private void skis$noWalkBob(PoseStack poseStack, float partialTick, CallbackInfo ci) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player != null && SkisMod.isSkiFeet(player.getItemBySlot(EquipmentSlot.FEET))) {
			ci.cancel();
		}
	}
}
