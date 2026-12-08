package com.hzhe9.skis.mixin;

import com.hzhe9.skis.SkisMod;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class LivingEntityClimbMixin {
	@Inject(method = "onClimbable()Z", at = @At("HEAD"), cancellable = true)
	private void skis$noClimbWhenBoarded(CallbackInfoReturnable<Boolean> cir) {
		if (!((Object) this instanceof Player player)) {
			return;
		}
		if (SkisMod.isSkiFeet(player.getItemBySlot(EquipmentSlot.FEET))) {
			cir.setReturnValue(false);
		}
	}
}
