package com.hzhe9.skis.mixin.client;

import com.hzhe9.skis.SkisMod;
import com.hzhe9.skis.client.ShoulderSurfingCompat;
import com.hzhe9.skis.client.SkiViewSmoothing;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class SkiHeadLimitMixin {
	@Inject(method = "turn", at = @At("HEAD"))
	private void skis$beforeTurn(double yRotDelta, double xRotDelta, CallbackInfo ci) {
		if (!((Object) this instanceof LocalPlayer player)) {
			return;
		}
		if (player.isPassenger() || !SkisMod.isSkiMotionActive(player)) {
			return;
		}
		if (ShoulderSurfingCompat.isActive()) {
			return;
		}
		SkiViewSmoothing.turnStart(player);
	}

	@Inject(method = "turn", at = @At("TAIL"))
	private void skis$afterTurn(double yRotDelta, double xRotDelta, CallbackInfo ci) {
		if (!((Object) this instanceof LocalPlayer player)) {
			return;
		}
		if (!SkisMod.isSkiMotionActive(player)) {
			return;
		}
		if (ShoulderSurfingCompat.isActive()) {
			return;
		}
		SkiViewSmoothing.turnEnd(player);
	}
}
