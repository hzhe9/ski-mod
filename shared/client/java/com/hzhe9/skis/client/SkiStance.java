package com.hzhe9.skis.client;

public final class SkiStance {
	public static final String THIGH_PART = "skis_thigh";

	public static final float BASE_LEG_X = 1.9F;
	public static final float LEG_SPREAD = 0.9F;

	public static final float BOARD_YAW_DEGREES = 90.0F;
	public static final float BOARD_YAW_RAD = BOARD_YAW_DEGREES * (float) Math.PI / 180.0F;
	public static final float BOARD_LEG_SPREAD = BASE_LEG_X + LEG_SPREAD;

	public static final float SQUAT_LEG_TILT = -0.26F;

	public static final float SQUAT_LEG_TILT_AIR = -0.15F;

	public static final float SQUAT_BODY_LEAN = 0.16F;

	public static final float SQUAT_BODY_LEAN_AIR = 0.08F;

	public static final float SQUAT_HEAD_PITCH = 0.10F;

	private SkiStance() {
	}

	public static float legOffsetX() {
		return BASE_LEG_X + LEG_SPREAD;
	}
}
