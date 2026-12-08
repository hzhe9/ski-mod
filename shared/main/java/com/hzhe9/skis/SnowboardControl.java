package com.hzhe9.skis;

import com.hzhe9.skis.util.IdMap;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;

public final class SnowboardControl {
	private static final IdMap<Float> BODY_YAW_CLIENT = new IdMap<>();
	private static final IdMap<Float> BODY_YAW_SERVER = new IdMap<>();
	private static final IdMap<Long> CLIENT_AXIS_TICK = new IdMap<>();
	private static final IdMap<Float> TILT_VALUE_CLIENT = new IdMap<>();
	private static final IdMap<Float> TILT_VALUE_SERVER = new IdMap<>();
	private static final IdMap<Float> TILT_PREV_CLIENT = new IdMap<>();
	private static final IdMap<Float> TILT_PREV_SERVER = new IdMap<>();
	private static final IdMap<Integer> TILT_TARGET_CLIENT = new IdMap<>();
	private static final IdMap<Integer> TILT_TARGET_SERVER = new IdMap<>();
	private static final IdMap<Integer> BOARD_SIDE_CLIENT = new IdMap<>();
	private static final IdMap<Integer> BOARD_SIDE_SERVER = new IdMap<>();
	private static final IdMap<Float> HEAD_OFFSET_CLIENT = new IdMap<>();
	private static final IdMap<Float> HEAD_OFFSET_SERVER = new IdMap<>();
	private static final IdMap<Double> CARVE_SPEED_SERVER = new IdMap<>();
	private static final IdMap<Double> CARVE_SPEED_CLIENT = new IdMap<>();
	private static final IdMap<Integer> CARVE_TICKS_SERVER = new IdMap<>();
	private static final IdMap<Integer> CARVE_TICKS_CLIENT = new IdMap<>();
	private static final IdMap<Double> CARVE_PRE_HIT_SPEED = new IdMap<>();
	private static final IdMap<Float> TURN_STEP_SERVER = new IdMap<>();
	private static final IdMap<Float> TURN_STEP_CLIENT = new IdMap<>();
	private static final IdMap<Float> VEER_STEP_CLIENT = new IdMap<>();
	private static final IdMap<Float> VEER_STEP_SERVER = new IdMap<>();
	private static final IdMap<Integer> VEER_KEYS_CLIENT = new IdMap<>();
	private static final IdMap<Integer> VEER_KEYS_SERVER = new IdMap<>();

	private static final float TILT_DEGREES = 15.0F;
	public static final float HEAD_MODEL_LIMIT_DEGREES = 120.0F;
	public static final float SNOWBOARD_HEAD_DEGREES = 90.0F;
	private static final float HEAD_OFFSET_LERP = 0.45F;
	private static final float HEAD_OFFSET_MAX_STEP_DEGREES = 9.0F;
	private static final float HEAD_OFFSET_EPSILON = 0.05F;
	private static final double HEAD_SIDE_MIN_SPEED = 0.05D;
	private static final double HEAD_SIDE_SWITCH_MIN_SPEED = 0.20D;

	private static final double TURN_RADIUS_BLOCKS = 5.0D;
	private static final double TURN_MIN_DEGREES_PER_TICK = 3.0D;
	private static final double TURN_MAX_DEGREES_PER_TICK = 16.0D;
	private static final double ALIGN_BASE_DEGREES_PER_TICK = 5.0D;
	private static final float ALIGN_MAX_STEP_DEGREES = 45.0F;
	public static final double NEAR_GROUND_RANGE = 1.5D;
	private static final double CARVE_HIT_BOOST_MAX = 4.0D;
	private static final double MAX_SPEED = 0.55D;

	private static final double JUMP_MAX_HEIGHT = 1.5D;
	private static final double[] JUMP_POWER_BY_SPEED_LUT = {
			0.204D, 0.301D, 0.351D, 0.383D, 0.408D, 0.430D, 0.446D, 0.460D, 0.473D, 0.484D, 0.496D
	};
	private static final int COYOTE_TICKS = 6;
	private static final int JUMP_BUFFER_TICKS = 5;
	private static final int JUMP_COOLDOWN_TICKS = 10;
	private static final double FLIP_MIN_SPEED = 0.12D;
	private static final double FLIP_DEGREES_PER_TICK = 16.0D;
	private static final int FLIP_HOLD_DELAY_TICKS = 4;
	private static final double FLIP_LANDING_TOLERANCE_DEGREES = 45.0D;
	private static final double CRASH_SPEED_MULTIPLIER = 0.5D;
	private static final int CRASH_STUN_TICKS = 20;
	private static final double CRASH_DAMAGE_MAX = 4.0D;
	private static final double FLIP_LANDING_BOOST = 1.30D;

	private static final SkiAir.Tuning AIR_TUNING = new AirTuningSpec(
			JUMP_POWER_BY_SPEED_LUT, JUMP_MAX_HEIGHT,
			COYOTE_TICKS, JUMP_BUFFER_TICKS, JUMP_COOLDOWN_TICKS, MAX_SPEED,
			FLIP_MIN_SPEED, FLIP_DEGREES_PER_TICK, FLIP_HOLD_DELAY_TICKS, FLIP_LANDING_TOLERANCE_DEGREES,
			CRASH_SPEED_MULTIPLIER, CRASH_STUN_TICKS, CRASH_DAMAGE_MAX, FLIP_LANDING_BOOST).toTuning();

	private static final double FALL_GAIN_PER_BLOCK = 0.15D;
	private static final double FALL_GAIN_PER_TICK_MAX = 0.3D;

	private static final double AIR_GRAVITY_MULTIPLIER = 0.95D;
	private static final double MOMENTUM_DECAY = 0.998D;
	private static final double CARVE_MOMENTUM_DECAY = 1.0D;
	private static final double DESCENT_STEP_BLOCKS = 0.5D;
	private static final double VEER_SMOOTHING = 0.5467D;
	private static final double VEER_MAX_DEGREES = 6.4D;
	private static final double CARVE_MIN_SPEED = 0.05D;
	private static final float TILT_LERP = 0.25F;
	private static final float TILT_EPSILON = 0.01F;

	private SnowboardControl() {
	}

	private static <T> IdMap<T> table(IdMap<T> clientTable, IdMap<T> serverTable, boolean clientSide) {
		return clientSide ? clientTable : serverTable;
	}

	public static boolean isSnowboard(Entity entity) {
		return entity instanceof LivingEntity living
				&& living.getItemBySlot(EquipmentSlot.FEET).getItem() == SkisMod.SNOWBOARD;
	}

	public static void ensureLocked(int entityId, float yaw, boolean clientSide) {
		table(BODY_YAW_CLIENT, BODY_YAW_SERVER, clientSide).putIfAbsent(entityId, yaw);
	}

	public static void forget(int entityId, boolean clientSide) {
		table(BODY_YAW_CLIENT, BODY_YAW_SERVER, clientSide).remove(entityId);
		table(TILT_VALUE_CLIENT, TILT_VALUE_SERVER, clientSide).remove(entityId);
		table(TILT_PREV_CLIENT, TILT_PREV_SERVER, clientSide).remove(entityId);
		table(TILT_TARGET_CLIENT, TILT_TARGET_SERVER, clientSide).remove(entityId);
		table(BOARD_SIDE_CLIENT, BOARD_SIDE_SERVER, clientSide).remove(entityId);
		table(HEAD_OFFSET_CLIENT, HEAD_OFFSET_SERVER, clientSide).remove(entityId);
		table(CARVE_SPEED_CLIENT, CARVE_SPEED_SERVER, clientSide).remove(entityId);
		table(CARVE_TICKS_CLIENT, CARVE_TICKS_SERVER, clientSide).remove(entityId);
		table(TURN_STEP_CLIENT, TURN_STEP_SERVER, clientSide).remove(entityId);
		table(VEER_STEP_CLIENT, VEER_STEP_SERVER, clientSide).remove(entityId);
		table(VEER_KEYS_CLIENT, VEER_KEYS_SERVER, clientSide).remove(entityId);
		if (!clientSide) {
			CLIENT_AXIS_TICK.remove(entityId);
			CARVE_PRE_HIT_SPEED.remove(entityId);
		}
		if (clientSide) {
			SkiAir.forgetClient(entityId);
		} else {
			SkiAir.forgetServer(entityId);
		}
	}

	public static void forgetAll(boolean clientSide) {
		table(BODY_YAW_CLIENT, BODY_YAW_SERVER, clientSide).clear();
		table(TILT_VALUE_CLIENT, TILT_VALUE_SERVER, clientSide).clear();
		table(TILT_PREV_CLIENT, TILT_PREV_SERVER, clientSide).clear();
		table(TILT_TARGET_CLIENT, TILT_TARGET_SERVER, clientSide).clear();
		table(BOARD_SIDE_CLIENT, BOARD_SIDE_SERVER, clientSide).clear();
		table(HEAD_OFFSET_CLIENT, HEAD_OFFSET_SERVER, clientSide).clear();
		table(CARVE_SPEED_CLIENT, CARVE_SPEED_SERVER, clientSide).clear();
		table(CARVE_TICKS_CLIENT, CARVE_TICKS_SERVER, clientSide).clear();
		table(TURN_STEP_CLIENT, TURN_STEP_SERVER, clientSide).clear();
		table(VEER_STEP_CLIENT, VEER_STEP_SERVER, clientSide).clear();
		table(VEER_KEYS_CLIENT, VEER_KEYS_SERVER, clientSide).clear();
		if (!clientSide) {
			CARVE_PRE_HIT_SPEED.clear();
		}
	}

	public static float bodyYaw(int entityId, float fallback, boolean clientSide) {
		return table(BODY_YAW_CLIENT, BODY_YAW_SERVER, clientSide).getOrDefault(entityId, fallback);
	}

	public static void acceptClientAxis(int entityId, float bodyYaw, long gameTime) {
		BODY_YAW_SERVER.put(entityId, Mth.wrapDegrees(bodyYaw));
		CLIENT_AXIS_TICK.put(entityId, gameTime);
	}

	private static boolean clientAxisThisTick(int entityId, long gameTime) {
		Long last = CLIENT_AXIS_TICK.get(entityId);
		return last != null && last == gameTime;
	}

	public static void setTiltTarget(int entityId, int target, boolean clientSide) {
		table(TILT_TARGET_CLIENT, TILT_TARGET_SERVER, clientSide).put(entityId, target);
	}

	public static void tickTilt(int entityId, boolean clientSide) {
		IdMap<Integer> targets = table(TILT_TARGET_CLIENT, TILT_TARGET_SERVER, clientSide);
		IdMap<Float> values = table(TILT_VALUE_CLIENT, TILT_VALUE_SERVER, clientSide);
		IdMap<Float> prevs = table(TILT_PREV_CLIENT, TILT_PREV_SERVER, clientSide);
		int target = targets.getOrDefault(entityId, 0);
		float current = values.getOrDefault(entityId, 0.0F);
		prevs.put(entityId, current);
		float next = current + (target - current) * TILT_LERP;
		if (Math.abs(target - next) < TILT_EPSILON) {
			next = target;
		}
		if (next == 0.0F) {
			values.remove(entityId);
		} else {
			values.put(entityId, next);
		}
	}

	public static float tiltValue(int entityId, boolean clientSide) {
		return table(TILT_VALUE_CLIENT, TILT_VALUE_SERVER, clientSide).getOrDefault(entityId, 0.0F);
	}

	public static float tiltValuePrev(int entityId, boolean clientSide) {
		float current = tiltValue(entityId, clientSide);
		return table(TILT_PREV_CLIENT, TILT_PREV_SERVER, clientSide).getOrDefault(entityId, current);
	}

	public static float tiltValue(int entityId, float partialTick, boolean clientSide) {
		float current = tiltValue(entityId, clientSide);
		if (partialTick >= 1.0F) {
			return current;
		}
		return Mth.lerp(partialTick, tiltValuePrev(entityId, clientSide), current);
	}

	private static int headSide(Entity entity, Input input) {
		return -boardSide(entity, input);
	}

	public static int boardSide(Entity entity, Input input) {
		int entityId = entity.getId();
		boolean clientSide = entity.level().isClientSide();
		Vec3 motion = entity.getDeltaMovement();
		Vec3 horizontal = new Vec3(motion.x, 0.0D, motion.z);
		double lateral = horizontal.dot(sideLocked(entityId, entity.getYRot(), 1.0D, clientSide));
		double press = sideSign(input);
		IdMap<Integer> sides = table(BOARD_SIDE_CLIENT, BOARD_SIDE_SERVER, clientSide);
		Integer held = sides.get(entityId);
		int side;
		if (Math.abs(lateral) >= HEAD_SIDE_MIN_SPEED) {
			int observed = lateral > 0.0D ? 1 : -1;
			boolean switching = held == null || observed == held
					|| Math.abs(lateral) >= HEAD_SIDE_SWITCH_MIN_SPEED;
			side = switching ? observed : held;
		} else if (press != 0.0D) {
			side = press > 0.0D ? 1 : -1;
		} else {
			return held != null ? held : -1;
		}
		sides.put(entityId, side);
		return side;
	}

	public static void tickHead(Entity entity, Input input) {
		int entityId = entity.getId();
		boolean clientSide = entity.level().isClientSide();
		IdMap<Float> offsets = table(HEAD_OFFSET_CLIENT, HEAD_OFFSET_SERVER, clientSide);
		float target = headSide(entity, input) * SNOWBOARD_HEAD_DEGREES;
		float current = offsets.getOrDefault(entityId, target);
		float step = Mth.clamp((target - current) * HEAD_OFFSET_LERP,
				-HEAD_OFFSET_MAX_STEP_DEGREES, HEAD_OFFSET_MAX_STEP_DEGREES);
		float next = current + step;
		if (Math.abs(target - next) < HEAD_OFFSET_EPSILON) {
			next = target;
		}
		offsets.put(entityId, next);
	}

	public static float headOffset(int entityId, boolean clientSide) {
		return table(HEAD_OFFSET_CLIENT, HEAD_OFFSET_SERVER, clientSide).getOrDefault(entityId, 0.0F);
	}

	public static float headModelOffset(float viewOffsetDegrees) {
		if (!Float.isFinite(viewOffsetDegrees)) {
			return viewOffsetDegrees;
		}
		float relative = Mth.wrapDegrees(viewOffsetDegrees);   // (-180, 180]
		if (relative == -180.0F) {
			relative = 180.0F;
		}
		return Mth.clamp(relative, -HEAD_MODEL_LIMIT_DEGREES, HEAD_MODEL_LIMIT_DEGREES);
	}

	public static Vec3 front(float yaw) {
		float rad = yaw * Mth.DEG_TO_RAD;
		return new Vec3(-Mth.sin(rad), 0.0D, Mth.cos(rad));
	}

	public static Vec3 frontLocked(int entityId, float fallbackYaw, boolean clientSide) {
		return front(bodyYaw(entityId, fallbackYaw, clientSide));
	}

	public static float tiltDegrees() {
		return TILT_DEGREES;
	}

	public static double maxSpeed() {
		return MAX_SPEED;
	}

	public static SkiAir.Tuning airTuning() {
		return AIR_TUNING;
	}

	public static double fallGainPerBlock() {
		return FALL_GAIN_PER_BLOCK;
	}

	public static double fallGainPerTickMax() {
		return FALL_GAIN_PER_TICK_MAX;
	}

	public static double airGravityMultiplier() {
		return AIR_GRAVITY_MULTIPLIER;
	}

	public static double momentumDecay() {
		return MOMENTUM_DECAY;
	}

	private static final double BRAKE_DECAY = 0.93D;

	public static double brakeDecay() {
		return BRAKE_DECAY;
	}

	public static boolean isBrakingInput(Entity entity, Input input, boolean clientSide) {
		if (entity == null) {
			return false;
		}
		double side = sideSign(input);
		if (side == 0.0D) {
			return false;
		}
		Vec3 motion = entity.getDeltaMovement();
		double speed = motion.horizontalDistance();
		if (speed < 1.0E-6D) {
			return false;
		}
		if (isCarving(entity.getId(), input, speed)) {
			return false;
		}
		Vec3 left = sideLocked(entity.getId(), entity.getYRot(), 1.0D, clientSide);
		double along = (motion.x * left.x + motion.z * left.z) / speed;
		return along * side < 0.0D;
	}

	public static double carveMomentumDecay() {
		return CARVE_MOMENTUM_DECAY;
	}

	public static boolean isCarving(int entityId, Input input, double speed) {
		if (SkiAir.isStunned(entityId)) {
			return false;
		}
		if (input == null || (!input.forward() && !input.backward())) {
			return false;
		}
		return sideSign(input) != 0.0D || speed >= CARVE_MIN_SPEED;
	}

	public static double descentStepBlocks() {
		return DESCENT_STEP_BLOCKS;
	}

	public static void guardCarveSpeed(ServerPlayer player) {
		int entityId = player.getId();
		Input keys = player.getLastClientInput();
		Vec3 motion = player.getDeltaMovement();
		double speed = motion.horizontalDistance();
		IdMap<Double> carveSpeed = table(CARVE_SPEED_CLIENT, CARVE_SPEED_SERVER, false);
		IdMap<Integer> carveTicks = table(CARVE_TICKS_CLIENT, CARVE_TICKS_SERVER, false);

		if (!isCarving(entityId, keys, speed)) {
			carveSpeed.remove(entityId);
			carveTicks.remove(entityId);
			CARVE_PRE_HIT_SPEED.remove(entityId);
			return;
		}
		Double entry = carveSpeed.get(entityId);
		if (entry == null) {
			carveSpeed.put(entityId, speed);
			carveTicks.put(entityId, 0);
			CARVE_PRE_HIT_SPEED.put(entityId, speed);
			return;
		}
		int elapsed = carveTicks.getOrDefault(entityId, 0);
		carveTicks.put(entityId, elapsed + 1);
		double target = Math.min(entry * Math.pow(CARVE_MOMENTUM_DECAY, elapsed), MAX_SPEED);
		if (SkiGlide.isAgainstWall(player)) {
			double preHit = CARVE_PRE_HIT_SPEED.getOrDefault(entityId, speed);
			target = Math.min(target, Math.min(preHit, speed * CARVE_HIT_BOOST_MAX));
		}
		if (speed < target && speed > 1.0E-6D) {
			double keep = target / speed;
			player.setDeltaMovement(motion.x * keep, motion.y, motion.z * keep);
			player.hurtMarked = true;
		}
		CARVE_PRE_HIT_SPEED.put(entityId, player.getDeltaMovement().horizontalDistance());
	}

	public static boolean isSpeedAlignable(Entity entity) {
		return SkiGlide.isNearGroundForSpeed(entity);
	}

	public static void alignCarveHeading(Entity entity, Input keys) {
		int entityId = entity.getId();
		boolean clientSide = entity.level().isClientSide();
		if (!isSnowboard(entity) || SkiAir.isStunned(entityId)) {
			return;
		}
		Vec3 motion = entity.getDeltaMovement();
		Vec3 horizontal = new Vec3(motion.x, 0.0D, motion.z);
		if (horizontal.length() <= 1.0E-4D) {
			return;
		}
		if (!isSpeedAlignable(entity)) {
			return;
		}
		if (SkiGlide.isAgainstWall(entity)) {
			return;
		}

		Vec3 axis = sideLocked(entityId, entity.getYRot(), boardSide(entity, keys), clientSide);
		float targetDeg = (float) Math.toDegrees(Math.atan2(axis.z, axis.x));
		float bodyTurn = Math.abs(table(TURN_STEP_CLIENT, TURN_STEP_SERVER, clientSide).getOrDefault(entityId, 0.0F));
		float maxStep = Math.min(ALIGN_MAX_STEP_DEGREES,
				(float) Math.max(ALIGN_BASE_DEGREES_PER_TICK, bodyTurn));
		SkiGlide.rotateHorizontalToward(entity, targetDeg, maxStep);
	}

	public static float applyCarve(Entity entity, Input input, double speed) {
		int entityId = entity.getId();
		boolean clientSide = entity.level().isClientSide();
		IdMap<Float> turnStep = table(TURN_STEP_CLIENT, TURN_STEP_SERVER, clientSide);
		turnStep.put(entityId, 0.0F);
		if (!isCarving(entityId, input, speed)) {
			forgetVeerLatch(entityId, clientSide);
			return 0.0F;
		}
		double side = sideSign(input);
		double turn;
		if (side != 0.0D) {
			forgetVeerLatch(entityId, clientSide);
			turn = (input.backward() ? -side : side) * turnDegreesPerTick(entity, speed);
		} else {
			//
			if (speed < CARVE_MIN_SPEED) {
				return 0.0F;
			}
			Vec3 motion = entity.getDeltaMovement();
			Vec3 horizontal = new Vec3(motion.x, 0.0D, motion.z);
			if (horizontal.lengthSqr() < 1.0E-6D) {
				return 0.0F;
			}
			turn = veerStep(entity, entityId, clientSide, input, horizontal);
		}
		float delta = (float) turn;
		turnStep.put(entityId, delta);
		if (clientSide || !clientAxisThisTick(entityId, entity.level().getGameTime())) {
			table(BODY_YAW_CLIENT, BODY_YAW_SERVER, clientSide)
					.computeIfPresent(entityId, (id, yaw) -> yaw + delta);
		}
		if (isSpeedAlignable(entity) && !SkiGlide.isAgainstWall(entity)) {
			rotateVelocity(entity, delta);
		}
		return delta;
	}

	private static double turnDegreesPerTick(Entity entity, double speed) {
		double factor = 0.91D;
		if (entity.onGround()) {
			var below = entity.level().getBlockState(entity.getBlockPosBelowThatAffectsMyMovement());
			factor = below.getBlock().getFriction() * 0.91D;
		}
		double vTravel = factor > 0.0D && factor <= 1.0D ? speed / factor : speed;
		return Mth.clamp(Math.toDegrees(vTravel / TURN_RADIUS_BLOCKS),
				TURN_MIN_DEGREES_PER_TICK, TURN_MAX_DEGREES_PER_TICK);
	}

	private static double veerStep(Entity entity, int entityId, boolean clientSide, Input input, Vec3 horizontal) {
		IdMap<Float> steps = table(VEER_STEP_CLIENT, VEER_STEP_SERVER, clientSide);
		IdMap<Integer> signatures = table(VEER_KEYS_CLIENT, VEER_KEYS_SERVER, clientSide);
		int signature = keySignature(input);
		Integer latchedKeys = signatures.get(entityId);
		Float latchedStep = steps.get(entityId);
		if (latchedKeys != null && latchedStep != null && latchedKeys == signature) {
			return latchedStep;
		}
		Vec3 front = frontLocked(entityId, entity.getYRot(), clientSide);
		Vec3 target = input.forward() ? front : front.scale(-1.0D);
		double current = Math.toDegrees(Math.atan2(-horizontal.x, horizontal.z));
		double goal = Math.toDegrees(Math.atan2(-target.x, target.z));
		double diff = Mth.wrapDegrees((float) (goal - current));
		double turn = Mth.clamp(diff * VEER_SMOOTHING, -VEER_MAX_DEGREES, VEER_MAX_DEGREES);
		signatures.put(entityId, signature);
		steps.put(entityId, (float) turn);
		return turn;
	}

	private static void forgetVeerLatch(int entityId, boolean clientSide) {
		table(VEER_STEP_CLIENT, VEER_STEP_SERVER, clientSide).remove(entityId);
		table(VEER_KEYS_CLIENT, VEER_KEYS_SERVER, clientSide).remove(entityId);
	}

	private static int keySignature(Input input) {
		if (input == null) {
			return 0;
		}
		int signature = 0;
		if (input.forward()) {
			signature |= 1;
		}
		if (input.backward()) {
			signature |= 2;
		}
		if (input.left()) {
			signature |= 4;
		}
		if (input.right()) {
			signature |= 8;
		}
		return signature;
	}

	private static void rotateVelocity(Entity entity, float degrees) {
		Vec3 motion = entity.getDeltaMovement();
		Vec3 horizontal = new Vec3(motion.x, 0.0D, motion.z);
		if (horizontal.lengthSqr() < 1.0E-6D) {
			return;
		}
		double rad = Math.toRadians(degrees);
		double cos = Math.cos(rad);
		double sin = Math.sin(rad);
		double x = horizontal.x * cos - horizontal.z * sin;
		double z = horizontal.z * cos + horizontal.x * sin;
		entity.setDeltaMovement(x, motion.y, z);
		entity.hurtMarked = true;
	}

	public static double sideSign(Input input) {
		if (input == null) {
			return 0.0D;
		}
		return (input.left() ? 1.0D : 0.0D) - (input.right() ? 1.0D : 0.0D);
	}

	public static Vec3 sideLocked(int entityId, float fallbackYaw, double sign, boolean clientSide) {
		float rad = bodyYaw(entityId, fallbackYaw, clientSide) * Mth.DEG_TO_RAD;
		return new Vec3(Mth.cos(rad) * sign, 0.0D, Mth.sin(rad) * sign);
	}
}
