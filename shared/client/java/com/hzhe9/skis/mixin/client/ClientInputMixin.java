package com.hzhe9.skis.mixin.client;

import com.hzhe9.skis.AlpineSkiControl;
import com.hzhe9.skis.SkisMod;
import com.hzhe9.skis.SnowboardControl;
import com.hzhe9.skis.client.ShoulderSurfingCompat;
import com.hzhe9.skis.client.SkisClient;
import com.hzhe9.skis.util.SkiKeys;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardInput.class)
public abstract class ClientInputMixin {
	@Inject(method = "tick(ZF)V", at = @At("RETURN"))
	private void skis$boardMove(boolean isMovingSlowly, float sneakSpeed, CallbackInfo ci) {
		LocalPlayer player = Minecraft.getInstance().player;
		Input input = (Input) (Object) this;
		if (player == null || player.input != input) {
			return;
		}
		if (!SkisMod.isSkiMotionActive(player)) {
			return;
		}
		float moveX = input.leftImpulse;
		float moveY = input.forwardImpulse;
		if (!SnowboardControl.isSnowboard(player)) {
			SkiKeys keys = SkisClient.keysOf(player);
			if (AlpineSkiControl.isBrakingInput(player, keys) || AlpineSkiControl.isBrakeHolding(player)) {
				input.leftImpulse = 0.0F;
				input.forwardImpulse = 0.0F;
				return;
			}
			float delta = (AlpineSkiControl.bodyYaw(player.getId(), player.getYRot(), true) - player.getYRot())
					* Mth.DEG_TO_RAD;
			input.leftImpulse = -moveY * Mth.sin(delta);
			input.forwardImpulse = moveY * Mth.cos(delta);
			return;
		}
		if (SnowboardControl.isBrakingInput(player, SkisClient.keysOf(player), true)) {
			input.leftImpulse = 0.0F;
			input.forwardImpulse = 0.0F;
			return;
		}
		if (ShoulderSurfingCompat.isActive()) {
			return;
		}
		if (moveX == 0.0F) {
			input.leftImpulse = 0.0F;
			input.forwardImpulse = 0.0F;
			return;
		}
		float delta = (SnowboardControl.bodyYaw(player.getId(), player.getYRot(), true) - player.getYRot())
				* Mth.DEG_TO_RAD;
		input.leftImpulse = moveX * Mth.cos(delta);
		input.forwardImpulse = moveX * Mth.sin(delta);
	}
}
