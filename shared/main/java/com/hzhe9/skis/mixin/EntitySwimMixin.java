package com.hzhe9.skis.mixin;

import com.hzhe9.skis.SkisMod;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class EntitySwimMixin {
	@Inject(method = "updateSwimming()V", at = @At("HEAD"), cancellable = true)
	private void skis$noSwimmingWhenBoarded(CallbackInfo ci) {
		if (!((Object) this instanceof LivingEntity living)) {
			return;
		}
		if (!SkisMod.isSkiFeet(living.getItemBySlot(EquipmentSlot.FEET))) {
			return;
		}
		if (living.isSwimming()) {
			living.setSwimming(false);
		}
		ci.cancel();
	}
}
