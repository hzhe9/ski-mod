package com.hzhe9.skis;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

public final class SkiBoost {
	private static final double ADD = 0.06D;
	private static final double MIN_PEAK = 0.32D;
	private static final int DURATION_TICKS = 60;
	private static final double CURVE = 1.0D;
	private static final int MAX_ENTRIES = 64;

	private static final Map<Integer, Boost> ACTIVE = new ConcurrentHashMap<>();
	private static final Map<Integer, Integer> PENDING = new ConcurrentHashMap<>();
	private static final int DELAY_TICKS = 5;

	private record Boost(Vec3 direction, double from, double peak, int ticksLeft) {
	}

	private SkiBoost() {
	}

	public static void onServerTickEnd(MinecraftServer server) {
		if (ACTIVE.isEmpty() && PENDING.isEmpty()) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.getAbilities().flying) {
				PENDING.remove(player.getId());
				ACTIVE.remove(player.getId());
				continue;
			}
			if (!SkisMod.isSkiFeet(player.getItemBySlot(EquipmentSlot.FEET))) {
				PENDING.remove(player.getId());
				ACTIVE.remove(player.getId());
				continue;
			}
			if (AlpineSkiControl.isBrakingInput(player, player.getLastClientInput())
					|| SkiGlide.isHoldingBrake(player.getId())
					|| AlpineSkiControl.isBrakeHolding(player)) {
				PENDING.remove(player.getId());
				ACTIVE.remove(player.getId());
				continue;
			}
			Integer pending = PENDING.get(player.getId());
			if (pending != null) {
				if (pending <= 1) {
					PENDING.remove(player.getId());
					applyBurst(player);
				} else {
					PENDING.put(player.getId(), pending - 1);
				}
			}

			Boost boost = ACTIVE.get(player.getId());
			if (boost == null) {
				continue;
			}
			if (boost.ticksLeft() <= 0) {
				ACTIVE.remove(player.getId());
				continue;
			}

			double progress = 1.0D - boost.ticksLeft() / (double) DURATION_TICKS;   // 0 → 1
			double speed = Math.min(
					boost.from() + (boost.peak() - boost.from()) * Math.pow(1.0D - progress, CURVE),
					GlideSteering.maxGlideSpeed(player));

			Vec3 direction = GlideSteering.steer(boost.direction(), player);

			Vec3 motion = player.getDeltaMovement();
			player.setDeltaMovement(direction.x * speed, motion.y, direction.z * speed);
			player.hurtMarked = true;

			ACTIVE.put(player.getId(), new Boost(direction, boost.from(), boost.peak(), boost.ticksLeft() - 1));
		}
		if (ACTIVE.size() > MAX_ENTRIES) {
			ACTIVE.clear();
		}
		if (PENDING.size() > MAX_ENTRIES) {
			PENDING.clear();
		}
	}

	public static void onDisconnect(ServerPlayer player) {
		int id = player.getId();
		PENDING.remove(id);
		ACTIVE.remove(id);
	}

	public static void burst(Player player) {
		if (player.getAbilities().flying) {
			return;
		}
		if (!SkisMod.isSkiFeet(player.getItemBySlot(EquipmentSlot.FEET))) {
			return;
		}
		if (SnowboardControl.isSnowboard(player)) {
			return;
		}
		PENDING.put(player.getId(), DELAY_TICKS);
	}

	private static void applyBurst(ServerPlayer player) {
		Vec3 motion = player.getDeltaMovement();
		Vec3 horizontal = new Vec3(motion.x, 0.0D, motion.z);
		double current = horizontal.length();

		Vec3 desired = GlideSteering.desiredDirection(player);
		Vec3 direction = desired != null ? desired
				: (current > 0.01D ? horizontal.normalize() : horizontalLook(player));

		double peak = Math.min(Math.max(current + ADD, MIN_PEAK), GlideSteering.maxGlideSpeed(player));
		player.setDeltaMovement(direction.x * peak, motion.y, direction.z * peak);
		player.hurtMarked = true;

		ACTIVE.put(player.getId(), new Boost(direction, current, peak, DURATION_TICKS));
	}

	private static Vec3 horizontalLook(Player player) {
		Vec3 look = player.getLookAngle();
		Vec3 horizontal = new Vec3(look.x, 0.0D, look.z);
		return horizontal.length() > 0.01D ? horizontal.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
	}
}
