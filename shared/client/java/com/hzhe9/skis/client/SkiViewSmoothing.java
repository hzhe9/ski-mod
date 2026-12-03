package com.hzhe9.skis.client;

import com.hzhe9.skis.AlpineSkiControl;
import com.hzhe9.skis.SkisMod;
import com.hzhe9.skis.SnowboardControl;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

/**
 * <b>视角的每帧记账 + 帧间插值（两块板同一套）</b>：<b>第三人称不限位、第一人称夹 ±120°</b>。
 *
 * <p><b>两种视角姿态、两套口径</b>（用户 2026-11-19：「第三人称的视角是自由的，但是第一人称的视角应该跟头部
 * 模型一样，只能左右 90 度，单板和双板都是如此」）：第三人称（含正面第三人称）鼠标能转满一圈、背后也能看 ——
 * 这里<b>不夹</b>，只每帧折回整圈；<b>第一人称</b>把「视角相对锁定身体朝向的偏角」夹到
 * ±{@link SnowboardControl#HEAD_MODEL_LIMIT_DEGREES} —— <b>第一人称视角与头模型同一个 120° 限位，值只此一处</b>
 * （两块板共用 {@code SnowboardControl} 那个常量，本类<b>不新开第二个 90</b>）。判据是每帧现问的
 * {@code Minecraft#options.getCameraType().isFirstPerson()}（{@link #frame} 在相机读 yaw 之前跑，每个 frame 都要判）；
 * 夹的就是下面那个 {@code headOffset}，夹完由现有的
 * {@code correction = wrapDegrees(bodyRender + headOffset − player.getYRot()) → turnView(...)} 把视角拉回限位内
 * —— <b>不另写一套写 yaw 的路径</b>。越肩视角不受影响（那条分支本来就不写视角，见下）。
 *
 * <p>头模型仍是一个<b>独立的</b> ±120° 夹：{@code client/SkisClient} 每 tick 用「当前视 yaw − 身体朝向」现算、
 * 先 {@code Mth.wrapDegrees} 折叠、再夹 ±{@code HEAD_MODEL_LIMIT_DEGREES}（见 {@code SnowboardControl#headModelOffset}，
 * 两块板共用同一套）。第三人称下视角自由、头模型照样夹；第一人称下两者是同一个上限（同一份常量）。
 * 上一版把这里的 {@code headOffset}（当时是<b>不折叠</b>的连续累加量）直接夹了写进 {@code yHeadRot}，
 * 转几圈后累加量到 495 / 585…，夹出来恒为上限、自己又回不到真实夹角 —— 头模型就被<b>永久冻在背后</b>。
 * 无状态的现算是那条回归的修法；这里的 {@code headOffset} 现在<b>只服务于视角本身</b>。
 *
 * <p><b>状态只有一个</b>：{@code headOffset}（视角相对身体朝向的偏角，度）。两个入口改的都是<b>同一个标量</b>，
 * 所以结构上不可能互相拉回：
 * <ul>
 *   <li>{@code mixin/client/SkiHeadLimitMixin}（{@code Entity#turn} 的 HEAD / TAIL —— 鼠标每帧的入口）：
 *       把这一帧真正转过的角度记进 {@code headOffset}（不夹，只折回整圈）；</li>
 *   <li>{@link #frame}（{@code Camera#alignWithEntity} 的 HEAD，每帧一次）：先把「身体这一帧转了多少」从
 *       {@code headOffset} 里扣掉，再用 {@code 插值后的身体朝向 + headOffset} 作目标写一次 yaw ——
 *       <b>整个模组唯一一处按帧写视角</b>。<b>扣的只是「按 W 让身体追视角」那一份</b>：A / D 转出来的
 *       转角由 {@link #noteBodyInputTurn} 单独记账，那一份<b>视角跟着转同样多</b>（{@link #followFraction}），
 *       所以双板按 A / D 时模型与视角同速同向转（用户 2026-11-24 的要求），鼠标给的那点相对偏角原样保留。</li>
 * </ul>
 *
 * <p><b>A / D 与「W 追视角」为什么区别对待</b>：A / D 是玩家主动命令转身，视角跟着转才像「人转了」；
 * 按 W 时是身体去凑视角，视角若也跟着转，两者会互相追着跑（越转越快），所以那一份仍然只留在世界坐标里。
 *
 * <p><b>每帧都折回 (−180°, 180°]</b>：视角不限位之后 {@code headOffset} 是「转几圈就是几百度」的累加量；
 * 折掉整圈对写入的 yaw 完全等价（差值本身就是被 wrap 过的），但状态不会漂到几百度。
 *
 * <p><b>为什么必须每帧做</b>：原版 {@code Entity#getViewYRot(float)} 本来是插值的
 * （{@code Mth.rotLerp(partial, yRotO, yRot)}），<b>但 {@code LocalPlayer#getViewYRot(float)} 把它覆盖掉了：
 * 不是乘客时直接 {@code return getYRot();} —— 完全丢掉 partialTick</b>。相机 {@code Camera#alignWithEntity}
 * 用的就是这个 {@code getViewYRot(partial)}，所以<b>本地玩家的镜头朝向是「每 tick 的原始 yRot」，没有帧间插值</b>。
 * 原版鼠标之所以顺，是因为 {@code MouseHandler.handleAccumulatedMovement()}（每帧，在
 * {@code Minecraft#runTick} 里）→ {@code turnPlayer} → {@code LocalPlayer#turn} 每帧都在改 yRot。
 * 身体朝向却是按 tick 转的（单板 carve 满速 12°/tick、双板 A/D 4°/tick），若只在 tick 上夹一次，镜头就只能
 * 20 Hz 一档一档地跳，所以这里把身体转动按 {@code partialTick} 插值到每一帧。
 *
 * <p>写入时 {@code yRot / yRotO / yHeadRot / yHeadRotO} 同量偏移（{@link #turnView}），插值不会下沉、
 * 也不会被二次插值拖慢；第三人称里身体的转动仍归原版 {@code yBodyRotO → yBodyRot}（双板那边
 * {@code SkisClient} 故意把 {@code yBodyRotO} 直接对齐，视角侧不碰它）。
 *
 * <p>调用点：{@code mixin/client/CameraViewSmoothingMixin} 在 {@code Camera#alignWithEntity} 的 HEAD
 * （每帧一次、恰在相机读 {@code getViewYRot} 之前，用的是同一个 partialTick）。
 * 注：Fabric API 0.161.0+26.2 里已没有 {@code WorldRenderEvents}（改成 {@code LevelRenderEvents}，
 * 而且在 {@code Camera#update} 之后才发），所以直接挂相机前一步更准（零延迟）。
 */
public final class SkiViewSmoothing {
	/** 写视角的容差（度）：残差比它还小就不动 yaw —— 别为 1e-4 的浮点误差每帧都写一次。 */
	private static final float VIEW_EPSILON = 0.01F;

	/** 「这一段身体没转」的死区（度）：本段转角小于它就认为与 A / D 无关，{@link #followFraction} 直接 0。 */
	private static final float BODY_STEP_EPSILON = 1.0E-4F;

	/**
	 * <b>视角跟转角速度的加速度上限</b>（度 / 秒²，<b>1200</b>）：视角不是一按键就满速、一松手就急停，
	 * 而是用 <b>100°/s ÷ 1200°/s² ≈ 0.083 s</b> 加到当前转速（A / D 的单键转速是 5°/tick ＝ 100°/s），
	 * 松手时同样在 0.083 s 内减到 0 —— 起停都有个很短的"加速 / 收尾"过程（用户 2026-11-24 的要求：
	 * 「视角会突然转动、没有逐渐加速的过程，哪怕这个过程很短也可以」）。
	 *
	 * <p>这条只限<b>视角</b>，身体仍然每 tick 走满 {@code TURN_RATE_DEGREES}：所以转弯期间视角会比身体<b>落后</b>
	 * 大约 {@code 100² / (2 × 1200) ≈ 4°}，松手后再走完这 4° 收尾 —— 稳态转速仍与身体相同，收尾后回到同一基准。
	 */
	private static final float VIEW_FOLLOW_ACCEL_DEG_PER_SEC2 = 1200.0F;

	/** 单帧 dt 上限（tick）：掉帧时别让一帧里"补"出一大坨转角（1 tick ＝ 50 ms）。 */
	private static final float MAX_FRAME_DT_TICKS = 1.0F;

	/** 上一 tick 的身体朝向（本段插值的起点）。 */
	private static float bodyPrev;
	/** 上一帧看到的身体朝向（用来判断 tick 有没有翻页）。 */
	private static float bodyLast;
	/** 本帧插值出来的身体朝向（相机基准）。 */
	private static float bodyRender = Float.NaN;
	/** 上一帧用的基准（算「身体这一帧转了多少」）。 */
	private static float renderLast = Float.NaN;
	/**
	 * <b>唯一的偏角状态</b>：视角相对身体朝向的角度（度；每帧折回 (−180°, 180°]）。
	 * 第三人称<b>不夹</b>、第一人称按 {@link SnowboardControl#HEAD_MODEL_LIMIT_DEGREES} 夹 ±120° —— 见 {@link #limitView}。
	 */
	private static float headOffset = Float.NaN;
	/**
	 * <b>本 tick A / D 让身体转了多少度</b>（{@link AlpineSkiControl#turnBody} 的写入量，客户端单份）。
	 *
	 * <p>只由 {@code client/SkisClient} 每 tick 调 {@link #noteBodyInputTurn} 累加，{@link #frame}
	 * 在「tick 翻页」那一刻消费一次（折成 {@link #followFraction}）。按 A / D 是玩家<b>主动命令转身</b>，
	 * 这一份转角<b>视角要跟着转同样多</b>（用户 2026-11-24 的要求：转向时视角也会转、与身体同速；
	 * 不要求视角与速度方向一致、也不要求视角朝着模型正前方 —— 所以跟着转的是「增量」，鼠标那点相对偏角原样保留）。
	 *
	 * <p><b>按 W 让身体追视角的那一份（{@link AlpineSkiControl#turnTowardView}）故意不记在这里</b>：
	 * 那是身体去凑视角，视角若也跟着转，两者会互相追着跑、越转越快。它照旧只留在世界坐标里不动。
	 */
	private static float bodyInputStep;
	/**
	 * 本段（{@code bodyPrev → bodyNow}）里由 <b>A / D</b> 贡献的转角比例（0…1）—— 视角按这个比例跟着身体转。
	 *
	 * <p>{@code 0} ＝ 这一段的转角全部来自「身体追视角」，视角在世界坐标里不动（未按 A / D 时的行为）；
	 * {@code 1} ＝ 全是 A / D 转出来的，视角与身体同速同向（双板正常转圈的情形）。
	 * 同一 tick 里两种都发生时按比例分（两条路互斥，只是留个能对上的口径）。
	 */
	private static float followFraction;
	/**
	 * <b>视角当前的跟转角速度</b>（度 / 秒）：不是直接取身体的，而是按
	 * {@link #VIEW_FOLLOW_ACCEL_DEG_PER_SEC2} 加速 / 减速逼近 → 起停都有很短的一段"逐渐"过程。
	 * 静止时恒 {@code 0}。
	 */
	private static float followRate;
	/** 上一帧的 {@code partialTick}（用来现算帧间隔 dt，不依赖各版本不同的 delta tracker API）。 */
	private static float lastPartialTick = Float.NaN;

	/** 插值状态是否有效（脱板、骑乘、换板、换世界都要重新起算）。 */
	private static boolean tracked;
	/** 正在跟踪哪个玩家。 */
	private static int trackedId = Integer.MIN_VALUE;
	/** 跟踪的是不是单板（决定读哪张身体朝向表 —— 两块板的视角都不限位）。 */
	private static boolean trackedSnowboard;
	/** {@code Entity#turn} 的 HEAD 记下的、转之前的 yaw（TAIL 用它算这一帧真正转了多少）。 */
	private static float turnStart = Float.NaN;

	private SkiViewSmoothing() {
	}

	/**
	 * 每帧调用一次，必须在相机读 {@code getViewYRot} 之前。
	 *
	 * @param player      相机跟的那个实体（本地玩家）
	 * @param partialTick 本帧的 tick 内插值 0..1（{@code Camera} 用的就是这个值）
	 */
	public static void frame(LocalPlayer player, float partialTick) {
		if (player == null || player.isPassenger()
				|| !SkisMod.isSkiMotionActive(player)) {
			// 没穿板 / 骑乘 / 创造飞行：不插值、不限位、也不写视角 —— 飞行时视角完全归原版
			reset();
			return;
		}
		if (ShoulderSurfingCompat.isActive()) {
			// ——— 越肩视角：相机完全自由 ———
			// 插值、每帧写视角全部停手（也不改 yRot / yHeadRot），否则会和对面模组的相机打架。
			// reset() 顺手清状态：退出越肩后下一次 frame 走「初次接手」分支，按当时的视角重新起算 headOffset。
			reset();
			return;
		}
		boolean snowboard = SnowboardControl.isSnowboard(player);
		float bodyNow = snowboard
				? SnowboardControl.bodyYaw(player.getId(), player.getYRot(), true)
				: AlpineSkiControl.bodyYaw(player.getId(), player.getYRot(), true);

		// ——— 是不是「新的一 tick」 ———
		// 插值段的起点必须按 <b>tick</b> 推进，不能按「身体值变没变」推进：
		// 松手后身体不再变，旧写法（只在 bodyNow != bodyLast 时更新 bodyPrev）会把起点永远停在最后一次
		// 变化前的旧值，于是 bodyRender 每个 tick 都从旧值往新值插一遍 —— 镜头每 tick 来回抖（实测的「松手就卡顿」）。
		// 判据用 partialTick 翻页（每帧本来就拿到它）：翻页即新 tick；bodyNow 变了也当作翻页（兜底漏判）。
		boolean newTick = Float.isNaN(lastPartialTick)
				|| partialTick < lastPartialTick
				|| bodyNow != bodyLast;
		if (!tracked || trackedId != player.getId() || trackedSnowboard != snowboard) {
			// 刚穿板 / 换了另一块板 / 换了玩家：从当前视角接手，避免视角跳变
			bodyPrev = bodyNow;
			bodyLast = bodyNow;
			bodyRender = bodyNow;
			renderLast = bodyNow;
			// 接手时走同一份限位逻辑：第一人称首帧就直接落在 ±120° 内，不会先超出去一帧再被拉回（切视角不抖）
			headOffset = limitView(Mth.wrapDegrees(player.getYRot() - bodyNow));
			// 新的一段：上一段留下的「A / D 转角」不能带进视角比例里（否则接手那一帧视角会凭空扭一下）
			bodyInputStep = 0.0F;
			followFraction = 0.0F;
			followRate = 0.0F;
			tracked = true;
			trackedId = player.getId();
			trackedSnowboard = snowboard;
		} else if (newTick) {
			bodyPrev = bodyLast;   // 上一 tick 结束时身体停在哪 = 本段插值的起点（身体没动时两者相等，不抖）
			bodyLast = bodyNow;
			// ——— 这一段里有多少是 A / D 转出来的 ———
			// bodyInputStep 是本段内各 tick 由 turnBody 累加的写入量，tickStep 是这一段身体总共转了多少；
			// 比值就是「视角要跟着转的份额」。身体没动（tickStep≈0）/ 没按 A / D（bodyInputStep＝0）⇒ 0。
			float tickStep = Mth.wrapDegrees(bodyNow - bodyPrev);
			float inputStep = Mth.wrapDegrees(bodyInputStep);
			bodyInputStep = 0.0F;
			followFraction = Math.abs(tickStep) < BODY_STEP_EPSILON
					? 0.0F
					: Mth.clamp(inputStep / tickStep, 0.0F, 1.0F);
		}
		bodyRender = bodyPrev + Mth.wrapDegrees(bodyNow - bodyPrev) * partialTick;

		// 身体这一帧转了多少：由 A / D 转出来的那一份（followFraction）视角跟着一起转，
		// 剩下的（身体追视角）才从 offset 里扣掉 —— 视角因此留在世界坐标里不动（只听鼠标）。
		float bodyStep = Mth.wrapDegrees(bodyRender - renderLast);
		renderLast = bodyRender;
		// ——— 视线跟转的「加速 / 收尾」 ———
		// 想要的一帧转角是 bodyStep × followFraction；但视角不是硬套这个量，而是把它换算成角速度，
		// 让自己的角速度按 VIEW_FOLLOW_ACCEL_DEG_PER_SEC2 逼近它：
		//   按下 → 转速从 0 线性加到 100°/s（≈0.083 s），松手 → 同样线性减到 0；
		//   稳态时两者转速相同（视角只是比身体落后约 4°，松手后收尾对齐）。
		float dt = frameDeltaSeconds(partialTick);
		float desired = bodyStep * followFraction;
		float followStep;
		if (dt <= 0.0F) {
			// 同一毫秒内的重复帧 / 拿不到 dt：不做加减速，本帧按身体给的量原样跟（不丢转角）
			followStep = desired;
		} else {
			float desiredRate = desired / dt;
			followRate += Mth.clamp(desiredRate - followRate,
					-VIEW_FOLLOW_ACCEL_DEG_PER_SEC2 * dt, VIEW_FOLLOW_ACCEL_DEG_PER_SEC2 * dt);
			followStep = followRate * dt;
		}
		headOffset = limitView(Mth.wrapDegrees(headOffset - (bodyStep - followStep)));

		// ——— 整个模组里唯一一处「按帧写视角」 ———
		float correction = Mth.wrapDegrees(bodyRender + headOffset - player.getYRot());
		if (Math.abs(correction) > VIEW_EPSILON) {
			turnView(player, correction);
		}
	}

	/**
	 * <b>把「视角相对身体朝向的偏角」按当前视角姿态限位</b>：<b>第一人称视角与头模型同一个 120° 限位，值只此一处</b>
	 * —— 直接引用 {@link SnowboardControl#HEAD_MODEL_LIMIT_DEGREES}（两块板共用的那个 120°），本类<b>不新开</b>第二个 120。
	 *
	 * <p>只夹<b>第一人称</b>（{@code Minecraft#options.getCameraType().isFirstPerson()}，每帧现问 —— 玩家随时按 F5
	 * 切视角，{@link #frame} 在相机读 yaw 之前跑、每个 frame 都要判一次）。<b>第三人称（含正面第三人称）原样返回</b>：
	 * 转满一圈、背后也能看，与上一版完全一致。越肩视角根本走不到这里（{@link #frame} 在那之前就 {@code reset()}
	 * 返回了）。
	 *
	 * <p>夹的是唯一的偏角状态 {@link #headOffset}：夹完由 {@link #frame} 里现有的
	 * {@code correction = wrapDegrees(bodyRender + headOffset − player.getYRot()) → turnView(...)} 把视角拉回限位内 ——
	 * <b>不另写一条写 yaw 的路径</b>，所以「按帧写视角」仍然只有一处。接手（刚穿板 / 换板 / 退出越肩）那一帧
	 * 也过这个夹，因此切进第一人称时<b>首帧直接落在限位内</b>，不会先超出去一帧再被拉回。
	 *
	 * @param offset 视角相对身体朝向的偏角（度，调用方已经 {@code Mth.wrapDegrees} 折回过）
	 * @return 第一人称夹过 ±120° 的偏角；第三人称原样返回
	 */
	private static float limitView(float offset) {
		if (!Minecraft.getInstance().options.getCameraType().isFirstPerson()) {
			return offset;
		}
		return Mth.clamp(offset, -SnowboardControl.HEAD_MODEL_LIMIT_DEGREES,
				SnowboardControl.HEAD_MODEL_LIMIT_DEGREES);
	}

	/**
	 * <b>记下这一 tick A / D 让身体转了多少度</b>（{@code SkisClient} 在 {@code AlpineSkiControl#turnBody}
	 * 之后每 tick 对<b>本机</b>调一次）：{@link #frame} 按这个量让<b>视角跟着身体转同样多</b>。
	 *
	 * <p><b>只收 A / D 那一份</b>（{@code turnBody} 的写入量），不收「按 W 让身体追视角」
	 * （{@code AlpineSkiControl#turnTowardView}）—— 那是身体去凑视角，视角再跟着转就会互相追着跑。
	 * 传 0 表示这一 tick 没按 A / D（视角不动）。
	 *
	 * <p>累加而不是覆盖：一帧之内可能跑过多个 tick（掉帧 / 帧率低于 20），累加后 {@link #frame} 用
	 * 「本段身体总转角」作分母折成比例，多 tick 的那一段也不会只按最后一个 tick 算。
	 */
	public static void noteBodyInputTurn(float degrees) {
		if (degrees == 0.0F || !Float.isFinite(degrees)) {
			return;
		}
		bodyInputStep += degrees;
	}

	/** {@code Entity#turn} 的 HEAD：记下转之前的 yaw（TAIL 用它算这一帧真正转了多少）。 */
	public static void turnStart(LocalPlayer player) {
		turnStart = player.getYRot();
	}

	/**
	 * {@code Entity#turn} 的 TAIL：这一帧鼠标真正转过的角度记进 {@link #headOffset}。
	 *
	 * <p><b>这里不夹、也不撤任何角度</b>：只把累加量折回 (−180°, 180°]，鼠标转多少视角就转多少（两块板同一套）。
	 * 第一人称那个 ±120° 的夹在 {@link #frame}（{@link #limitView}）里做 —— 同一次 frame 内先记账、再夹、再写 yaw，
	 * 所以镜头永远不会先越过 120° 再被拉回。视角是否还搭在身体朝向的基准上由 {@link #frame} 每帧对齐 —— 这里不动 yRot。
	 */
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

	/**
	 * 本帧的帧间隔（秒），由 {@code partialTick} 的增量现算。
	 *
	 * <p><b>为什么不读 delta tracker</b>：两个分支（1.20.1 / 26.2）的帧时间 API 名字不一样
	 * （{@code getFrameTime()} vs {@code getDeltaTracker()}），而 {@link #frame} 本来就拿到了相机用的那个
	 * {@code partialTick}（tick 内插值 0…1）—— 两帧之差 × 1/20 秒就是帧间隔，跨 tick 翻页时补 1。
	 * 掉帧 / 卡顿时单帧最多按 {@link #MAX_FRAME_DT_TICKS} 算，免得一帧里"补"出一大坨转角。
	 */
	private static float frameDeltaSeconds(float partialTick) {
		float last = lastPartialTick;
		lastPartialTick = partialTick;
		if (!Float.isFinite(partialTick) || !Float.isFinite(last)) {
			return 0.0F;
		}
		float dtTicks = partialTick - last;
		if (dtTicks < 0.0F) {
			dtTicks += 1.0F;   // 这一帧跨过了一次 tick 翻页
		}
		return Mth.clamp(dtTicks, 0.0F, MAX_FRAME_DT_TICKS) / 20.0F;
	}

	/** 脱板 / 骑乘 / 换世界 / 换板时清状态：下一次 {@link #frame} 会按当时的视角重新起算。 */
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

	/**
	 * 转视角一个「增量」，<b>四个朝向字段一起挪同样的量</b>：
	 * {@code yRot}（朝向本体）+ {@code yRotO}（上一 tick 的朝向＝帧间插值起点）+
	 * {@code yHeadRot} / {@code yHeadRotO}（头）。
	 *
	 * <p>只动 {@code yRot} 的话 {@code yRotO} 会拖在后面（原版 {@code Entity#turn} 是两者同加），
	 * 任何走 {@code getYRot(partial)} / {@code Mth.rotLerp} 的地方（乘客分支、第三人称模型）都会被拖慢。
	 *
	 * <p>调用点只有 {@link #frame} 的每帧目标补正（第一人称的 ±120° 也走这一条：夹在 {@link #headOffset} 上，
	 * 由同一个 {@code correction} 补正，没有第二条写 yaw 的路径）。
	 */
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
