package com.hzhe9.skis.client;

import com.hzhe9.skis.util.IdMap;

public final class SkiState {
	private static final int SWING_TICKS = 12;

	private static final IdMap<Integer> SWING_LEFT = new IdMap<>();

	private SkiState() {
	}

	public static void triggerSwing(int entityId) {
		SWING_LEFT.put(entityId, SWING_TICKS);
	}

	public static void tick() {
		SWING_LEFT.forEach((entityId, left) -> {
			if (left > 1) {
				SWING_LEFT.put(entityId, left - 1);
			} else {
				SWING_LEFT.remove(entityId);
			}
		});
	}

	public static void clear() {
		SWING_LEFT.clear();
	}

	public static int swingLeft(int entityId) {
		return SWING_LEFT.getOrDefault(entityId, 0);
	}

	public static int swingTicks() {
		return SWING_TICKS;
	}
}
