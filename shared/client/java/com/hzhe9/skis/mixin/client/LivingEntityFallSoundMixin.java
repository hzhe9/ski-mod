package com.hzhe9.skis.mixin.client;

import com.hzhe9.skis.client.GlideAudioGate;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class LivingEntityFallSoundMixin {
	@Inject(method = "causeFallDamage", at = @At("HEAD"), cancellable = true)
	private void skis$cancelSnowLanding(double fallDistance, float multiplier, DamageSource source,
			CallbackInfoReturnable<Boolean> cir) {
		LivingEntity self = (LivingEntity) (Object) this;
		if (GlideAudioGate.isBoardedOnSnow(self)) {
			self.resetFallDistance();
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "playBlockFallSound", at = @At("HEAD"), cancellable = true)
	private void skis$silenceLanding(CallbackInfo ci) {
		LivingEntity self = (LivingEntity) (Object) this;
		if (GlideAudioGate.isBoarded(self)) {
			ci.cancel();
		}
	}
}
