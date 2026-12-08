package com.hzhe9.skis.mixin.client;

import com.hzhe9.skis.AlpineSkiControl;
import com.hzhe9.skis.SkisMod;
import com.hzhe9.skis.SnowboardControl;
import com.hzhe9.skis.client.ShoulderSurfingCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientInput.class)
public abstract class ClientInputMixin {
	@Inject(method = "getMoveVector", at = @At("RETURN"), cancellable = true)
	private void skis$boardMove(CallbackInfoReturnable<Vec2> cir) {
		LocalPlayer player = Minecraft.getInstance().player;
		Vec2 move = cir.getReturnValue();
		if (player == null || move == null) {
			return;
		}
		if (!SkisMod.isSkiMotionActive(player)) {
			return;
		}
		if (!SnowboardControl.isSnowboard(player)) {
			Input keys = player.input == null ? null : player.input.keyPresses;
			if (AlpineSkiControl.isBrakingInput(player, keys) || AlpineSkiControl.isBrakeHolding(player)) {
				cir.setReturnValue(Vec2.ZERO);
				return;
			}
			float delta = (AlpineSkiControl.bodyYaw(player.getId(), player.getYRot(), true) - player.getYRot())
					* Mth.DEG_TO_RAD;
			cir.setReturnValue(new Vec2(-move.y * Mth.sin(delta), move.y * Mth.cos(delta)));
			return;
		}
		//
		if (SnowboardControl.isBrakingInput(player, player.input == null ? null : player.input.keyPresses, true)) {
			cir.setReturnValue(Vec2.ZERO);
			return;
		}
		if (ShoulderSurfingCompat.isActive()) {
			return;
		}
		if (move.x == 0.0F) {
			cir.setReturnValue(Vec2.ZERO);
			return;
		}
		float delta = (SnowboardControl.bodyYaw(player.getId(), player.getYRot(), true) - player.getYRot())
				* Mth.DEG_TO_RAD;
		cir.setReturnValue(new Vec2(move.x * Mth.cos(delta), move.x * Mth.sin(delta)));
	}
}
