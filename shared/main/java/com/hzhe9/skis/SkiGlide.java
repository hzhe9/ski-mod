package com.hzhe9.skis;

import com.hzhe9.skis.util.IdMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public final class SkiGlide {
	private static final int REFRESH_INTERVAL_TICKS = 10;
	private static final double MIN_MOTION_SQR = 0.008D;
	private static final double GLIDE_PUSH = 0.055D;

	private static final int SCAN_RADIUS = 1;
	private static final int SCAN_DEPTH = 3;
	private static final double EMBED_TOLERANCE = 0.35D;
	private static final double SNOW_TOUCH_GAP = 0.05D;

	private static final double FALL_GAIN_EXPONENT = 1.0D;
	private static final double STEP_UP_PENALTY = 0.04D;
	private static final double STEP_UP_MIN_HEIGHT = 0.5D;
	private static final double SKI_STEP_HEIGHT = 1.0D;
	private static final double STEP_BLOCKS = 0.5D;
	private static final double MOMENTUM_DECAY_ON_HIT = 0.5D;
	private static final int MOMENTUM_HIT_TICKS_BEFORE_DECAY = 3;
	private static final double MOMENTUM_MIN = 0.02D;
	public static final float ALIGN_DEAD_ZONE_DEGREES = 0.05F;

	private static final IdMap<Double> LAST_Y = new IdMap<>();
	private static final IdMap<Double> DESCEND_ACCUM = new IdMap<>();
	private static final IdMap<Double> MOMENTUM = new IdMap<>();
	private static final IdMap<Integer> HIT_TICKS = new IdMap<>();
	private static final IdMap<Integer> BRAKE_HOLD = new IdMap<>();

	private static final IdMap<Double> PRE_STEP_HEIGHT = new IdMap<>();
	private static final IdMap<Double> PRE_GRAVITY = new IdMap<>();
	private static final IdMap<Double> APPLIED_GRAVITY = new IdMap<>();

	private static final IdMap<CachedScan> GROUND_SCAN = new IdMap<>();

	public record GroundScan(double terrainGap, double snowGap, double snowSurfaceY) {
	}

	private record CachedScan(long gameTime, boolean clientSide, Level level, GroundScan scan) {
	}

	private SkiGlide() {
	}

	public static void onServerTickStart(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!isSkiing(player)) {
				continue;
			}
			Input input = player.getLastClientInput();
			SkiAir.tryJump(player, SkiAir.tuning(player), input != null && input.jump(), player.onGround());
		}
	}

	public static void onServerTickEnd(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			tickPlayer(player);
		}
	}

	public static void onDisconnect(ServerPlayer player) {
		forgetPlayer(player.getId());
	}

	private static void tickPlayer(ServerPlayer player) {
		if (player.isPassenger() && SkisMod.isSkiFeet(player.getItemBySlot(EquipmentSlot.FEET))) {
			player.stopRiding();
		}
		if (!isSkiing(player)) {
			exitSkiAttributes(player);
			forgetPhysics(player.getId());
			SnowboardControl.forget(player.getId(), false);
			AlpineSkiControl.forgetBody(player.getId(), false);
			return;
		}
		SkiAir.tickServer(player, SkiAir.tuning(player));
		if (SnowboardControl.isSnowboard(player)) {
			tickSnowboard(player);
		} else {
			tickSkis(player);
		}
		enterSkiAttributes(player);
		applyGravity(player);
		trackDescent(player);
		applyMomentum(player);
		if (SnowboardControl.isSnowboard(player)) {
			SnowboardControl.guardCarveSpeed(player);
			SnowboardControl.alignCarveHeading(player, player.getLastClientInput());
		} else {
			if (AlpineSkiControl.shouldAlignOnGround(player, player.getLastClientInput())) {
				AlpineSkiControl.alignVelocity(player);
			}
		}
		if (player.level().getGameTime() % REFRESH_INTERVAL_TICKS == 0L) {
			glidePush(player);
		}
	}

	private static void tickSnowboard(ServerPlayer player) {
		SnowboardControl.ensureLocked(player.getId(), player.getYRot(), false);
		carve(player);
	}

	private static void tickSkis(ServerPlayer player) {
		AlpineSkiControl.ensureLocked(player.getId(), player.getYRot(), false);
		Input input = player.getLastClientInput();
		double side = SnowboardControl.sideSign(input);
		AlpineSkiControl.turnBody(player.getId(), player.getYRot(), side, false);
		if (input != null && input.forward() && side == 0.0D) {
			AlpineSkiControl.turnTowardView(player.getId(), player.getYRot(), player.getYRot(), false);
		}
	}

	private static boolean isSkiing(ServerPlayer player) {
		return SkisMod.isSkiMotionActive(player) && !player.isPassenger();
	}

	private static void trackDescent(ServerPlayer player) {
		Integer id = player.getId();
		double y = player.getY();

		Double lastY = LAST_Y.put(id, y);
		if (lastY != null) {
			double down = lastY - y;
			if (down > 0.0D) {
				DESCEND_ACCUM.merge(id, down, Double::sum);
			} else if (-down >= STEP_UP_MIN_HEIGHT && player.onGround()) {
				stepUpPenalty(player);
			}
		}

		double accumulated = DESCEND_ACCUM.getOrDefault(id, 0.0D);
		boolean board = SnowboardControl.isSnowboard(player);
		double step = board ? SnowboardControl.descentStepBlocks() : STEP_BLOCKS;
		if (accumulated < step) {
			return;
		}

		double steps = Math.floor(accumulated / step);
		DESCEND_ACCUM.put(id, accumulated - steps * step);

		double cap = board ? SnowboardControl.fallGainPerTickMax() : AlpineSkiControl.fallGainPerTickMax();
		double base = board ? SnowboardControl.fallGainPerBlock() : AlpineSkiControl.fallGainPerBlock();
		double gain = Math.min(Math.pow(steps, FALL_GAIN_EXPONENT) * base * step, cap);
		Vec3 direction = descentDirection(player);
		if (direction == null) {
			return;
		}
		player.addDeltaMovement(direction.scale(gain));
		MOMENTUM.merge(id, player.getDeltaMovement().horizontalDistance(), Math::max);
		clampToMaxSpeed(player);
		player.hurtMarked = true;
	}

	private static void enterSkiAttributes(ServerPlayer player) {
		Integer id = player.getId();
		AttributeInstance step = player.getAttribute(Attributes.STEP_HEIGHT);
		if (step != null) {
			if (PRE_STEP_HEIGHT.putIfAbsent(id, step.getBaseValue()) == null) {
				step.setBaseValue(SKI_STEP_HEIGHT);
			}
		}
		AttributeInstance gravity = player.getAttribute(Attributes.GRAVITY);
		if (gravity != null) {
			PRE_GRAVITY.putIfAbsent(id, gravity.getBaseValue());
		}
	}

	private static void exitSkiAttributes(ServerPlayer player) {
		Integer id = player.getId();
		Double previousStep = PRE_STEP_HEIGHT.remove(id);
		if (previousStep != null) {
			AttributeInstance step = player.getAttribute(Attributes.STEP_HEIGHT);
			if (step != null) {
				step.setBaseValue(previousStep);
			}
		}
		Double previousGravity = PRE_GRAVITY.remove(id);
		if (previousGravity != null) {
			AttributeInstance gravity = player.getAttribute(Attributes.GRAVITY);
			if (gravity != null) {
				gravity.setBaseValue(previousGravity);
			}
		}
		APPLIED_GRAVITY.remove(id);
	}

	private static final double GROUND_GRAVITY_MIN = 1.2D;
	private static final double GROUND_GRAVITY_SPEED_GAIN = 0.6D;
	private static final double GROUND_GRAVITY_MAX = 1.8D;
	private static final double GRAVITY_WRITE_EPSILON = 0.0001D;

	private static void applyGravity(ServerPlayer player) {
		AttributeInstance attribute = player.getAttribute(Attributes.GRAVITY);
		if (attribute == null) {
			return;
		}
		boolean board = SnowboardControl.isSnowboard(player);
		boolean grounded = player.onGround();
		double multiplier = grounded
				? groundGravityMultiplier(player.getDeltaMovement().horizontalDistance())
				: (board ? SnowboardControl.airGravityMultiplier() : AlpineSkiControl.airGravityMultiplier());
		double value = Attributes.GRAVITY.value().getDefaultValue() * multiplier;
		Double applied = APPLIED_GRAVITY.get(player.getId());
		if (applied != null && Math.abs(applied - value) <= GRAVITY_WRITE_EPSILON) {
			return;
		}
		attribute.setBaseValue(value);
		APPLIED_GRAVITY.put(player.getId(), value);
	}

	private static double groundGravityMultiplier(double horizontalSpeed) {
		double t = Math.min(horizontalSpeed / AlpineSkiControl.maxSpeed(), 1.0D);
		double multiplier = GROUND_GRAVITY_MIN + GROUND_GRAVITY_SPEED_GAIN * t;
		return Math.max(GROUND_GRAVITY_MIN, Math.min(GROUND_GRAVITY_MAX, multiplier));
	}

	private static void stepUpPenalty(ServerPlayer player) {
		Integer id = player.getId();
		Vec3 motion = player.getDeltaMovement();
		double speed = motion.horizontalDistance();
		if (speed > 1.0E-4D) {
			double factor = Math.max(0.0D, (speed - STEP_UP_PENALTY) / speed);
			player.setDeltaMovement(motion.x * factor, motion.y, motion.z * factor);
			player.hurtMarked = true;
		}
		double momentum = MOMENTUM.getOrDefault(id, 0.0D) - STEP_UP_PENALTY;
		if (momentum < MOMENTUM_MIN) {
			MOMENTUM.remove(id);
		} else {
			MOMENTUM.put(id, momentum);
		}
	}

	private static void clampToMaxSpeed(ServerPlayer player) {
		Vec3 motion = player.getDeltaMovement();
		double speed = motion.horizontalDistance();
		double max = GlideSteering.maxGlideSpeed(player) + landingAdjustExtra(player.getId());
		if (speed > max) {
			double keep = max / speed;
			player.setDeltaMovement(motion.x * keep, motion.y, motion.z * keep);
		}
	}

	public static final int LANDING_ADJUST_TICKS = 40;

	private static final IdMap<Double> LANDING_ADJUST = new IdMap<>();

	private static final IdMap<Double> LANDING_ADJUST_STEP = new IdMap<>();

	public static void startLandingAdjust(ServerPlayer player, double signedDelta) {
		if (player == null || !(Math.abs(signedDelta) > 1.0E-6D) || !Double.isFinite(signedDelta)) {
			return;
		}
		int id = player.getId();
		double existing = LANDING_ADJUST.getOrDefault(id, 0.0D);
		double amount = signedDelta;
		if (existing != 0.0D && Math.signum(existing) == Math.signum(signedDelta)) {
			amount = Math.abs(existing) >= Math.abs(signedDelta) ? existing : signedDelta;
		}
		LANDING_ADJUST.put(id, amount);
		LANDING_ADJUST_STEP.put(id, amount / LANDING_ADJUST_TICKS);
	}

	public static void applyCrashMomentum(ServerPlayer player) {
		if (player == null) {
			return;
		}
		Integer id = player.getId();
		double after = player.getDeltaMovement().horizontalDistance();
		double momentum = Math.min(MOMENTUM.getOrDefault(id, 0.0D), after);
		if (momentum < MOMENTUM_MIN) {
			MOMENTUM.remove(id);
		} else {
			MOMENTUM.put(id, momentum);
		}
		LANDING_ADJUST.remove(id);
		LANDING_ADJUST_STEP.remove(id);
	}

	public static double landingAdjustExtra(int entityId) {
		return Math.max(0.0D, LANDING_ADJUST.getOrDefault(entityId, 0.0D));
	}

	private static double takeLandingAdjustStep(int entityId) {
		double remaining = LANDING_ADJUST.getOrDefault(entityId, 0.0D);
		if (Math.abs(remaining) <= 1.0E-6D) {
			LANDING_ADJUST.remove(entityId);
			LANDING_ADJUST_STEP.remove(entityId);
			return 0.0D;
		}
		double step = LANDING_ADJUST_STEP.getOrDefault(entityId, remaining);
		if (Math.abs(step) > Math.abs(remaining)) {
			step = remaining;
		}
		double left = remaining - step;
		if (Math.abs(left) <= 1.0E-6D) {
			LANDING_ADJUST.remove(entityId);
			LANDING_ADJUST_STEP.remove(entityId);
		} else {
			LANDING_ADJUST.put(entityId, left);
		}
		return step;
	}

	private static void applyMomentum(ServerPlayer player) {
		Integer id = player.getId();
		Vec3 motion = player.getDeltaMovement();
		double speed = motion.horizontalDistance();

		int hitTicks = SkiGlide.isAgainstWall(player) ? HIT_TICKS.getOrDefault(id, 0) + 1 : 0;
		if (hitTicks > 0) {
			HIT_TICKS.put(id, hitTicks);
		} else {
			HIT_TICKS.remove(id);
		}

		double momentum = MOMENTUM.getOrDefault(id, 0.0D);
		Input keys = player.getLastClientInput();
		boolean board = SnowboardControl.isSnowboard(player);
		boolean carving = board && SnowboardControl.isCarving(id, keys, speed);
		momentum = Math.max(momentum, speed);
		double adjustStep = takeLandingAdjustStep(id);
		if (adjustStep != 0.0D) {
			momentum = Math.max(0.0D, momentum + adjustStep);
			double target = speed + adjustStep;
			if (speed > 1.0E-6D && target > 1.0E-6D) {
				double keep = target / speed;
				player.setDeltaMovement(motion.x * keep, motion.y, motion.z * keep);
				motion = player.getDeltaMovement();
				speed = motion.horizontalDistance();
				player.hurtMarked = true;
			}
		}
		Double decay = board
			? applyMomentumSnowboard(player, id, motion, speed, momentum, keys, carving)
			: applyMomentumSkis(player, id, motion, speed, momentum, keys);
		if (decay == null) {
			return;
		}
		motion = player.getDeltaMovement();
		speed = motion.horizontalDistance();

		boolean hitDecay = SkiGlide.isAgainstWall(player)
				&& (!board || (!carving && hitTicks >= MOMENTUM_HIT_TICKS_BEFORE_DECAY));
		momentum *= hitDecay ? MOMENTUM_DECAY_ON_HIT : decay;
		momentum = Math.min(momentum, GlideSteering.maxGlideSpeed(player) + landingAdjustExtra(id));

		if (momentum < MOMENTUM_MIN) {
			MOMENTUM.remove(id);
			return;
		}
		MOMENTUM.put(id, momentum);

		if (speed >= momentum) {
			return;
		}
		if (Math.abs(momentum - speed) <= 1.0E-4D) {
			return;
		}
		Vec3 direction = motion.horizontalDistanceSqr() > 1.0E-6D
				? new Vec3(motion.x, 0.0D, motion.z).normalize()
				: steerDirection(player);
		if (direction == null) {
			return;
		}
		player.setDeltaMovement(direction.x * momentum, motion.y, direction.z * momentum);
		player.hurtMarked = true;
	}

	private static Double applyMomentumSnowboard(ServerPlayer player, Integer id, Vec3 motion, double speed,
				double momentum, Input keys, boolean carving) {
		double side = SnowboardControl.sideSign(keys);
		if (side != 0.0D && !carving) {
			Vec3 horizontal = new Vec3(motion.x, 0.0D, motion.z);
			double along = horizontal.lengthSqr() < 1.0E-6D
					? 0.0D
					: horizontal.normalize().dot(SnowboardControl.sideLocked(id, player.getYRot(), 1.0D, false));
			if (along * side <= 0.0D) {
				double braked = momentum * SnowboardControl.brakeDecay();
				if (braked < SkiGlide.MOMENTUM_MIN) {
					MOMENTUM.remove(id);
					braked = 0.0D;
				} else {
					MOMENTUM.put(id, braked);
				}
				if (speed > 1.0E-6D) {
					double keep = braked / speed;
					player.setDeltaMovement(motion.x * keep, motion.y, motion.z * keep);
					player.hurtMarked = true;
				}
				return null;
			}
		}
		return carving ? SnowboardControl.carveMomentumDecay() : SnowboardControl.momentumDecay();
	}

	private static Double applyMomentumSkis(ServerPlayer player, Integer id, Vec3 motion, double speed,
			double momentum, Input keys) {
		Integer hold = BRAKE_HOLD.get(id);
		if (hold != null) {
			player.setDeltaMovement(0.0D, motion.y, 0.0D);
			player.hurtMarked = true;
			MOMENTUM.remove(id);
			if (hold <= 1) {
				BRAKE_HOLD.remove(id);
			} else {
				BRAKE_HOLD.put(id, hold - 1);
			}
			return null;
		}
		boolean braking = AlpineSkiControl.isBrakingInput(player, keys);
		if (braking) {
			double braked = Math.max(speed, momentum) * AlpineSkiControl.brakeDecay();
			if (speed > 1.0E-6D) {
				double keep = braked / speed;
				player.setDeltaMovement(motion.x * keep, motion.y, motion.z * keep);
				player.hurtMarked = true;
			}
			if (braked <= AlpineSkiControl.brakeStopSpeed()) {
				player.setDeltaMovement(0.0D, motion.y, 0.0D);
				player.hurtMarked = true;
				MOMENTUM.remove(id);
				BRAKE_HOLD.put(id, AlpineSkiControl.brakeHoldTicks());
			} else {
				MOMENTUM.put(id, braked);
			}
			return null;
		}
		return AlpineSkiControl.momentumDecay();
	}

	private static void carve(ServerPlayer player) {
		Input input = player.getLastClientInput();
		double speed = player.getDeltaMovement().horizontalDistance();
		if (SnowboardControl.applyCarve(player, input, speed) == 0.0F) {
			return;
		}
		MOMENTUM.merge(player.getId(), player.getDeltaMovement().horizontalDistance(), Math::max);
		clampToMaxSpeed(player);
		player.hurtMarked = true;
	}

	private static void glidePush(ServerPlayer player) {
		if (SnowboardControl.isSnowboard(player) || !isOnSnow(player)) {
			return;
		}
		Vec3 motion = player.getDeltaMovement();
		if (motion.horizontalDistanceSqr() > MIN_MOTION_SQR) {
			Vec3 direction = new Vec3(motion.x, 0.0D, motion.z).normalize();
			player.addDeltaMovement(direction.scale(GLIDE_PUSH));
			player.hurtMarked = true;
		}
	}

	private static Vec3 descentDirection(ServerPlayer player) {
		Vec3 motion = player.getDeltaMovement();
		Vec3 horizontal = new Vec3(motion.x, 0.0D, motion.z);

		if (SnowboardControl.isSnowboard(player)) {
			if (horizontal.lengthSqr() > MIN_MOTION_SQR) {
				return horizontal.normalize();
			}
			double side = SnowboardControl.sideSign(player.getLastClientInput());
			return side == 0.0D ? null : SnowboardControl.sideLocked(player.getId(), player.getYRot(), side, false);
		}

		if (horizontal.lengthSqr() > MIN_MOTION_SQR) {
			return horizontal.normalize();
		}
		Vec3 desired = GlideSteering.desiredDirection(player);
		if (desired != null) {
			return desired;
		}
		return steerDirection(player);
	}

	private static Vec3 steerDirection(ServerPlayer player) {
		Vec3 travel = travelDirection(player);
		return travel == null ? null : GlideSteering.steer(travel, player);
	}
	private static Vec3 travelDirection(ServerPlayer player) {
		Vec3 motion = player.getDeltaMovement();
		if (motion.horizontalDistanceSqr() > MIN_MOTION_SQR) {
			return new Vec3(motion.x, 0.0D, motion.z).normalize();
		}
		if (SnowboardControl.isSnowboard(player)) {
			return null;
		}
		Vec3 look = player.getLookAngle();
		Vec3 horizontal = new Vec3(look.x, 0.0D, look.z);
		return horizontal.length() > 0.01D ? horizontal.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
	}

	public static boolean isOnSnow(Entity entity) {
		return scanGround(entity).snowGap() <= SNOW_TOUCH_GAP;
	}

	public static boolean isSnowLanding(Level level, BlockPos standing) {
		return isSnowAt(level, standing)
				|| isSnowAt(level, standing.above())
				|| isSnowAt(level, standing.below())
				|| isSnowAt(level, standing.below(2));
	}

	private static boolean isSnowAt(Level level, BlockPos pos) {
		return level.getBlockState(pos).is(BlockTags.SNOW);
	}

	public static GroundScan scanGround(Entity entity) {
		Level level = entity.level();
		long gameTime = level.getGameTime();
		boolean clientSide = level.isClientSide();
		int id = entity.getId();
		CachedScan cached = GROUND_SCAN.get(id);
		if (cached != null && cached.clientSide() == clientSide && cached.gameTime() == gameTime
				&& cached.level() == level) {
			return cached.scan();
		}
		GroundScan scan = computeGroundScan(level, entity);
		GROUND_SCAN.put(id, new CachedScan(gameTime, clientSide, level, scan));
		return scan;
	}

	public static GroundScan scanGroundStale(Entity entity, int maxAgeTicks) {
		Level level = entity.level();
		long gameTime = level.getGameTime();
		boolean clientSide = level.isClientSide();
		CachedScan cached = GROUND_SCAN.get(entity.getId());
		if (cached != null && cached.clientSide() == clientSide && cached.level() == level) {
			long age = gameTime - cached.gameTime();
			if (age >= 0L && age <= maxAgeTicks) {
				return cached.scan();
			}
		}
		return scanGround(entity);
	}

	private static GroundScan computeGroundScan(Level level, Entity entity) {
		double feet = entity.position().y;
		BlockPos base = entity.blockPosition();
		int bx = base.getX();
		int by = base.getY();
		int bz = base.getZ();
		double terrainGap = Double.MAX_VALUE;
		double snowGap = Double.MAX_VALUE;
		double snowSurfaceY = Double.NaN;
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int dx = -SCAN_RADIUS; dx <= SCAN_RADIUS; dx++) {
			for (int dz = -SCAN_RADIUS; dz <= SCAN_RADIUS; dz++) {
				for (int dy = 0; dy <= SCAN_DEPTH; dy++) {
					cursor.set(bx + dx, by - dy, bz + dz);
					BlockState state = level.getBlockState(cursor);
					if (state.isAir()) {
						continue;
					}
					double surface = cursor.getY() + state.getShape(level, cursor).max(Direction.Axis.Y);
					double gap = feet - surface;
					if (gap < -EMBED_TOLERANCE) {
						continue;
					}
					if (gap < terrainGap) {
						terrainGap = gap;
					}
					if (state.is(BlockTags.SNOW) && gap < snowGap) {
						snowGap = gap;
						snowSurfaceY = surface;
					}
				}
			}
		}
		return new GroundScan(terrainGap, snowGap, snowSurfaceY);
	}

	public static boolean isNearGroundForSpeed(Entity entity) {
		if (entity.onGround()) {
			return true;
		}
		return entity.getDeltaMovement().y <= 0.0D
				&& scanGround(entity).terrainGap() <= SnowboardControl.NEAR_GROUND_RANGE;
	}

	public static boolean isHoldingBrake(int id) {
		return BRAKE_HOLD.get(id) != null;
	}

	public static boolean isAgainstWall(Entity entity) {
		return entity.horizontalCollision;
	}

	public static boolean rotateHorizontalToward(Entity entity, float targetDegrees, float maxStepDegrees) {
		Vec3 motion = entity.getDeltaMovement();
		if (motion.x * motion.x + motion.z * motion.z < 1.0E-6D) {
			return false;
		}
		float currentDegrees = (float) Math.toDegrees(Math.atan2(motion.z, motion.x));
		float residual = Mth.wrapDegrees(targetDegrees - currentDegrees);
		if (Math.abs(residual) <= ALIGN_DEAD_ZONE_DEGREES) {
			return false;
		}
		float step = maxStepDegrees > 0.0F ? Mth.clamp(residual, -maxStepDegrees, maxStepDegrees) : 0.0F;
		if (step == 0.0F) {
			return false;
		}
		double rad = Math.toRadians(step);
		double cos = Math.cos(rad);
		double sin = Math.sin(rad);
		double x = motion.x * cos - motion.z * sin;
		double z = motion.z * cos + motion.x * sin;
		entity.setDeltaMovement(x, motion.y, z);
		entity.hurtMarked = true;
		return true;
	}

	private static void forgetPhysics(int id) {
		LAST_Y.remove(id);
		GROUND_SCAN.remove(id);
		DESCEND_ACCUM.remove(id);
		MOMENTUM.remove(id);
		HIT_TICKS.remove(id);
		BRAKE_HOLD.remove(id);
		LANDING_ADJUST.remove(id);
		LANDING_ADJUST_STEP.remove(id);
	}

	private static void forgetPlayer(int id) {
		forgetPhysics(id);
		PRE_STEP_HEIGHT.remove(id);
		PRE_GRAVITY.remove(id);
		APPLIED_GRAVITY.remove(id);
	}
}
