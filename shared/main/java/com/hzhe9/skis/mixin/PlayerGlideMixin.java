package com.hzhe9.skis.mixin;

import com.hzhe9.skis.SkisMod;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
public abstract class PlayerGlideMixin {
	@Inject(method = "tryToStartFallFlying()Z", at = @At("HEAD"), cancellable = true)
	private void skis$noGlideWhenBoarded(CallbackInfoReturnable<Boolean> cir) {
		Player self = (Player) (Object) this;
		if (SkisMod.isSkiFeet(self.getItemBySlot(EquipmentSlot.FEET))) {
			cir.setReturnValue(false);
		}
	}
}
