package com.hzhe9.skis.mixin.client;

import com.hzhe9.skis.AlpineSkiControl;
import com.hzhe9.skis.SkiAir;
import com.hzhe9.skis.SkisMod;
import com.hzhe9.skis.SnowboardControl;
import com.hzhe9.skis.client.SkisClient;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LocalPlayer.class)
public abstract class LocalPlayerJumpMixin {
	@Inject(method = "aiStep", at = @At("HEAD"))
	private void skis$jumpBeforeTravel(CallbackInfo ci) {
		LocalPlayer self = (LocalPlayer) (Object) this;
		boolean holdingJump = self.input != null && self.input.jumping;
		SkiAir.tryJump(self, SkiAir.tuning(self), holdingJump, self.onGround());
		if (SkisMod.isSkiMotionActive(self)) {
			SkisClient.recordTickStart(self);
		}
		if (!SnowboardControl.isSnowboard(self) && SkisMod.isSkiMotionActive(self)) {
			AlpineSkiControl.applyBrake(self, SkisClient.keysOf(self));
		}
		if (!SnowboardControl.isSnowboard(self) && SkisMod.isSkiMotionActive(self)) {
			AlpineSkiControl.alignVelocity(self, SkisClient.keysOf(self));
		}
	}

	@Inject(method = "aiStep", at = @At("RETURN"))
	private void skis$brakeRampAfterTravel(CallbackInfo ci) {
		LocalPlayer self = (LocalPlayer) (Object) this;
		if (SkisMod.isSkiMotionActive(self)) {
			SkisClient.tickBrakeAfterTravel(self);
		}
	}
}
