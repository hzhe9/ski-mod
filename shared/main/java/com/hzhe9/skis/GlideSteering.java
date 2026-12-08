package com.hzhe9.skis;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;

public final class GlideSteering {
	private static final double STEER_RATE = 0.2D;

	public static double maxGlideSpeed(ServerPlayer player) {
		return SnowboardControl.isSnowboard(player) ? SnowboardControl.maxSpeed() : AlpineSkiControl.maxSpeed();
	}

	private GlideSteering() {
	}

	public static Vec3 steer(Vec3 current, ServerPlayer player) {
		Vec3 desired = desiredDirection(player);
		if (desired == null) {
			return current;
		}
		return current.lerp(desired, STEER_RATE).normalize();
	}

	public static Vec3 desiredDirection(ServerPlayer player) {
		if (!player.onGround()) {
			return null;
		}
		Input input = player.getLastClientInput();
		if (input == null) {
			return null;
		}
		if (SnowboardControl.isSnowboard(player)) {
			return null;
		}
		double forward = (input.forward() ? 1.0D : 0.0D) - (input.backward() ? 1.0D : 0.0D);
		if (AlpineSkiControl.isBrakingInput(player, input) || SkiGlide.isHoldingBrake(player.getId())) {
			return null;
		}
		if (forward == 0.0D && !input.left() && !input.right()) {
			return null;
		}
		double sign = forward == 0.0D ? 1.0D : forward;
		float yaw = AlpineSkiControl.bodyYaw(player.getId(), player.getYRot(), false) * Mth.DEG_TO_RAD;
		return new Vec3(-Mth.sin(yaw) * sign, 0.0D, Mth.cos(yaw) * sign);
	}
}
