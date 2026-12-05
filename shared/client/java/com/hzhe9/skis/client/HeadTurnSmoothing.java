package com.hzhe9.skis.client;

import com.hzhe9.skis.SnowboardControl;
import com.hzhe9.skis.util.IdMap;
import net.minecraft.util.Mth;

/**
 * <b>第三人称头模型的「扭头」过渡</b>：把 {@link SnowboardControl#headModelOffset} 那个
 * 无状态的 ±120° 夹包成一条按 tick 推进的角速度路径 —— 只在<b>视角扫过正背后</b>（相对角越过 ±180°、
 * 头的目标从 +120 翻到 −120 或反过来）时生效，其余时候与旧实现<b>逐字一致</b>。
 *
 * <p><b>为什么需要它</b>：{@code headModelOffset} 先把相对角 {@code Mth.wrapDegrees} 折到 (−180°, 180°]
 * 再夹 ±120，于是视角从背后这一点跨过去时（+179 → −179），夹出来的目标从 <b>+120 直接翻成 −120</b> ——
 * 一 tick 之内头模型横穿 240°（看上去像「头一下从左甩到右」，用户 2026-11-19 的口径：要一个慢一点的扭头过程）。
 * 这条规则本身没错（|rel| ≥ 120 就停在限位上），缺的是「从一侧绕到另一侧」的那段路。
 *
 * <p><b>两条路</b>（每 tick 一次，只对本机玩家）：
 * <ol>
 *   <li><b>普通跟随仍 1:1</b>：目标与当前平滑值的<b>原差</b>（不折圈）≤ {@link SnowboardControl#HEAD_MODEL_LIMIT_DEGREES}
 *       120° 时，直接返回 {@code headModelOffset(视 yaw − 身体朝向)} —— <b>逐 tick 逐字等于旧值</b>，
 *       没有滞后、没有插值；平滑值也随手写成同一个数，不积累任何偏移。<b>必须用原差</b>：
 *       翻侧的原差是 240°，折圈之后恰好等于 120，用折圈量会把翻侧误判成普通跟随（正是「瞬间翻侧」的来源）。</li>
 *   <li><b>只有需要翻侧时才扭头</b>：上式 > 120°（等价于「翻侧：+120 → −120」）时进入扭头状态，
 *       每 tick 朝目标走 {@link #HEAD_TURN_SWEEP_DEGREES_PER_TICK} 24°，残余 &lt;
 *       {@link #HEAD_TURN_SNAP_DEGREES} 1° 时吸附并退出（那 240° 的翻侧走 <b>10 tick ≈ 0.5 s</b>）。</li>
 * </ol>
 *
 * <p><b>绕过正前方，不从后脑绕</b>：翻侧那段用<b>不折圈的原差</b> {@code target − state.angle} 定步长方向。
 * 两端都落在 [−120°, +120°] 内，原差 ∈ [−240°, +240°]，<b>符号一变就必然经过 0°（正前方）</b>：
 * +120 → +96 → … → 0 → … → −96 → −120，共 10 步。绝不走折圈后的 120° 短弧 ——
 * 从<b>模型背后（后脑那一侧）</b>抄过去的话，现实的脖子从背后绕不过去，只有从胸前过去才是可动的姿势
 * （用户 2026-11-23 的口径：头要从前面转过去）。
 *
 * <p><b>与 26.2 同值</b>：两边的头模型限位都是 ±{@link SnowboardControl#HEAD_MODEL_LIMIT_DEGREES} 120°，
 * 所以翻侧都是 240°、10 tick（0.5 s），判据与路径逐字相同。
 *
 * <p><b>转身途中再反向</b>：原差天然取「当前平滑值 → 新目标」的直线，视角中途又转回来时下一 tick 就按新目标
 * 重新定步长方向（仍在 [−120°, +120°] 内线性走），不会出现绕圈突变或跳变。
 *
 * <p><b>状态按实体 id 存</b>（{@link IdMap}，上限 64 条、超了淘汰最旧）：平滑值 + 是否在扭头 +
 * 当时是哪块板（换板即作废）。脱板 / 不滑行（{@code SkisClient#tickPlayerMotion} 的清理支路）与换世界
 * （{@code SkisClient#resetWorldState}）各清一次。
 * <b>只有本机玩家</b>会写这张表（与旧的写入点一致：远端玩家的 {@code yHeadRot} 由服务端同步）。
 */
public final class HeadTurnSmoothing {
	/**
	 * 扭头时的角速度（度/tick）：24°/tick，翻侧那 <b>240°</b>（头模型限位 ±120°）正好走
	 * <b>10 tick（0.5 s）</b>。
	 * 想更慢就调小（12°/tick ⇒ 20 tick），想更快就调大；只影响翻侧那一段，普通跟随不看它。
	 */
	public static final float HEAD_TURN_SWEEP_DEGREES_PER_TICK = 24.0F;

	/** 走到目标多远以内算「到了」（度）：吸附掉浮点残差并退出扭头状态，下一 tick 起恢复 1:1。 */
	private static final float HEAD_TURN_SNAP_DEGREES = 1.0F;

	/** 一条实体 id 的扭头状态。 */
	private static final class State {
		/**
		 * 当前平滑值（度，<b>始终留在 [−120°, +120°]</b>：翻侧沿原差线性穿过 0°，
		 * 不再借 {@code target + 360·k} 那种超圈等价角）。
		 */
		float angle;
		/** 是否正在扭头（true ＝ 按 {@link #HEAD_TURN_SWEEP_DEGREES_PER_TICK} 朝目标走）。 */
		boolean sweeping;
		/** 这张状态属于哪块板（单板 / 双板）：换板即作废，从头按当前视角起算。 */
		boolean snowboard;
	}

	/** 实体 id → 扭头状态（只写本机玩家）。 */
	private static final IdMap<State> STATES = new IdMap<>();

	private HeadTurnSmoothing() {
	}

	/**
	 * 推进一 tick，返回<b>头模型相对身体朝向的 yaw</b>（度，落在 [−120°, +120°]：翻侧沿原差穿过正前方的 0°）。
	 *
	 * <p>调用方照旧写 {@code yHeadRot = 身体朝向 + Mth.wrapDegrees(本方法(...))}（那层 {@code wrapDegrees}
	 * 现在只是无害的兜底：返回值本身已不超圈）。
	 *
	 * @param entityId 实体 id（只应传本机玩家）
	 * @param bodyYaw  这一 tick 锁定的身体朝向（度）
	 * @param viewYaw  这一 tick 的视角 yaw（度）
	 * @param snowboard 是不是单板（换板时状态作废；两块板共用这一套）
	 * @return 头模型相对身体朝向的 yaw（度；非有限值原样返回，调用方自己跳过）
	 */
	public static float tick(int entityId, float bodyYaw, float viewYaw, boolean snowboard) {
		float offset = viewYaw - bodyYaw;
		if (!Float.isFinite(offset)) {
			return offset;   // NaN / ∞：别把状态写脏
		}
		// 「目标」：先折到 (−180°, 180°]、再夹 ±120°（|rel| ≥ 120 就停在侧后方）
		float target = SnowboardControl.headModelOffset(offset);
		float viewOffset = Mth.wrapDegrees(offset);

		State state = STATES.get(entityId);
		if (state == null || state.snowboard != snowboard) {
			// 第一次见 / 换板：按当前视角起算，不扭头
			state = new State();
			state.angle = target;
			state.snowboard = snowboard;
			STATES.put(entityId, state);
			return target;
		}

		// 视角本身没被夹（|偏角| ≤ 限位）＝「目标就是视角本身」，这才允许 1:1 直接跟随；
		// 越过限位之后目标被钉在 ±120，翻侧那一下要靠扭头顶替，不能一 tick 横穿 240°。
		//
		// 判据（与 26.2 逐字一致）：<b>视角本身还在限位内</b>（|wrapDegrees(视角偏角)| ≤ 限位，
		// 此时目标就是视角本身）才允许 1:1 直接跟随；越过限位之后目标被钉在 ±120，翻侧那一下
		// 要靠扭头顶替，不能一 tick 横穿 240°。这里的距离仍按折圈短弧量（只用于判「近不近」，
		// 不参与扭头步进）。
		float followDelta = Mth.wrapDegrees(target - state.angle);
		boolean viewInsideLimit = Math.abs(viewOffset) <= SnowboardControl.HEAD_MODEL_LIMIT_DEGREES;
		if (!state.sweeping && viewInsideLimit
				&& Math.abs(followDelta) <= SnowboardControl.HEAD_MODEL_LIMIT_DEGREES) {
			// ——— 普通跟随：1:1 等于旧值（逐字一致，不加任何滞后）———
			state.angle = target;
			return target;
		}

		// ——— 扭头：每 tick 恒定 HEAD_TURN_SWEEP_DEGREES_PER_TICK，朝目标走，残余 1° 内吸附并退出 ———
		// 步长方向用<b>不折圈的原差</b>：两端都在 [−120°, +120°]，原差 ∈ [−240°, +240°]，
		// 走的就是穿过 0°（正前方）的那条 —— +120 → 0 → −120 共 240°、10 tick ≈ 0.5 s，
		// 而不是从后脑那一侧抄过去（脖子从背后绕不过去）。
		state.sweeping = true;
		float delta = target - state.angle;
		if (Math.abs(delta) <= HEAD_TURN_SNAP_DEGREES) {
			state.angle = target;
			state.sweeping = false;
			return target;
		}
		state.angle += Mth.clamp(delta, -HEAD_TURN_SWEEP_DEGREES_PER_TICK, HEAD_TURN_SWEEP_DEGREES_PER_TICK);
		if (Math.abs(target - state.angle) <= HEAD_TURN_SNAP_DEGREES) {
			// 到了：直接写目标（本来就在 ±120 内，不用再折圈），下一 tick 起就是普通 1:1
			state.angle = target;
			state.sweeping = false;
			return target;
		}
		return state.angle;
	}

	/** 忘掉一个实体（脱板 / 不滑行）：下次穿板按当时的视角重新起算。 */
	public static void forget(int entityId) {
		STATES.remove(entityId);
	}

	/** 整表清空（换世界 / 换维度 / 重连）：旧 id 的状态再也没有意义。 */
	public static void forgetAll() {
		STATES.clear();
	}
}
