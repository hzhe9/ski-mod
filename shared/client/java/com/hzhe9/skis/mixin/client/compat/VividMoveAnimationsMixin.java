package com.hzhe9.skis.mixin.client.compat;

import com.hzhe9.skis.SkisMod;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "com.vividmove.fabric.VividMoveAnimations", remap = false)
public class VividMoveAnimationsMixin {
	@Inject(
		method = "playerAnimationsEnabled(Lnet/minecraft/client/player/AbstractClientPlayer;)Z",
		at = @At("HEAD"),
		cancellable = true,
		require = 0
	)
	private static void skis$disableAnimationsOnSkis(AbstractClientPlayer player, CallbackInfoReturnable<Boolean> cir) {
		try {
			if (player != null && SkisMod.isSkiFeet(player.getItemBySlot(EquipmentSlot.FEET))) {
				cir.setReturnValue(false);
			}
		} catch (Throwable ignored) {
		}
	}
}
