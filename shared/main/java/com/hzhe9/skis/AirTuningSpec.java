package com.hzhe9.skis;

public final class AirTuningSpec {
	public static final int JUMP_CURVE_SAMPLES = 11;

	private final double[] jumpPowerBySpeedLut;
	private final double jumpMaxHeight;
	private final int coyoteTicks;
	private final int jumpBufferTicks;
	private final int jumpCooldownTicks;
	private final double maxSpeed;
	private final double flipMinSpeed;
	private final double flipDegreesPerTick;
	private final int flipHoldDelayTicks;
	private final double flipLandingToleranceDegrees;
	private final double crashSpeedMultiplier;
	private final int crashStunTicks;
	private final double crashDamageMax;
	private final double flipLandingBoostMultiplier;

	public AirTuningSpec(double[] jumpPowerBySpeedLut, double jumpMaxHeight,
			int coyoteTicks, int jumpBufferTicks, int jumpCooldownTicks, double maxSpeed,
			double flipMinSpeed, double flipDegreesPerTick, int flipHoldDelayTicks,
			double flipLandingToleranceDegrees, double crashSpeedMultiplier, int crashStunTicks,
			double crashDamageMax, double flipLandingBoostMultiplier) {
		if (jumpPowerBySpeedLut.length != JUMP_CURVE_SAMPLES) {
			throw new IllegalStateException("JUMP_POWER_BY_SPEED_LUT 应有 " + JUMP_CURVE_SAMPLES + " 点");
		}
		this.jumpPowerBySpeedLut = jumpPowerBySpeedLut;
		this.jumpMaxHeight = jumpMaxHeight;
		this.coyoteTicks = coyoteTicks;
		this.jumpBufferTicks = jumpBufferTicks;
		this.jumpCooldownTicks = jumpCooldownTicks;
		this.maxSpeed = maxSpeed;
		this.flipMinSpeed = flipMinSpeed;
		this.flipDegreesPerTick = flipDegreesPerTick;
		this.flipHoldDelayTicks = flipHoldDelayTicks;
		this.flipLandingToleranceDegrees = flipLandingToleranceDegrees;
		this.crashSpeedMultiplier = crashSpeedMultiplier;
		this.crashStunTicks = crashStunTicks;
		this.crashDamageMax = crashDamageMax;
		this.flipLandingBoostMultiplier = flipLandingBoostMultiplier;
	}

	public SkiAir.Tuning toTuning() {
		return new SkiAir.Tuning(
				jumpPowerBySpeedLut, jumpMaxHeight,
				coyoteTicks, jumpBufferTicks, jumpCooldownTicks, maxSpeed,
				flipMinSpeed, flipDegreesPerTick, flipHoldDelayTicks, flipLandingToleranceDegrees,
				crashSpeedMultiplier, crashStunTicks, crashDamageMax, flipLandingBoostMultiplier);
	}
}
