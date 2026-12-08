package com.hzhe9.skis.client;

import com.hzhe9.skis.SkiGlide;
import com.hzhe9.skis.SkisMod;
import com.hzhe9.skis.SnowboardControl;
import com.hzhe9.skis.util.IdMap;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import com.hzhe9.skis.util.SkiKeys;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

public final class SnowSpray {
	private static final ParticleOptions SNOW = ParticleTypes.ITEM_SNOWBALL;
	private static final boolean DEBUG_LOG = false;
	private static final double MIN_SPEED = 0.06D;
	private static final double AIR_RANGE = 1.5D;
	private static final double CULL_DISTANCE_SQR = 1024.0D;
	private static final double SPRAY_PER_SPEED = 12.0D;
	private static final int SPRAY_MAX_PER_SIDE = 8;
	private static final int SPRAY_MIN_PER_SIDE = 1;
	private static final double FLURRY_PER_SPEED = 20.0D;
	private static final int FLURRY_MAX_PER_SIDE = 14;
	private static final int FLURRY_MIN_PER_SIDE = 1;
	private static final double APEX_SPEED_LO = 0.10D;
	private static final double APEX_SPEED_HI = 0.85D;
	private static final double APEX_LOW_FROM = 0.20D;
	private static final double APEX_LOW_TO = 1.00D;
	private static final double APEX_HIGH_FROM = 0.40D;
	private static final double APEX_HIGH_TO = 2.30D;
	private static final double FLURRY_APEX_TURN_BONUS = 0.35D;
	private static final double FLURRY_APEX_CAP = 2.80D;
	private static final double FLURRY_HIGH_FRACTION = 0.65D;
	private static final int FLURRY_HIGH_LIFETIME = 34;
	private static final double PARTICLE_GRAVITY = 0.04D;
	private static final double PARTICLE_DRAG = 0.98D;
	private static final int TURN_EXTRA_PER_SIDE = 4;
	private static final double TURN_DEGREES_PER_TICK = 1.0D;
	private static final double TURN_MIN_SPEED = 0.25D;

	private static final boolean SINGLE_SIDE_SPRAY = true;
	private static final double BIAS_COUNT_MUL = 2.0D;
	private static final double BIAS_OUTWARD_MUL = 1.5D;
	private static final double BIAS_APEX_BONUS = 0.80D;
	private static final double END_OFFSET = 0.85D;
	private static final double END_SPREAD = 0.40D;
	private static final double END_LATERAL = 0.55D;
	private static final int END_EXTRA_PER_TICK = 8;
	private static final double LATERAL_MIN = 0.10D;
	private static final double LATERAL_MAX = 0.80D;
	private static final double OUTWARD_MIN = 0.10D;
	private static final double OUTWARD_MAX = 0.42D;
	private static final double OUTWARD_JITTER = 0.06D;
	private static final double ALONG_JITTER = 0.10D;
	private static final double UPWARD = 0.30D;
	private static final double BACKWARD = 0.16D;
	private static final double SPREAD = 0.16D;
	private static final double FLECK_LATERAL_MIN = 0.20D;
	private static final double FLECK_LATERAL_MAX = 1.10D;
	private static final double FLECK_OUTWARD_MIN = 0.22D;
	private static final double FLECK_OUTWARD_MAX = 0.58D;
	private static final double FLECK_OUTWARD_JITTER = 0.10D;
	private static final double FLECK_SPREAD = 0.22D;
	private static final double FLECK_UPWARD_MIN = 0.30D;
	private static final double FLECK_UPWARD_MAX = 1.00D;
	private static final double Y_OFFSET = 0.05D;
	private static final double Y_JITTER = 0.05D;

	private static final double BURST_DROP = 0.08D;
	private static final double BURST_MIN_SPEED = 0.12D;
	private static final double BURST_PER_DROP = 450.0D;
	private static final int BURST_MAX = 160;
	private static final int BURST_COOLDOWN_TICKS = 3;
	private static final double BURST_UPWARD = 0.5D;
	private static final double BURST_RADIUS = 0.75D;
	private static final double GROUND_TOUCH_TOLERANCE = 0.15D;
	private static final double FALL_TOLERANCE = 0.10D;

	private static final class PlayerState {
		double speed;
		double dir;
		int cooldown;
		boolean grounded;
		boolean hasSpeed;
		boolean hasDir;
		boolean hasGrounded;
	}

	private static final IdMap<PlayerState> STATE = new IdMap<>();
	private static int DEBUG_TICKS = 0;

	private SnowSpray() {
	}

	public static void tick(Minecraft client) {
		ClientLevel level = client.level;
		if (level == null) {
			return;
		}
		boolean scanThisTick = level.getGameTime() % 2L == 0L;
		Vec3 camera = client.gameRenderer.getMainCamera().getPosition();
		for (Player player : level.players()) {
			int id = player.getId();
			if (player.distanceToSqr(camera) > CULL_DISTANCE_SQR) {
				forget(id);
				continue;
			}
			if (!SkisMod.isSkiMotionActive(player)) {
				forget(id);
				continue;
			}
			double speed = player.getDeltaMovement().horizontalDistance();
			PlayerState state = STATE.get(id);
			if (state == null) {
				state = new PlayerState();
				STATE.put(id, state);
			}
			double last = state.speed;
			boolean hasLast = state.hasSpeed;
			state.speed = speed;
			state.hasSpeed = true;
			boolean turning = false;
			double turnDelta = 0.0D;
			if (speed >= 1.0E-4D) {
				Vec3 motion = player.getDeltaMovement();
				double dir = Math.atan2(motion.z, motion.x);
				double lastDir = state.dir;
				boolean hasLastDir = state.hasDir;
				state.dir = dir;
				state.hasDir = true;
				if (hasLastDir) {
					double delta = dir - lastDir;
					while (delta > Math.PI) {
						delta -= Math.PI * 2.0D;
					}
					while (delta < -Math.PI) {
						delta += Math.PI * 2.0D;
					}
					turning = speed >= TURN_MIN_SPEED
							&& Math.abs(delta) > Math.toRadians(TURN_DEGREES_PER_TICK) - 1.0E-9D;
					turnDelta = delta;
				}
			}
			int cooldown = state.cooldown;
			if (cooldown > 0) {
				state.cooldown = cooldown - 1;
			}
			SkiGlide.GroundScan scan = scanThisTick
					? SkiGlide.scanGround(player)
					: SkiGlide.scanGroundStale(player, 1);
			double snowGap = scan.snowGap();
			double surface = scan.snowSurfaceY();
			if (DEBUG_LOG && ++DEBUG_TICKS % 20 == 0) {
				SkisMod.LOGGER.info("[skis] snowspray feetY=" + player.getY() + " surface=" + surface
						+ " snowGap=" + snowGap + " terrainGap=" + scan.terrainGap() + " speed=" + speed
						+ " turning=" + turning + " range=" + AIR_RANGE);
			}
			if (Double.isNaN(surface) || snowGap > AIR_RANGE) {
				state.grounded = false;
				state.hasGrounded = true;
				continue;
			}
			boolean grounded = snowGap <= GROUND_TOUCH_TOLERANCE;
			boolean wasGrounded = state.hasGrounded && state.grounded;
			state.grounded = grounded;
			state.hasGrounded = true;
			if (hasLast && cooldown == 0
					&& wasGrounded && grounded
					&& Math.abs(player.getDeltaMovement().y) < FALL_TOLERANCE
					&& last > BURST_MIN_SPEED && last - speed > BURST_DROP) {
				burst(level, player, last - speed, surface);
				state.cooldown = BURST_COOLDOWN_TICKS;
			}
			if (speed < MIN_SPEED) {
				continue;
			}
			SkiKeys keys = player == client.player ? SkisClient.keysOf(client.player) : null;
			spray(level, player, speed, turning, turnDelta, surface, keys);
		}
	}

	private static void spray(ClientLevel level, Player player, double speed, boolean turning, double turnDelta,
			double surface, SkiKeys keys) {
		Vec3 motion = player.getDeltaMovement();
		double dirX = motion.x / speed;
		double dirZ = motion.z / speed;
		double rightX = -dirZ;
		double rightZ = dirX;
		RandomSource random = player.getRandom();
		boolean snowboard = SnowboardControl.isSnowboard(player);
		int biasEnd = (snowboard && keys != null && keys.forward() != keys.backward())
				? (keys.forward() ? -1 : 1) : 0;
		int biasSide = snowboard
				? (keys != null && biasEnd != 0 && turning && turnDelta != 0.0D ? (turnDelta > 0.0D ? -1 : 1) : 0)
				: (int) SnowboardControl.sideSign(keys);
		if (speed < TURN_MIN_SPEED) {
			biasSide = 0;
			biasEnd = 0;
		}
		boolean symmetricTurn = turning && biasSide == 0 && biasEnd == 0;
		int flecks = Mth.clamp((int) (SPRAY_MIN_PER_SIDE + (speed - MIN_SPEED) * SPRAY_PER_SPEED + 1.0E-9D),
				SPRAY_MIN_PER_SIDE, SPRAY_MAX_PER_SIDE);
		int flurries = Mth.clamp((int) (FLURRY_MIN_PER_SIDE + (speed - MIN_SPEED) * FLURRY_PER_SPEED + 1.0E-9D),
				FLURRY_MIN_PER_SIDE, FLURRY_MAX_PER_SIDE);
		double spawnY = Math.min(surface, player.getY() - 0.05D) + Y_OFFSET;
		double fan = 1.0D + 1.6D * Mth.clamp((speed - MIN_SPEED) / (APEX_SPEED_HI - MIN_SPEED), 0.0D, 1.0D);
		for (int side = -1; side <= 1; side += 2) {
			spawnSide(player, random, side, biasSide, snowboard, turning, symmetricTurn, speed, flecks, flurries,
					spawnY, fan, rightX, rightZ, dirX, dirZ);
		}
		if (biasEnd != 0) {
			spawnBoardEnd(player, random, biasEnd, biasSide, turning, speed, spawnY, fan, rightX, rightZ, dirX, dirZ);
		}
	}

	private static void spawnSide(Player player, RandomSource random, int side, int biasSide, boolean snowboard,
			boolean turning, boolean symmetricTurn, double speed, int flecks, int flurries, double spawnY, double fan,
			double rightX, double rightZ, double dirX, double dirZ) {
		int biased = side == biasSide ? 1 : 0;
		int fleckCount = biased != 0 ? (int) (flecks * BIAS_COUNT_MUL) : flecks;
		int turnExtra = biased != 0 ? (turning ? TURN_EXTRA_PER_SIDE : 0)
				: (symmetricTurn ? TURN_EXTRA_PER_SIDE : 0);
		int flurryCount = (biased != 0 ? (int) (flurries * BIAS_COUNT_MUL) : flurries) + turnExtra;
		if (SINGLE_SIDE_SPRAY && biasSide != 0 && side != biasSide) {
			fleckCount = 0;
			flurryCount = 0;
		}
		spawnFlecks(player, random, side, biased, fleckCount, spawnY, rightX, rightZ, dirX, dirZ);
		spawnFlurries(player, random, side, biased, flurryCount, symmetricTurn, speed, spawnY, fan,
				rightX, rightZ, dirX, dirZ);
	}

	private static void spawnFlecks(Player player, RandomSource random, int side, int biased, int fleckCount,
			double spawnY, double rightX, double rightZ, double dirX, double dirZ) {
		for (int i = 0; i < fleckCount; i++) {
			double lateral = side * fleckLateral(random);
			double out = side * (fleckOutward(random) + random.nextDouble() * FLECK_OUTWARD_JITTER);
			if (biased != 0) {
				out *= BIAS_OUTWARD_MUL;
			}
			double along = (random.nextDouble() - 0.5D) * 2.0D * ALONG_JITTER - BACKWARD;
			double up = UPWARD * (FLECK_UPWARD_MIN
					+ random.nextDouble() * (FLECK_UPWARD_MAX - FLECK_UPWARD_MIN));
			spawn(player.getX() + rightX * lateral + fleckJitter(random),
					spawnY + yJitter(random),
					player.getZ() + rightZ * lateral + fleckJitter(random),
					rightX * out + dirX * along,
					up,
					rightZ * out + dirZ * along, 0);
		}
	}

	private static void spawnFlurries(Player player, RandomSource random, int side, int biased, int flurryCount,
			boolean symmetricTurn, double speed, double spawnY, double fan,
			double rightX, double rightZ, double dirX, double dirZ) {
		for (int i = 0; i < flurryCount; i++) {
			boolean high = random.nextDouble() < FLURRY_HIGH_FRACTION;
			double apex = randomApex(random, high, symmetricTurn, speed);
			if (biased != 0) {
				apex = Math.min(apex + BIAS_APEX_BONUS, FLURRY_APEX_CAP);
			}
			double vy = riseFor(apex);
			double lateral = side * lateralOffset(random);
			double out = side * (outwardSpeed(random) + random.nextDouble() * OUTWARD_JITTER) * fan;
			if (biased != 0) {
				out *= BIAS_OUTWARD_MUL;
			}
			double along = (random.nextDouble() - 0.5D) * 2.0D * ALONG_JITTER - BACKWARD;
			spawn(player.getX() + rightX * lateral + jitter(random),
					spawnY + yJitter(random),
					player.getZ() + rightZ * lateral + jitter(random),
					rightX * out + dirX * along, vy, rightZ * out + dirZ * along,
					high ? FLURRY_HIGH_LIFETIME : 0);
		}
	}

	private static void spawnBoardEnd(Player player, RandomSource random, int biasEnd, int biasSide, boolean turning,
			double speed, double spawnY, double fan, double rightX, double rightZ, double dirX, double dirZ) {
		Vec3 front = SnowboardControl.frontLocked(player.getId(), player.getYRot(), true);
		double frontX = front.x;
		double frontZ = front.z;
		double endRightX = -frontZ;
		double endRightZ = frontX;
		double endX = player.getX() + frontX * (biasEnd * END_OFFSET);
		double endZ = player.getZ() + frontZ * (biasEnd * END_OFFSET);
		int endCount = END_EXTRA_PER_TICK + (turning ? TURN_EXTRA_PER_SIDE : 0);
		boolean endOneSide = SINGLE_SIDE_SPRAY && biasSide != 0;
		for (int i = 0; i < endCount; i++) {
			double lateral = endOneSide
					? biasSide * (0.15D + random.nextDouble() * 0.85D) * END_LATERAL
					: (random.nextDouble() * 2.0D - 1.0D) * END_LATERAL;
			double alongOffset = (random.nextDouble() * 2.0D - 1.0D) * END_SPREAD;
			boolean high = random.nextDouble() < FLURRY_HIGH_FRACTION;
			double apex = Math.min(randomApex(random, high, turning, speed) + BIAS_APEX_BONUS, FLURRY_APEX_CAP);
			double out = endOneSide
					? biasSide * (outwardSpeed(random) + random.nextDouble() * OUTWARD_JITTER) * fan
					: ((lateral >= 0.0D ? 1.0D : -1.0D) * outwardSpeed(random)
							+ randomSign(random) * OUTWARD_JITTER) * fan;
			double along = (random.nextDouble() - 0.5D) * 2.0D * ALONG_JITTER - BACKWARD;
			spawn(endX + endRightX * lateral + frontX * alongOffset + jitter(random),
					spawnY + yJitter(random),
					endZ + endRightZ * lateral + frontZ * alongOffset + jitter(random),
					rightX * out + dirX * along, riseFor(apex), rightZ * out + dirZ * along,
					high ? FLURRY_HIGH_LIFETIME : 0);
		}
	}

	private static double lateralOffset(RandomSource random) {
		return LATERAL_MIN + random.nextDouble() * (LATERAL_MAX - LATERAL_MIN);
	}

	private static double outwardSpeed(RandomSource random) {
		return OUTWARD_MIN + random.nextDouble() * (OUTWARD_MAX - OUTWARD_MIN);
	}

	private static double fleckLateral(RandomSource random) {
		return FLECK_LATERAL_MIN + random.nextDouble() * (FLECK_LATERAL_MAX - FLECK_LATERAL_MIN);
	}

	private static double fleckOutward(RandomSource random) {
		return FLECK_OUTWARD_MIN + random.nextDouble() * (FLECK_OUTWARD_MAX - FLECK_OUTWARD_MIN);
	}

	private static double fleckJitter(RandomSource random) {
		return (random.nextDouble() - 0.5D) * FLECK_SPREAD;
	}

	private static double randomSign(RandomSource random) {
		return random.nextBoolean() ? 1.0D : -1.0D;
	}

	private static double randomApex(RandomSource random, boolean high, boolean turnBonus, double speed) {
		double t = Mth.clamp((speed - APEX_SPEED_LO) / (APEX_SPEED_HI - APEX_SPEED_LO), 0.0D, 1.0D);
		double lo = Mth.lerp(t, APEX_LOW_FROM, APEX_LOW_TO);
		double hi = Mth.lerp(t, APEX_HIGH_FROM, APEX_HIGH_TO);
		double mid = (lo + hi) * 0.5D;
		double apex = high
				? mid + random.nextDouble() * (hi - mid)
				: lo + random.nextDouble() * (mid - lo);
		if (turnBonus) {
			apex += FLURRY_APEX_TURN_BONUS;
		}
		return Math.min(apex, FLURRY_APEX_CAP);
	}

	private static double riseFor(double apexBlocks) {
		double target = Mth.clamp(apexBlocks, 0.0D, FLURRY_APEX_CAP);
		double lo = 0.0D;
		double hi = 0.1D;
		while (apexOf(hi) < target && hi < 4.0D) {
			hi *= 2.0D;
		}
		for (int i = 0; i < 24; i++) {
			double mid = (lo + hi) * 0.5D;
			if (apexOf(mid) < target) {
				lo = mid;
			} else {
				hi = mid;
			}
		}
		return (lo + hi) * 0.5D;
	}

	private static double apexOf(double vy) {
		double y = 0.0D;
		double v = vy;
		double apex = 0.0D;
		for (int t = 0; t < 240; t++) {
			v -= PARTICLE_GRAVITY;
			y += v;
			if (y > apex) {
				apex = y;
			}
			if (v <= 0.0D && y <= 0.0D) {
				break;
			}
			v *= PARTICLE_DRAG;
		}
		return apex;
	}

	private static void spawn(double x, double y, double z, double vx, double vy, double vz, int lifetime) {
		Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
		if (camera.distanceToSqr(x, y, z) > CULL_DISTANCE_SQR) {
			return;
		}
		Particle particle = Minecraft.getInstance().particleEngine.createParticle(SNOW, x, y, z, vx, vy, vz);
		if (particle != null) {
			particle.setParticleSpeed(vx, vy, vz);
			if (lifetime > 0 && particle.getLifetime() < lifetime) {
				particle.setLifetime(lifetime);
			}
		}
	}

	private static void burst(ClientLevel level, Player player, double drop, double surface) {
		RandomSource random = player.getRandom();
		int count = Mth.clamp((int) (drop * BURST_PER_DROP), 1, BURST_MAX);
		double y = surface + Y_OFFSET;
		for (int i = 0; i < count; i++) {
			double angle = random.nextDouble() * Math.PI * 2.0D;
			double radius = random.nextDouble() * BURST_RADIUS;
			double dx = Math.cos(angle) * radius;
			double dz = Math.sin(angle) * radius;
			spawn(player.getX() + dx, y + yJitter(random), player.getZ() + dz,
					dx * 0.8D, BURST_UPWARD * (0.6D + random.nextDouble()), dz * 0.8D, 0);
		}
	}

	private static double jitter(RandomSource random) {
		return (random.nextDouble() - 0.5D) * SPREAD;
	}

	private static double yJitter(RandomSource random) {
		return (random.nextDouble() - 0.5D) * 2.0D * Y_JITTER;
	}

	private static void forget(int id) {
		STATE.remove(id);
	}

	public static void forgetAll() {
		STATE.clear();
	}
}
