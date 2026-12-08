package com.hzhe9.skis.mixin.client;

import com.hzhe9.skis.client.SkiViewSmoothing;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CameraViewSmoothingMixin {
	@Shadow
	private Entity entity;

	@Inject(method = "setup(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/world/entity/Entity;ZZF)V", at = @At("HEAD"))
	private void skis$smoothView(net.minecraft.world.level.BlockGetter level, Entity ignoredEntity,
			boolean detached, boolean thirdPersonReverse, float partialTick, CallbackInfo ci) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null || this.entity != player) {
			return;
		}
		SkiViewSmoothing.frame(player, partialTick);
	}
}
