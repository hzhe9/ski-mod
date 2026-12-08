package com.hzhe9.skis.client;

import com.hzhe9.skis.SnowboardControl;
import com.hzhe9.skis.util.IdMap;
import net.minecraft.util.Mth;

public final class HeadTurnSmoothing {
	public static final float HEAD_TURN_SWEEP_DEGREES_PER_TICK = 24.0F;

	private static final float HEAD_TURN_SNAP_DEGREES = 1.0F;

	private static final class State {
		float angle;
		boolean sweeping;
		boolean snowboard;
	}

	private static final IdMap<State> STATES = new IdMap<>();

	private HeadTurnSmoothing() {
	}

	public static float tick(int entityId, float bodyYaw, float viewYaw, boolean snowboard) {
		float offset = viewYaw - bodyYaw;
		if (!Float.isFinite(offset)) {
			return offset;
		}
		float target = SnowboardControl.headModelOffset(offset);
		float viewOffset = Mth.wrapDegrees(offset);

		State state = STATES.get(entityId);
		if (state == null || state.snowboard != snowboard) {
			state = new State();
			state.angle = target;
			state.snowboard = snowboard;
			STATES.put(entityId, state);
			return target;
		}

		//
		float followDelta = Mth.wrapDegrees(target - state.angle);
		boolean viewInsideLimit = Math.abs(viewOffset) <= SnowboardControl.HEAD_MODEL_LIMIT_DEGREES;
		if (!state.sweeping && viewInsideLimit && Math.abs(followDelta) <= SnowboardControl.HEAD_MODEL_LIMIT_DEGREES) {
			state.angle = target;
			return target;
		}

		state.sweeping = true;
		float delta = target - state.angle;
		if (Math.abs(delta) <= HEAD_TURN_SNAP_DEGREES) {
			state.angle = target;
			state.sweeping = false;
			return target;
		}
		state.angle += Mth.clamp(delta, -HEAD_TURN_SWEEP_DEGREES_PER_TICK, HEAD_TURN_SWEEP_DEGREES_PER_TICK);
		if (Math.abs(target - state.angle) <= HEAD_TURN_SNAP_DEGREES) {
			state.angle = target;
			state.sweeping = false;
			return target;
		}
		return state.angle;
	}

	public static void forget(int entityId) {
		STATES.remove(entityId);
	}

	public static void forgetAll() {
		STATES.clear();
	}
}
