package com.hzhe9.skis;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

public final class SnowLanding {
	public static final int SNOW_GRACE_TICKS = 60;

	private static final int MAX_ENTRIES = 64;

	private static final Map<Integer, Long> LAST_SNOW_TICK = new ConcurrentHashMap<>();

	private SnowLanding() {
	}

	public static void onServerTickEnd(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Integer id = player.getId();
			if (!SkisMod.isSkiFeet(player.getItemBySlot(EquipmentSlot.FEET))) {
				LAST_SNOW_TICK.remove(id);
				continue;
			}
			if (player.onGround() && SkiGlide.isSnowLanding(player.level(), player.blockPosition())) {
				LAST_SNOW_TICK.put(id, player.level().getGameTime());
			}
		}
		if (LAST_SNOW_TICK.size() > MAX_ENTRIES) {
			LAST_SNOW_TICK.clear();
		}
	}

	public static void onDisconnect(ServerPlayer player) {
		LAST_SNOW_TICK.remove(player.getId());
	}

	public static void onRespawn(ServerPlayer newPlayer, ServerPlayer oldPlayer) {
		LAST_SNOW_TICK.remove(newPlayer.getId());
		if (oldPlayer != null) {
			LAST_SNOW_TICK.remove(oldPlayer.getId());
		}
	}

	public static boolean allowDamage(LivingEntity entity, DamageSource source, float amount) {
		if (!(entity instanceof Player player)) {
			return true;
		}
		if (!SkisMod.isSkiFeet(player.getItemBySlot(EquipmentSlot.FEET))) {
			return true;
		}
		if (!source.is(DamageTypeTags.IS_FALL)) {
			return true;
		}
		long now = player.level().getGameTime();
		Long last = LAST_SNOW_TICK.get(player.getId());
		boolean recentlyOnSnow = last != null && now - last >= 0L && now - last <= SNOW_GRACE_TICKS;
		if (!SkiGlide.isSnowLanding(player.level(), player.blockPosition()) && !recentlyOnSnow) {
			return true;
		}
		player.resetFallDistance();
		return false;
	}
}
