package com.hzhe9.skis.client;

import com.hzhe9.skis.SkisMod;
import com.hzhe9.skis.SkiAir;
import com.hzhe9.skis.SkiFlip;
import com.hzhe9.skis.SnowboardAxis;

import com.hzhe9.skis.AlpineSkiControl;
import com.hzhe9.skis.SnowboardControl;
import com.hzhe9.skis.config.SkisConfig;
import com.hzhe9.skis.SwingHooks;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import com.hzhe9.skis.platform.SkiPlatforms;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.Vec3;

public class SkisClient {
	private static ClientLevel trackedLevel;

	public static void initClient() {
		SwingHooks.setListener(player -> SkiState.triggerSwing(player.getId()));

		FirstPersonModelCompat.install();
	}

	public static void onClientJoin(Minecraft client) {
		trackedLevel = client.level;
		resetWorldState();
	}

	public record BoardSpec(Item item, ModelLayerLocation layer, Identifier texture,
			java.util.function.Supplier<LayerDefinition> layerDefinition,
			Function<ModelPart, BoardModel> modelFactory, String itemModelPrefix, String textureBase) {
	}

	public static java.util.List<BoardSpec> boardSpecs() {
		return java.util.List.of(
				new BoardSpec(SkisMod.MODERN_SKI, AlpineSkiModel.LAYER, AlpineSkiModel.TEXTURE,
						AlpineSkiModel::createLayerDefinition, AlpineSkiModel::new, "item/modern_ski", "ski_board"),
				new BoardSpec(SkisMod.SNOWBOARD, SnowboardModel.LAYER, SnowboardModel.TEXTURE,
						SnowboardModel::createLayerDefinition, SnowboardModel::new, "item/snowboard", "snowboard"));
	}

	public static void clientTick(Minecraft client) {
		if (client.level != trackedLevel) {
			trackedLevel = client.level;
			resetWorldState();
		}
		SkiState.tick();
		LocalPlayer self = client.player;
		if (client.level == null || self == null || !SkisMod.isSkiMotionActive(self)) {
			SkiViewSmoothing.reset();
		}
		if (client.level == null) {
			return;
		}
		SnowSpray.tick(client);
		GlideSounds.tick(client);
		tickMotion(client, self);
		tickAttitude(self);
		tickAlpineLean(self);
	}

	private static void tickMotion(Minecraft client, LocalPlayer self) {
		for (Player player : client.level.players()) {
			tickPlayerMotion(player, self);
		}
	}

	private static void tickPlayerMotion(Player player, LocalPlayer self) {
		if (!SkisMod.isSkiMotionActive(player)) {
			SnowboardControl.forget(player.getId(), true);
			AlpineSkiControl.forgetBody(player.getId(), true);
			HeadTurnSmoothing.forget(player.getId());
			return;
		}
		Input keys = player == self ? self.input.keyPresses : null;
		if (player == self) {
			boolean holdingJump = keys != null && keys.jump();
			SkiAir.tickClient(player, SkiAir.tuning(player), holdingJump,
					(angle, clean) -> SkiPlatforms.sendToServer(new SkiFlip.Payload((float) angle)));
		}
		tickBodyAndHead(player, self, keys);
	}

	private static void tickBodyAndHead(Player player, LocalPlayer self, Input keys) {
		boolean board = SnowboardControl.isSnowboard(player);
		float yaw;
		if (board) {
			SnowboardControl.ensureLocked(player.getId(), player.getYRot(), true);
			SnowboardControl.applyCarve(player, keys, player.getDeltaMovement().horizontalDistance());
			if (player == self) {
				SnowboardControl.alignCarveHeading(player, keys);
			}
			yaw = SnowboardControl.bodyYaw(player.getId(), player.getYRot(), true);
			if (player == self) {
				sendBoardAxis(self, yaw);
			}
		} else {
			AlpineSkiControl.ensureLocked(player.getId(), player.getYRot(), true);
			float bodyBefore = AlpineSkiControl.bodyYaw(player.getId(), player.getYRot(), true);
			AlpineSkiControl.turnBody(player.getId(), player.getYRot(), SnowboardControl.sideSign(keys), true);
			if (player == self && SkisConfig.viewFollowsSteering()) {
				SkiViewSmoothing.noteBodyInputTurn(Mth.wrapDegrees(
						AlpineSkiControl.bodyYaw(player.getId(), player.getYRot(), true) - bodyBefore));
			}
			if (keys != null && keys.forward()
					&& SnowboardControl.sideSign(keys) == 0.0D
					&& !ShoulderSurfingCompat.isActive()) {
				AlpineSkiControl.turnTowardView(player.getId(), player.getYRot(), player.getYRot(), true);
			}
			yaw = AlpineSkiControl.bodyYaw(player.getId(), player.getYRot(), true);
		}
		if (player == self) {
			player.yBodyRot = yaw;
			if (!board) {
				player.yBodyRotO = yaw;
			}
		}
		if (player == self) {
			if (board) {
				SnowboardControl.tickHead(player, keys);
			}
			if (ShoulderSurfingCompat.isActive()) {
				player.setYHeadRot(yaw + (board ? SnowboardControl.headOffset(player.getId(), true) : 0.0F));
			} else if (!player.isPassenger() && !player.isSleeping()) {
				//
				//
				player.setYHeadRot(yaw + Mth.wrapDegrees(
						HeadTurnSmoothing.tick(player.getId(), yaw, player.getYRot(), board)));
			}
		}
	}

	private static final float AXIS_SYNC_MIN_STEP_DEGREES = 0.05F;

	private static final int AXIS_SYNC_KEEPALIVE_TICKS = 20;

	private static float lastSentAxisDegrees;
	private static int lastAxisSentTick;
	private static boolean axisSent;

	private static void sendBoardAxis(LocalPlayer self, float yaw) {
		if (!SkiPlatforms.canSend(SnowboardAxis.Payload.TYPE)) {
			return;
		}
		boolean changed = !axisSent
				|| Math.abs(Mth.wrapDegrees(yaw - lastSentAxisDegrees)) >= AXIS_SYNC_MIN_STEP_DEGREES;
		boolean keepalive = !axisSent || self.tickCount - lastAxisSentTick >= AXIS_SYNC_KEEPALIVE_TICKS
				|| self.tickCount < lastAxisSentTick;
		if (!changed && !keepalive) {
			return;
		}
		SkiPlatforms.sendToServer(new SnowboardAxis.Payload(yaw));
		axisSent = true;
		lastSentAxisDegrees = yaw;
		lastAxisSentTick = self.tickCount;
	}

	private static void tickAttitude(LocalPlayer self) {
		if (self != null) {
			if (!SkisMod.isSkiMotionActive(self) || !SnowboardControl.isSnowboard(self)) {
				SnowboardControl.setTiltTarget(self.getId(), 0, true);
				SnowboardControl.tickTilt(self.getId(), true);
			} else {
				Input keys = self.input.keyPresses;
				boolean forward = keys != null && keys.forward();
				boolean backward = keys != null && keys.backward();
				int tilt = forward == backward ? 0 : (forward ? 1 : -1);
				SnowboardControl.setTiltTarget(self.getId(), tilt, true);
				SnowboardControl.tickTilt(self.getId(), true);
			}
		}
	}

	private static void tickAlpineLean(LocalPlayer self) {
		if (self == null) {
			return;
		}
		if (!SkisMod.isSkiMotionActive(self) || SnowboardControl.isSnowboard(self)) {
			AlpineSkiControl.clearTurnLean(self.getId());
			return;
		}
		AlpineSkiControl.tickTurnLean(self.getId(),
				AlpineSkiControl.bodyYaw(self.getId(), self.getYRot(), true));
	}

	private static final Map<Integer, Vec3> BRAKE_RAMP_DIR = new HashMap<>();
	private static final Map<Integer, Double> BRAKE_RAMP_SPEED = new HashMap<>();
	private static final Map<Integer, Integer> BRAKE_RAMP_TICKS = new HashMap<>();

	private static void forgetBrakeRamp(int id) {
		BRAKE_RAMP_DIR.remove(id);
		BRAKE_RAMP_SPEED.remove(id);
		BRAKE_RAMP_TICKS.remove(id);
	}

	private static final Map<Integer, Double> TICK_START_SPEED = new HashMap<>();

	public static void recordTickStart(LocalPlayer self) {
		if (self == null) {
			return;
		}
		int id = self.getId();
		if (!SkisMod.isSkiMotionActive(self)) {
			TICK_START_SPEED.remove(id);
			forgetBrakeRamp(id);
			return;
		}
		TICK_START_SPEED.put(id, self.getDeltaMovement().horizontalDistance());
	}

	public static void tickBrakeAfterTravel(LocalPlayer self) {
		if (self == null) {
			return;
		}
		int id = self.getId();
		if (!SkisMod.isSkiMotionActive(self)) {
			forgetBrakeRamp(id);
			return;
		}
		boolean board = SnowboardControl.isSnowboard(self);
		if (!board && AlpineSkiControl.isBrakeHolding(self)) {
			forgetBrakeRamp(id);
			return;
		}
		Vec3 motion = self.getDeltaMovement();
		boolean braking = board
				? SnowboardControl.isBrakingInput(self, self.input.keyPresses, true)
				: AlpineSkiControl.isBrakingInput(self, self.input.keyPresses);
		if (!braking) {
			forgetBrakeRamp(id);
			return;
		}
		Vec3 dir = BRAKE_RAMP_DIR.get(id);
		double s0;
		int n;
		if (dir == null) {
			double speed = motion.horizontalDistance();
			double start = TICK_START_SPEED.getOrDefault(id, speed);
			double entry = start > 1.0E-6D ? start : speed;
			dir = speed > 1.0E-6D ? new Vec3(motion.x / speed, 0.0D, motion.z / speed) : Vec3.ZERO;
			s0 = entry;
			n = 1;
			BRAKE_RAMP_DIR.put(id, dir);
			BRAKE_RAMP_SPEED.put(id, s0);
		} else {
			s0 = BRAKE_RAMP_SPEED.getOrDefault(id, 0.0D);
			n = BRAKE_RAMP_TICKS.getOrDefault(id, 0) + 1;
		}
		double step = board ? SnowboardControl.brakeDecay() : AlpineSkiControl.brakeDecay();
		double speed = s0 * Math.pow(step, n);
		if (speed <= AlpineSkiControl.brakeStopSpeed()) {
			speed = 0.0D;
		}
		BRAKE_RAMP_TICKS.put(id, n);
		self.setDeltaMovement(dir.x * speed, motion.y, dir.z * speed);
		if (speed <= 0.0D) {
			forgetBrakeRamp(id);
			if (!board) {
				AlpineSkiControl.startBrakeHold(self);
			}
		}
	}

	private static void resetWorldState() {
		SnowSpray.forgetAll();
		TICK_START_SPEED.clear();
		SkiState.clear();
		SnowboardControl.forgetAll(true);
		AlpineSkiControl.forgetBodyAll(true);
		SkiAir.forgetAllClient();
		SkiViewSmoothing.reset();
		HeadTurnSmoothing.forgetAll();
		axisSent = false;
	}
}
