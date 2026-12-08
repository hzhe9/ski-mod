package com.hzhe9.skis.client;

import com.hzhe9.skis.AlpineSkiControl;
import com.hzhe9.skis.SkisMod;
import com.hzhe9.skis.SnowboardControl;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

public final class SkiViewSmoothing {
	private static final float VIEW_EPSILON = 0.01F;

	private static final float BODY_STEP_EPSILON = 1.0E-4F;

	private static final float VIEW_FOLLOW_ACCEL_DEG_PER_SEC2 = 1200.0F;

	private static final float MAX_FRAME_DT_TICKS = 1.0F;

	private static float bodyPrev;
	private static float bodyLast;
	private static float bodyRender = Float.NaN;
	private static float renderLast = Float.NaN;
	private static float headOffset = Float.NaN;
	private static float bodyInputStep;
	private static float followFraction;
	private static float followRate;
	private static float lastPartialTick = Float.NaN;

	private static boolean tracked;
	private static int trackedId = Integer.MIN_VALUE;
	private static boolean trackedSnowboard;
	private static float turnStart = Float.NaN;

	private SkiViewSmoothing() {
	}

	public static void frame(LocalPlayer player, float partialTick) {
		if (player == null || player.isPassenger()
				|| !SkisMod.isSkiMotionActive(player)) {
			reset();
			return;
		}
		if (ShoulderSurfingCompat.isActive()) {
			reset();
			return;
		}
		boolean snowboard = SnowboardControl.isSnowboard(player);
		float bodyNow = snowboard
				? SnowboardControl.bodyYaw(player.getId(), player.getYRot(), true)
				: AlpineSkiControl.bodyYaw(player.getId(), player.getYRot(), true);

		boolean newTick = Float.isNaN(lastPartialTick)
				|| partialTick < lastPartialTick
				|| bodyNow != bodyLast;
		if (!tracked || trackedId != player.getId() || trackedSnowboard != snowboard) {
			bodyPrev = bodyNow;
			bodyLast = bodyNow;
			bodyRender = bodyNow;
			renderLast = bodyNow;
			headOffset = limitView(Mth.wrapDegrees(player.getYRot() - bodyNow));
			bodyInputStep = 0.0F;
			followFraction = 0.0F;
			followRate = 0.0F;
			tracked = true;
			trackedId = player.getId();
			trackedSnowboard = snowboard;
		} else if (newTick) {
			bodyPrev = bodyLast;
			bodyLast = bodyNow;
			float tickStep = Mth.wrapDegrees(bodyNow - bodyPrev);
			float inputStep = Mth.wrapDegrees(bodyInputStep);
			bodyInputStep = 0.0F;
			followFraction = Math.abs(tickStep) < BODY_STEP_EPSILON
					? 0.0F
					: Mth.clamp(inputStep / tickStep, 0.0F, 1.0F);
		}
		bodyRender = bodyPrev + Mth.wrapDegrees(bodyNow - bodyPrev) * partialTick;

		float bodyStep = Mth.wrapDegrees(bodyRender - renderLast);
		renderLast = bodyRender;
		float dt = frameDeltaSeconds(partialTick);
		float desired = bodyStep * followFraction;
		float followStep;
		if (dt <= 0.0F) {
			followStep = desired;
		} else {
			float desiredRate = desired / dt;
			followRate += Mth.clamp(desiredRate - followRate,
					-VIEW_FOLLOW_ACCEL_DEG_PER_SEC2 * dt, VIEW_FOLLOW_ACCEL_DEG_PER_SEC2 * dt);
			followStep = followRate * dt;
		}
		headOffset = limitView(Mth.wrapDegrees(headOffset - (bodyStep - followStep)));

		float correction = Mth.wrapDegrees(bodyRender + headOffset - player.getYRot());
		if (Math.abs(correction) > VIEW_EPSILON) {
			turnView(player, correction);
		}
	}

	private static float limitView(float offset) {
		if (!Minecraft.getInstance().options.getCameraType().isFirstPerson()) {
			return offset;
		}
		return Mth.clamp(offset, -SnowboardControl.HEAD_MODEL_LIMIT_DEGREES,
				SnowboardControl.HEAD_MODEL_LIMIT_DEGREES);
	}

	public static void noteBodyInputTurn(float degrees) {
		if (degrees == 0.0F || !Float.isFinite(degrees)) {
			return;
		}
		bodyInputStep += degrees;
	}

	public static void turnStart(LocalPlayer player) {
		turnStart = player.getYRot();
	}

	public static void turnEnd(LocalPlayer player) {
		if (!tracked || Float.isNaN(turnStart)) {
			return;
		}
		float applied = Mth.wrapDegrees(player.getYRot() - turnStart);
		turnStart = Float.NaN;
		if (applied == 0.0F) {
			return;
		}
		headOffset = Mth.wrapDegrees(headOffset + applied);
	}

	private static float frameDeltaSeconds(float partialTick) {
		float last = lastPartialTick;
		lastPartialTick = partialTick;
		if (!Float.isFinite(partialTick) || !Float.isFinite(last)) {
			return 0.0F;
		}
		float dtTicks = partialTick - last;
		if (dtTicks < 0.0F) {
			dtTicks += 1.0F;
		}
		return Mth.clamp(dtTicks, 0.0F, MAX_FRAME_DT_TICKS) / 20.0F;
	}

	public static void reset() {
		tracked = false;
		trackedId = Integer.MIN_VALUE;
		bodyRender = Float.NaN;
		renderLast = Float.NaN;
		headOffset = Float.NaN;
		turnStart = Float.NaN;
		bodyInputStep = 0.0F;
		followFraction = 0.0F;
		followRate = 0.0F;
		lastPartialTick = Float.NaN;
	}

	public static void turnView(LocalPlayer player, float degrees) {
		if (degrees == 0.0F || !Float.isFinite(degrees)) {
			return;
		}
		player.setYRot(player.getYRot() + degrees);
		player.yRotO += degrees;
		player.setYHeadRot(player.getYHeadRot() + degrees);
		player.yHeadRotO += degrees;
	}
}
