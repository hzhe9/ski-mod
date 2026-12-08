package com.hzhe9.skis.mixin;

import com.hzhe9.skis.SkiAir;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public abstract class LivingEntityJumpMixin {
	@Inject(method = "jumpFromGround()V", at = @At("HEAD"), cancellable = true)
	private void skis$skipVanillaJumpWhenBoarding(CallbackInfo ci) {
		if (!((Object) this instanceof Player player)) {
			return;
		}
		if (SkiAir.tuning(player) == null) {
			return;
		}
		ci.cancel();
	}
}
