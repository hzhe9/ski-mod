package com.hzhe9.skis.mixin.client;

import com.hzhe9.skis.SkisMod;
import com.hzhe9.skis.SnowboardControl;
import com.hzhe9.skis.client.ShoulderSurfingCompat;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LocalPlayer.class)
public abstract class LocalPlayerBoardInputMixin {
	private static final float VANILLA_INPUT_SCALE = 0.98F;

	@Inject(method = "modifyInput", at = @At("RETURN"), cancellable = true)
	private void skis$boardLateralUnderShoulderSurfing(Vec2 move, CallbackInfoReturnable<Vec2> cir) {
		LocalPlayer self = (LocalPlayer) (Object) this;
		if (!ShoulderSurfingCompat.isActive() || !SkisMod.isSkiMotionActive(self)
				|| !SnowboardControl.isSnowboard(self)) {
			return;
		}
		Input keys = self.input.keyPresses;
		double side = SnowboardControl.sideSign(keys);
		if (side == 0.0D) {
			cir.setReturnValue(Vec2.ZERO);
			return;
		}
		Vec2 vanilla = cir.getReturnValue();
		float magnitude = vanilla == null ? 0.0F : vanilla.length();
		if (magnitude <= 1.0E-4F) {
			magnitude = VANILLA_INPUT_SCALE;
		}
		float delta = Mth.wrapDegrees(SnowboardControl.bodyYaw(self.getId(), self.getYRot(), true)
				- self.getYRot()) * Mth.DEG_TO_RAD;
		float amount = (float) side * magnitude;
		cir.setReturnValue(new Vec2(amount * Mth.cos(delta), amount * Mth.sin(delta)));
	}
}
