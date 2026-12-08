package com.hzhe9.skis;

import com.hzhe9.skis.util.IdMap;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;

public final class AlpineSkiControl {
	private static final IdMap<Float> BODY_YAW_CLIENT = new IdMap<>();
	private static final IdMap<Float> BODY_YAW_SERVER = new IdMap<>();
	private static final float TURN_RATE_DEGREES = 5.0F;

	private static final float VIEW_TURN_RATE_DEGREES = 4.8F;

	private static final float VIEW_TURN_MIN_DEGREES = 0.5F;

	public static final float TURN_ROLL_DEGREES = 6.0F;

	public static final float TURN_LEG_TILT_DEGREES = 15.0F;


	private static final float TURN_LEAN_MIN_STEP_DEGREES = 0.25F;

	private static final float TURN_LEAN_RATE_REF_DEGREES = 5.0F;

	private static final float TURN_LEAN_LERP = 0.35F;

	private static final float TURN_LEAN_EPSILON = 0.05F;

	private static final IdMap<Float> TURN_LEAN = new IdMap<>();

	private static final IdMap<Float> TURN_LEAN_LAST_YAW = new IdMap<>();

	private static final double FALL_GAIN_PER_BLOCK = 0.1D;

	private static final double FALL_GAIN_PER_TICK_MAX = 0.3D;

	private static final double AIR_GRAVITY_MULTIPLIER = 0.95D;

	private static final double MAX_SPEED = 0.85D;

	private static final double JUMP_MAX_HEIGHT = 1.5D;
	private static final double[] JUMP_POWER_BY_SPEED_LUT = {
			0.211D, 0.307D, 0.356D, 0.389D, 0.415D, 0.437D, 0.455D, 0.471D, 0.485D, 0.498D, 0.510D
	};
	private static final int COYOTE_TICKS = 6;
	private static final int JUMP_BUFFER_TICKS = 5;
	private static final int JUMP_COOLDOWN_TICKS = 10;
	private static final double FLIP_MIN_SPEED = 0.15D;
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

	private static final double MOMENTUM_DECAY = 0.998D;

	private static final double BRAKE_DECAY = 0.93D;

	private static final double BRAKE_ALIGN_MIN = 0.05D;

	private static final int BRAKE_HOLD_TICKS = 8;

	private static final double BRAKE_STOP_SPEED = 0.02D;

	private static final IdMap<Integer> BRAKE_HOLD_CLIENT = new IdMap<>();
	private static final IdMap<Integer> BRAKE_HOLD_SERVER = new IdMap<>();

	private static final double BRAKE_MIN_ALIGN = 0.3D;

	static final double ALIGN_DEGREES_PER_TICK = 5.0D;

	static final double ALIGN_SIDE_SWITCH_DEGREES = 120.0D;

	private static final IdMap<Float> ALIGN_SIDE_CLIENT = new IdMap<>();
	private static final IdMap<Float> ALIGN_SIDE_SERVER = new IdMap<>();

	private static final float ALIGN_MAX_STEP_DEGREES = 45.0F;

	private static final IdMap<Float> TURN_STEP_CLIENT = new IdMap<>();
	private static final IdMap<Float> TURN_STEP_SERVER = new IdMap<>();

	private AlpineSkiControl() {
	}

	private static <T> IdMap<T> table(IdMap<T> clientTable, IdMap<T> serverTable, boolean clientSide) {
		return clientSide ? clientTable : serverTable;
	}

	public static void ensureLocked(int entityId, float yaw, boolean clientSide) {
		table(BODY_YAW_CLIENT, BODY_YAW_SERVER, clientSide).putIfAbsent(entityId, yaw);
	}

	public static float bodyYaw(int entityId, float fallback, boolean clientSide) {
		return table(BODY_YAW_CLIENT, BODY_YAW_SERVER, clientSide).getOrDefault(entityId, fallback);
	}

	public static float turnBody(int entityId, float fallback, double side, boolean clientSide) {
		IdMap<Float> bodyYaw = table(BODY_YAW_CLIENT, BODY_YAW_SERVER, clientSide);
		IdMap<Float> turnStep = table(TURN_STEP_CLIENT, TURN_STEP_SERVER, clientSide);
		if (SkiAir.isStunned(entityId)) {
			turnStep.put(entityId, 0.0F);
			return bodyYaw.getOrDefault(entityId, fallback);
		}
		float before = bodyYaw.getOrDefault(entityId, fallback);
		float yaw = before - (float) side * TURN_RATE_DEGREES;
		bodyYaw.put(entityId, yaw);
		turnStep.put(entityId, Mth.wrapDegrees(yaw - before));
		return yaw;
	}

	public static float turnTowardView(int entityId, float fallback, float viewYaw, boolean clientSide) {
		IdMap<Float> bodyYaw = table(BODY_YAW_CLIENT, BODY_YAW_SERVER, clientSide);
		float yaw = bodyYaw.getOrDefault(entityId, fallback);
		if (SkiAir.isStunned(entityId)) {
			return yaw;
		}
		float delta = Mth.wrapDegrees(viewYaw - yaw);
		if (Float.isNaN(delta) || Math.abs(delta) < VIEW_TURN_MIN_DEGREES) {
			return yaw;
		}
		float step = Mth.clamp(delta, -VIEW_TURN_RATE_DEGREES, VIEW_TURN_RATE_DEGREES);
		yaw += step;
		bodyYaw.put(entityId, yaw);
		table(TURN_STEP_CLIENT, TURN_STEP_SERVER, clientSide).put(entityId, step);
		return yaw;
	}

	public static void forgetBody(int entityId, boolean clientSide) {
		table(BODY_YAW_CLIENT, BODY_YAW_SERVER, clientSide).remove(entityId);
		table(ALIGN_SIDE_CLIENT, ALIGN_SIDE_SERVER, clientSide).remove(entityId);
		table(TURN_STEP_CLIENT, TURN_STEP_SERVER, clientSide).remove(entityId);
		table(BRAKE_HOLD_CLIENT, BRAKE_HOLD_SERVER, clientSide).remove(entityId);
		TURN_LEAN.remove(entityId);
		TURN_LEAN_LAST_YAW.remove(entityId);
		if (clientSide) {
			SkiAir.forgetClient(entityId);
		} else {
			SkiAir.forgetServer(entityId);
		}
	}

	public static void forgetBodyAll(boolean clientSide) {
		table(BODY_YAW_CLIENT, BODY_YAW_SERVER, clientSide).clear();
		table(ALIGN_SIDE_CLIENT, ALIGN_SIDE_SERVER, clientSide).clear();
		table(TURN_STEP_CLIENT, TURN_STEP_SERVER, clientSide).clear();
		table(BRAKE_HOLD_CLIENT, BRAKE_HOLD_SERVER, clientSide).clear();
		TURN_LEAN.clear();
		TURN_LEAN_LAST_YAW.clear();
	}

	public static float turnRollRadians() {
		return TURN_ROLL_DEGREES * Mth.DEG_TO_RAD;
	}

	public static void tickTurnLean(int entityId, float bodyYaw) {
		Float lastYaw = TURN_LEAN_LAST_YAW.put(entityId, bodyYaw);
		float step = lastYaw == null || Float.isNaN(bodyYaw) ? 0.0F : Mth.wrapDegrees(bodyYaw - lastYaw);
		float target = 0.0F;
		if (Math.abs(step) >= TURN_LEAN_MIN_STEP_DEGREES) {
			target = -Mth.clamp(step / TURN_LEAN_RATE_REF_DEGREES, -1.0F, 1.0F);
		}
		float current = TURN_LEAN.getOrDefault(entityId, 0.0F);
		float next = current + (target - current) * TURN_LEAN_LERP;
		if (Math.abs(target - next) < TURN_LEAN_EPSILON) {
			next = target;
		}
		if (next == 0.0F) {
			TURN_LEAN.remove(entityId);
		} else {
			TURN_LEAN.put(entityId, next);
		}
	}

	public static void clearTurnLean(int entityId) {
		TURN_LEAN.remove(entityId);
		TURN_LEAN_LAST_YAW.remove(entityId);
	}

	public static float turnLean(int entityId) {
		return TURN_LEAN.getOrDefault(entityId, 0.0F);
	}

	public static float turnLegTiltRadians() {
		return TURN_LEG_TILT_DEGREES * Mth.DEG_TO_RAD;
	}

	public static float legTiltRadians(int entityId, boolean rightLeg) {
		float lean = turnLean(entityId);
		float outward = Math.max(0.0F, rightLeg ? lean : -lean);
		float radians = outward * turnLegTiltRadians();
		return rightLeg ? radians : -radians;
	}

	public static float legBendScale(int entityId, boolean rightLeg) {
		float lean = turnLean(entityId);
		return 1.0F - Math.max(0.0F, rightLeg ? lean : -lean);
	}

	public static double fallGainPerBlock() {
		return FALL_GAIN_PER_BLOCK;
	}

	public static double maxSpeed() {
		return MAX_SPEED;
	}

	public static SkiAir.Tuning airTuning() {
		return AIR_TUNING;
	}

	public static double fallGainPerTickMax() {
		return FALL_GAIN_PER_TICK_MAX;
	}

	public static double momentumDecay() {
		return MOMENTUM_DECAY;
	}

	public static double airGravityMultiplier() {
		return AIR_GRAVITY_MULTIPLIER;
	}

	public static double brakeDecay() {
		return BRAKE_DECAY;
	}

	public static double brakeAlignMin() {
		return BRAKE_ALIGN_MIN;
	}

	public static int brakeHoldTicks() {
		return BRAKE_HOLD_TICKS;
	}

	public static double brakeStopSpeed() {
		return BRAKE_STOP_SPEED;
	}

	public static void applyBrake(Entity entity, Input input) {
		if (SnowboardControl.isSnowboard(entity)) {
			return;
		}
		boolean clientSide = entity.level().isClientSide();
		IdMap<Integer> holds = table(BRAKE_HOLD_CLIENT, BRAKE_HOLD_SERVER, clientSide);
		int id = entity.getId();
		Vec3 motion = entity.getDeltaMovement();
		Integer hold = holds.get(id);
		if (hold != null) {
			entity.setDeltaMovement(0.0D, motion.y, 0.0D);
			entity.hurtMarked = true;
			if (hold <= 1) {
				holds.remove(id);
			} else {
				holds.put(id, hold - 1);
			}
			return;
		}
		if (!isBrakingInput(entity, input)) {
			return;
		}
		double speed = motion.horizontalDistance();
		double braked = speed * BRAKE_DECAY;
		if (braked <= BRAKE_STOP_SPEED) {
			entity.setDeltaMovement(0.0D, motion.y, 0.0D);
			entity.hurtMarked = true;
			holds.put(id, BRAKE_HOLD_TICKS);
			return;
		}
		double keep = braked / speed;
		entity.setDeltaMovement(motion.x * keep, motion.y, motion.z * keep);
		entity.hurtMarked = true;
	}

	public static void startBrakeHold(Entity entity) {
		if (SnowboardControl.isSnowboard(entity)) {
			return;
		}
		boolean clientSide = entity.level().isClientSide();
		table(BRAKE_HOLD_CLIENT, BRAKE_HOLD_SERVER, clientSide).put(entity.getId(), BRAKE_HOLD_TICKS);
		Vec3 motion = entity.getDeltaMovement();
		entity.setDeltaMovement(0.0D, motion.y, 0.0D);
		entity.hurtMarked = true;
	}

	public static boolean isBrakeHolding(Entity entity) {
		return table(BRAKE_HOLD_CLIENT, BRAKE_HOLD_SERVER, entity.level().isClientSide())
				.get(entity.getId()) != null;
	}

	public static boolean isBrakingInput(Entity entity, Input input) {
		if (input == null) {
			return false;
		}
		double along = bodyAxisAlignment(entity);
		return (input.backward() && along > BRAKE_ALIGN_MIN)
				|| (input.forward() && along < -BRAKE_ALIGN_MIN);
	}

	public static boolean isMovingForward(ServerPlayer player) {
		return isMovingForward((Entity) player);
	}

	public static boolean isMovingForward(Entity entity) {
		return bodyAxisAlignment(entity) > BRAKE_MIN_ALIGN;
	}

	public static boolean isMovingBackward(Entity entity) {
		return bodyAxisAlignment(entity) < -BRAKE_MIN_ALIGN;
	}

	private static double bodyAxisAlignment(Entity entity) {
		Vec3 motion = entity.getDeltaMovement();
		Vec3 horizontal = new Vec3(motion.x, 0.0D, motion.z);
		if (horizontal.lengthSqr() < 1.0E-6D) {
			return 0.0D;
		}
		float yaw = bodyYaw(entity.getId(), entity.getYRot(), entity.level().isClientSide()) * Mth.DEG_TO_RAD;
		Vec3 front = new Vec3(-Mth.sin(yaw), 0.0D, Mth.cos(yaw));
		return horizontal.normalize().dot(front);
	}

	private static boolean canAlignOnGround(Entity entity, Input input) {
		if (SkiAir.isStunned(entity.getId())) {
			return false;
		}
		if (!SkiGlide.isNearGroundForSpeed(entity)) {
			return false;
		}
		if (isBrakingInput(entity, input)) {
			return false;
		}
		if (isBrakeHolding(entity)) {
			return false;
		}
		Vec3 motion = entity.getDeltaMovement();
		if (motion.x * motion.x + motion.z * motion.z <= 1.0E-4D) {
			return false;
		}
		return !SkiGlide.isAgainstWall(entity);
	}

	public static boolean shouldAlignOnGround(ServerPlayer player, Input input) {
		return canAlignOnGround(player, input);
	}

	public static void alignVelocity(Entity entity, Input input) {
		if (!canAlignOnGround(entity, input)) {
			return;
		}
		boolean clientSide = entity.level().isClientSide();
		float yaw = bodyYaw(entity.getId(), entity.getYRot(), clientSide);
		float targetYaw = alignSide(entity, yaw, clientSide) > 0.0F ? yaw : yaw + 180.0F;
		float bodyTurn = Math.abs(table(TURN_STEP_CLIENT, TURN_STEP_SERVER, clientSide)
				.getOrDefault(entity.getId(), 0.0F));
		float maxStep = Math.min(ALIGN_MAX_STEP_DEGREES,
				(float) Math.max(ALIGN_DEGREES_PER_TICK, bodyTurn));
		SkiGlide.rotateHorizontalToward(entity, targetYaw + 90.0F, maxStep);
	}

	private static float alignSide(Entity entity, float yaw, boolean clientSide) {
		IdMap<Float> sides = table(ALIGN_SIDE_CLIENT, ALIGN_SIDE_SERVER, clientSide);
		Vec3 motion = entity.getDeltaMovement();
		Float stored = sides.get(entity.getId());
		if (motion.x * motion.x + motion.z * motion.z < 1.0E-6D) {
			return stored == null ? 1.0F : (stored > 0.0F ? 1.0F : -1.0F);
		}
		float speedYaw = (float) Math.toDegrees(Math.atan2(-motion.x, motion.z));
		float forwardResidual = Math.abs(Mth.wrapDegrees(yaw - speedYaw));   // 0…180
		float reverseResidual = 180.0F - forwardResidual;
		float side;
		if (stored == null) {
			side = forwardResidual <= reverseResidual ? 1.0F : -1.0F;
		} else {
			float previous = stored > 0.0F ? 1.0F : -1.0F;
			float previousResidual = previous > 0.0F ? forwardResidual : reverseResidual;
			side = previousResidual > ALIGN_SIDE_SWITCH_DEGREES ? -previous : previous;
		}
		sides.put(entity.getId(), side);
		return side;
	}

	public static void alignVelocity(ServerPlayer player) {
		alignVelocity(player, player.getLastClientInput());
	}

}
