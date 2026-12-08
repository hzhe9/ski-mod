package com.hzhe9.skis.mixin;

import com.hzhe9.skis.SkisMod;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class EntityStartRidingMixin {
	@Inject(method = "startRiding(Lnet/minecraft/world/entity/Entity;ZZ)Z", at = @At("HEAD"), cancellable = true)
	private void skis$noRidingWhenBoarded(Entity vehicle, boolean force, boolean suppressMove,
			CallbackInfoReturnable<Boolean> cir) {
		if (force) {
			return;
		}
		if (!((Object) this instanceof ServerPlayer player)) {
			return;
		}
		if (!SkisMod.isSkiFeet(player.getItemBySlot(EquipmentSlot.FEET))) {
			return;
		}
		cir.setReturnValue(false);
		SkisMod.notifyNoRiding(player);
	}
}
