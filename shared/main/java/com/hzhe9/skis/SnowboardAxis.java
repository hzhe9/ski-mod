package com.hzhe9.skis;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

public final class SnowboardAxis {
	public static final ResourceLocation CHANNEL = new ResourceLocation(Constants.MOD_ID, "board_axis");

	private SnowboardAxis() {
	}

	public static void handle(ServerPlayer player, float yaw) {
		if (!Float.isFinite(yaw)) {
			return;
		}
		if (!SkisMod.isSkiMotionActive(player) || !SnowboardControl.isSnowboard(player)) {
			return;
		}
		SnowboardControl.acceptClientAxis(player.getId(), yaw, player.level().getGameTime());
	}
}
