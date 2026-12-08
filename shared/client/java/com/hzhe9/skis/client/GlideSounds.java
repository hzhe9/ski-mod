package com.hzhe9.skis.client;

import com.hzhe9.skis.SkiAir;
import com.hzhe9.skis.util.IdMap;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

public final class GlideSounds {
	private static final SoundEvent SNOW_SOUND = SoundEvents.SNOW_STEP;
	private static final int SNOW_INTERVAL_BASE = 8;
	private static final double SNOW_INTERVAL_PER_SPEED = 5.0D;
	private static final int SNOW_INTERVAL_MIN = 4;
	private static final float SNOW_VOLUME_BASE = 0.12F;
	private static final float SNOW_VOLUME_PER_SPEED = 0.5F;
	private static final float SNOW_VOLUME_MAX = 0.7F;
	private static final float SNOW_PITCH_BASE = 0.95F;
	private static final float SNOW_PITCH_PER_SPEED = 0.25F;
	private static final double MIN_SPEED = 0.10D;
	private static final double GROUND_RANGE = 1.5D;

	private static final double CULL_DISTANCE_SQR = 1024.0D;

	private static final IdMap<Integer> SNOW_TIMER = new IdMap<>();

	private GlideSounds() {
	}

	public static void tick(Minecraft client) {
		ClientLevel level = client.level;
		if (level == null) {
			return;
		}
		if (client.isPaused()) {
			silence();
			return;
		}
		Vec3 camera = client.gameRenderer.getMainCamera().getPosition();
		for (Player player : level.players()) {
			int id = player.getId();
			if (player.distanceToSqr(camera) > CULL_DISTANCE_SQR) {
				SNOW_TIMER.remove(id);
				continue;
			}
			if (!GlideAudioGate.isGliding(player, MIN_SPEED, GROUND_RANGE)) {
				SNOW_TIMER.remove(id);
				continue;
			}
			if (SkiAir.isAirborneFromJump(id)) {
				SNOW_TIMER.remove(id);
				continue;
			}
			int timer = SNOW_TIMER.getOrDefault(id, 0) - 1;
			if (timer <= 0) {
				playSnow(level, player);
				timer = snowInterval(player.getDeltaMovement().horizontalDistance());
			}
			SNOW_TIMER.put(id, timer);
		}
	}

	private static void silence() {
		SNOW_TIMER.clear();
	}

	private static int snowInterval(double speed) {
		int interval = (int) Math.round(SNOW_INTERVAL_BASE - speed * SNOW_INTERVAL_PER_SPEED);
		return Mth.clamp(interval, SNOW_INTERVAL_MIN, SNOW_INTERVAL_BASE);
	}

	private static void playSnow(ClientLevel level, Player player) {
		double speed = Math.min(player.getDeltaMovement().horizontalDistance(), 1.0D);
		float volume = (float) Math.min(SNOW_VOLUME_BASE + speed * SNOW_VOLUME_PER_SPEED, SNOW_VOLUME_MAX);
		float pitch = SNOW_PITCH_BASE + (float) speed * SNOW_PITCH_PER_SPEED;
		level.playLocalSound(player.getX(), player.getY(), player.getZ(), SNOW_SOUND, SoundSource.PLAYERS,
				volume, pitch, false);
	}
}
