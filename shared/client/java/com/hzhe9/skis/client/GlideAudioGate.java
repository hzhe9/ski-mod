package com.hzhe9.skis.client;

import com.hzhe9.skis.SkiGlide;
import com.hzhe9.skis.SkisMod;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;

public final class GlideAudioGate {
	private GlideAudioGate() {
	}

	public static boolean isBoarded(Entity entity) {
		return entity instanceof Player player && isBoarded(player);
	}

	public static boolean isBoarded(Player player) {
		return SkisMod.isSkiFeet(player.getItemBySlot(EquipmentSlot.FEET));
	}

	public static boolean isBoardedOnSnow(Entity entity) {
		return entity instanceof Player player
				&& isBoarded(player)
				&& SkiGlide.isOnSnow(player);
	}

	public static boolean isGliding(Player player, double minSpeed, double groundRange) {
		if (!SkisMod.isSkiMotionActive(player)) {
			return false;
		}
		if (player.getDeltaMovement().horizontalDistance() < minSpeed) {
			return false;
		}
		return SkiGlide.scanGround(player).snowGap() <= groundRange;
	}
}
