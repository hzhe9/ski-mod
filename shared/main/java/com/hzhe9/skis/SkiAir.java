package com.hzhe9.skis;

import com.hzhe9.skis.config.SkisConfig;
import com.hzhe9.skis.util.IdMap;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

public final class SkiAir {

	public static final double FULL_TURN_DEGREES = 360.0D;

	public static final double MAX_NET_ANGLE_DEGREES = 3600.0D;

	private static final int LANDING_LOCK_MIN_AIR_TICKS = 3;

	public static final float FLIP_PIVOT_HEIGHT = 1.0F;

	@FunctionalInterface
	public interface LandingListener {
		void landed(double angleDegrees, boolean clean);
	}

	public static final class Tuning {
		private final double[] powerBySpeedLut;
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

		public Tuning(double[] powerBySpeedLut, double jumpMaxHeight,
				int coyoteTicks, int jumpBufferTicks, int jumpCooldownTicks, double maxSpeed,
				double flipMinSpeed,
				double flipDegreesPerTick, int flipHoldDelayTicks, double flipLandingToleranceDegrees,
				double crashSpeedMultiplier, int crashStunTicks, double crashDamageMax,
				double flipLandingBoostMultiplier) {
			if (powerBySpeedLut == null || powerBySpeedLut.length < 2) {
				throw new IllegalArgumentException("powerBySpeedLut 至少要 2 个点（线性插值两端）");
			}
			this.powerBySpeedLut = powerBySpeedLut.clone();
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

		public double jumpPower(double horizontalSpeed) {
			double normalized = maxSpeed <= 0.0D
					? 0.0D
					: Mth.clamp(horizontalSpeed / maxSpeed, 0.0D, 1.0D);
			int last = powerBySpeedLut.length - 1;
			double scaled = normalized * last;
			int index = (int) Math.floor(scaled);
			if (index >= last) {
				return powerBySpeedLut[last];
			}
			double lower = powerBySpeedLut[index];
			return lower + (powerBySpeedLut[index + 1] - lower) * (scaled - index);
		}

		public double jumpMaxHeight() {
			return jumpMaxHeight;
		}

		public int coyoteTicks() {
			return coyoteTicks;
		}

		public int jumpBufferTicks() {
			return jumpBufferTicks;
		}

		public int jumpCooldownTicks() {
			return jumpCooldownTicks;
		}

		public double flipMinSpeed() {
			return flipMinSpeed;
		}

		public double flipDegreesPerTick() {
			return flipDegreesPerTick;
		}

		public int flipHoldDelayTicks() {
			return flipHoldDelayTicks;
		}

		public double flipLandingToleranceDegrees() {
			return flipLandingToleranceDegrees;
		}

		public double crashSpeedMultiplier() {
			return crashSpeedMultiplier;
		}

		public int crashStunTicks() {
			return crashStunTicks;
		}

		public double crashDamageMax() {
			return crashDamageMax;
		}

		public double flipLandingBoostMultiplier() {
			return flipLandingBoostMultiplier;
		}
	}

	private static final class AirState {
		private double angle;
		private double prevAngle;
		private boolean airborne;
		private int holdTicks;
		private boolean flipStarted;
		private boolean jumpedThisAir;
		private int stunTicks;
		private int coyoteTicks;
		private int jumpBufferTicks;
		private int jumpCooldownTicks;
		private int airTicks;
		private boolean prevHoldingJump;
		private boolean wasOnGround = true;
	}

	private static final IdMap<AirState> CLIENT_STATES = new IdMap<>();

	private static final IdMap<AirState> SERVER_STATES = new IdMap<>();

	private SkiAir() {
	}

	public static Tuning tuning(Player player) {
		if (player == null) {
			return null;
		}
		if (SnowboardControl.isSnowboard(player)) {
			return SnowboardControl.airTuning();
		}
		if (SkisMod.isSkiFeet(player.getItemBySlot(EquipmentSlot.FEET))) {
			return AlpineSkiControl.airTuning();
		}
		return null;
	}

	public static boolean tryJump(Player player, Tuning tuning, boolean holdingJump, boolean onGround) {
		if (player == null || tuning == null) {
			return false;
		}
		if (player.getAbilities().flying) {
			return false;
		}
		AirState state = state(player);
		tickTimers(state, tuning, holdingJump, onGround);
		detectLandingEdge(state, tuning, onGround);
		if (!canStartJump(state, tuning, holdingJump, onGround)) {
			return false;
		}
		Vec3 motion = player.getDeltaMovement();
		player.setDeltaMovement(motion.x, tuning.jumpPower(motion.horizontalDistance()), motion.z);
		player.hurtMarked = true;
		player.needsSync = true;
		state.jumpBufferTicks = 0;
		state.jumpCooldownTicks = tuning.jumpCooldownTicks();
		state.coyoteTicks = 0;
		state.jumpedThisAir = true;
		return true;
	}

	private static void tickTimers(AirState state, Tuning tuning, boolean holdingJump, boolean onGround) {
		if (state.jumpCooldownTicks > 0) {
			state.jumpCooldownTicks--;
		}
		if (state.jumpBufferTicks > 0) {
			state.jumpBufferTicks--;
		}
		if (holdingJump && !state.prevHoldingJump) {
			state.jumpBufferTicks = tuning.jumpBufferTicks();
		}
		state.prevHoldingJump = holdingJump;
		if (onGround) {
			state.coyoteTicks = tuning.coyoteTicks();
		} else if (state.coyoteTicks > 0) {
			state.coyoteTicks--;
		}
	}

	private static void detectLandingEdge(AirState state, Tuning tuning, boolean onGround) {
		if (onGround) {
			boolean realLanding = !state.wasOnGround && state.airTicks >= LANDING_LOCK_MIN_AIR_TICKS;
			if (realLanding && (state.jumpedThisAir || state.flipStarted)) {
				state.jumpCooldownTicks = Math.max(state.jumpCooldownTicks, tuning.jumpCooldownTicks());
			}
			if (realLanding) {
				state.jumpedThisAir = false;
			}
			state.airTicks = 0;
		} else {
			state.airTicks = Math.min(state.airTicks + 1, LANDING_LOCK_MIN_AIR_TICKS);
		}
		state.wasOnGround = onGround;
	}

	private static boolean canStartJump(AirState state, Tuning tuning, boolean holdingJump, boolean onGround) {
		if (state.stunTicks > 0) {
			return false;
		}
		if (!onGround && state.holdTicks > tuning.flipHoldDelayTicks()) {
			return false;
		}
		if (!holdingJump && state.jumpBufferTicks <= 0) {
			return false;
		}
		if (state.jumpCooldownTicks > 0) {
			return false;
		}
		if (!canJump(onGround, state)) {
			return false;
		}
		return true;
	}

	private static boolean canJump(boolean onGround, AirState state) {
		return onGround || state.coyoteTicks > 0;
	}

	public static void tickClient(Player player, Tuning tuning, boolean holdingJump, LandingListener listener) {
		if (player == null || tuning == null) {
			return;
		}
		AirState state = state(player);
		state.prevAngle = state.angle;
		if (state.stunTicks > 0) {
			state.stunTicks--;
		}
		if (holdingJump) {
			state.holdTicks++;
		} else {
			state.holdTicks = 0;
		}

		if (player.onGround()) {
			if (state.airborne) {
				landClient(state, tuning, listener);
			}
			state.airborne = false;
			return;
		}

		state.airborne = true;
		if (holdingJump
				&& (state.flipStarted || state.holdTicks > tuning.flipHoldDelayTicks())
				&& state.stunTicks <= 0
				&& player.getDeltaMovement().horizontalDistance() >= tuning.flipMinSpeed()) {
			state.angle = normalizeAngle(state.angle + tuning.flipDegreesPerTick());
			state.flipStarted = true;
		}
	}

	public static void tickServer(Player player, Tuning tuning) {
		if (player == null || tuning == null) {
			return;
		}
		AirState state = state(player);
		if (state.stunTicks > 0) {
			state.stunTicks--;
		}
	}

	public static boolean isCleanLanding(double angleDegrees, Tuning tuning) {
		if (tuning == null || !Double.isFinite(angleDegrees)) {
			return true;
		}
		return Math.abs(uprightOffsetDegrees(angleDegrees)) <= tuning.flipLandingToleranceDegrees;
	}

	public static double uprightOffsetDegrees(double angleDegrees) {
		double a = angleDegrees % FULL_TURN_DEGREES;
		if (a > 180.0D) {
			a -= FULL_TURN_DEGREES;
		} else if (a <= -180.0D) {
			a += FULL_TURN_DEGREES;
		}
		return a;
	}

	static double normalizeAngle(double angleDegrees) {
		double a = angleDegrees % FULL_TURN_DEGREES;
		if (a < 0.0D) {
			a += FULL_TURN_DEGREES;
		}
		return a;
	}

	private static void landClient(AirState state, Tuning tuning, LandingListener listener) {
		double angle = state.angle;
		boolean clean = isCleanLanding(angle, tuning);
		state.angle = 0.0D;
		state.prevAngle = 0.0D;
		state.flipStarted = false;
		if (listener != null) {
			listener.landed(angle, clean);
		}
	}

	public static boolean applyLanding(ServerPlayer player, double angleDegrees, Tuning tuning) {
		if (player == null || tuning == null) {
			return true;
		}
		if (!Double.isFinite(angleDegrees)) {
			return true;
		}
		if (player.getAbilities().flying) {
			return true;
		}
		boolean clean = isCleanLanding(angleDegrees, tuning);
		if (clean) {
			boostFlipLanding(player, angleDegrees, tuning);
			return true;
		}
		if (!SkisConfig.flipPenalty()) {
			return false;
		}
		Vec3 motion = player.getDeltaMovement();
		double before = motion.horizontalDistance();
		player.setDeltaMovement(motion.x * tuning.crashSpeedMultiplier, Math.min(motion.y, 0.0D),
				motion.z * tuning.crashSpeedMultiplier);
		player.hurtMarked = true;
		SkiGlide.applyCrashMomentum(player);
		SkiGlide.startLandingAdjust(player, before * tuning.crashSpeedMultiplier - before);
		if (tuning.crashDamageMax() > 0.0D) {
			double missing = Math.abs(uprightOffsetDegrees(angleDegrees)) / 180.0D;
			player.hurtServer(player.level(), player.damageSources().generic(),
					(float) (missing * tuning.crashDamageMax()));
		}
		return false;
	}

	private static void boostFlipLanding(ServerPlayer player, double angleDegrees, Tuning tuning) {
		double multiplier = tuning.flipLandingBoostMultiplier();
		if (!(multiplier > 1.0D) || !SkisConfig.flipReward()) {
			return;
		}
		if (Math.abs(uprightOffsetDegrees(angleDegrees)) < 1.0E-9D) {
			return;
		}
		Vec3 motion = player.getDeltaMovement();
		double before = Math.sqrt(motion.x * motion.x + motion.z * motion.z);
		if (before < 1.0E-6D) {
			return;
		}
		double after = before * multiplier;
		double scale = after / before;
		player.setDeltaMovement(motion.x * scale, motion.y, motion.z * scale);
		player.hurtMarked = true;
		SkiGlide.startLandingAdjust(player, after - before);
	}
	public static float angleDegrees(int entityId, float partialTick) {
		AirState state = CLIENT_STATES.get(entityId);
		if (state == null) {
			return 0.0F;
		}
		double prev = state.prevAngle;
		if (state.angle < prev) {
			prev -= FULL_TURN_DEGREES;
		}
		return Mth.lerp(partialTick, (float) prev, (float) state.angle);
	}

	public static boolean isAirborneFromJump(int entityId) {
		AirState state = CLIENT_STATES.get(entityId);
		return state != null && state.jumpedThisAir;
	}

	public static boolean isFlipping(int entityId) {
		AirState state = CLIENT_STATES.get(entityId);
		return state != null && state.angle != 0.0D;
	}

	public static float airPoseBlend(int entityId) {
		AirState state = CLIENT_STATES.get(entityId);
		return state != null && state.jumpedThisAir ? 1.0F : 0.0F;
	}

	public static boolean isStunned(int entityId) {
		AirState client = CLIENT_STATES.get(entityId);
		if (client != null && client.stunTicks > 0) {
			return true;
		}
		AirState server = SERVER_STATES.get(entityId);
		return server != null && server.stunTicks > 0;
	}

	public static void forgetClient(int entityId) {
		CLIENT_STATES.remove(entityId);
	}

	public static void forgetServer(int entityId) {
		SERVER_STATES.remove(entityId);
	}

	public static void forgetAllClient() {
		CLIENT_STATES.clear();
	}

	private static AirState state(Player player) {
		IdMap<AirState> states = player.level().isClientSide() ? CLIENT_STATES : SERVER_STATES;
		int entityId = player.getId();
		AirState state = states.get(entityId);
		if (state == null) {
			state = new AirState();
			states.put(entityId, state);
		}
		return state;
	}
}
