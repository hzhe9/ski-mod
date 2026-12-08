package com.hzhe9.skis.mixin.client.compat;

import com.hzhe9.skis.SkisMod;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Field;

@Mixin(targets = "com.vividmove.fabric.VividMoveAnimations$PhaseAwarePlayerAnimationController", remap = false)
public class VividMoveAnimationControllerMixin {
	@Unique
	private static Field skis$compatPlayerField;
	@Unique
	private static boolean skis$compatPlayerFieldResolved;

	@Inject(method = "isActive()Z", at = @At("HEAD"), cancellable = true, require = 0)
	private void skis$inactiveOnSkis(CallbackInfoReturnable<Boolean> cir) {
		try {
			AbstractClientPlayer player = skis$playerOf(this);
			if (player != null && SkisMod.isSkiFeet(player.getItemBySlot(EquipmentSlot.FEET))) {
				cir.setReturnValue(false);
			}
		} catch (Throwable ignored) {
		}
	}

	@Unique
	private static AbstractClientPlayer skis$playerOf(Object controller) {
		Field field = skis$compatPlayerField;
		if (!skis$compatPlayerFieldResolved) {
			skis$compatPlayerFieldResolved = true;
			try {
				field = controller.getClass().getDeclaredField("compatibilityPlayer");
				field.setAccessible(true);
				skis$compatPlayerField = field;
			} catch (Throwable ignored) {
				skis$compatPlayerField = null;
				return null;
			}
		}
		if (field == null) {
			return null;
		}
		try {
			return (AbstractClientPlayer) field.get(controller);
		} catch (Throwable ignored) {
			return null;
		}
	}
}
