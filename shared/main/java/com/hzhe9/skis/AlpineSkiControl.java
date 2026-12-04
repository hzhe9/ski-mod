package com.hzhe9.skis;

import com.hzhe9.skis.util.IdMap;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import com.hzhe9.skis.util.SkiKeys;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * <b>双板（skis）专属</b>的滑行数值与身体朝向。
 *
 * <p>这个类和单板的 {@link SnowboardControl} <b>完全独立</b>：只有双板自己的参数、自己的方法。
 * 允许共用的只有“平台级”的东西（{@link SkisMod} 的物品判定、{@link SkiGlide} 的 tick 循环骨架）。
 * 以后调双板的手感只改这里，不会碰到单板。
 *
 * <p><b>朝向</b>：A / D 转<b>身体朝向</b>
 * （{@code BODY_YAW} 锁表，每 tick {@link #TURN_RATE_DEGREES} 度），滑行方向跟身体走。
 * <b>视角跟着一起转、同速同向</b>（用户 2026-11-24 的要求）：客户端每 tick 把 A / D 实际写入量交给
 * {@code client/SkiViewSmoothing}，由它按帧把 {@code yRot} 一起转 —— 鼠标那点「视角相对身体」的偏角原样保留，
 * 不强制视角朝模型正前方，也不要求视角与速度方向一致。服务端只写自己的 {@code BODY_YAW}，不碰视角。
 * 和单板一样是「锁住 + 按键转」，区别是双板的 W / S 仍然沿身体前后滑（单板的 W / S 只改姿态）。
 *
 * <p><b>按 W 时身体朝视角转</b>：{@link #turnTowardView} 每 tick 把身体朝视角方向拨
 * {@link #VIEW_TURN_RATE_DEGREES} 度（限幅、不越过目标）——<b>转的是身体，视角在世界坐标里仍然不动</b>，
 * 与 A / D 转身体是同一种事，位移只跟身体前方走。
 * <b>A / D 有输入的那一 tick 不追视角</b>（口径见 {@link #turnTowardView} 的 javadoc）：W 与 A / D 同时按
 * 两个都要生效 —— W 照旧前进，转向交给 A / D；追视角 4.8°/tick 比 A / D 的 4.0°/tick 大，一起写会互相抵消。
 *
 * <p><b>落地 / 转向 / 撞墙全走同一套回正</b>：贴地且没按反向键（正向按 S、反脚按 W 都是刹车，见
 * {@link #canAlignOnGround} 第 3 条）时，把<b>速度方向</b>朝<b>身体轴线</b>
 * （前 / 后两侧里离当前速度更近的那一例）每 tick 限幅转一步（{@link #shouldAlignOnGround} /
 * {@link #alignVelocity}，由 {@link SkiGlide} 的双板分支在整 tick <b>最后一个</b>写速度的位置调用）——
 * 转完身落地，方向立刻跟上，不靠 {@code GlideSteering.steer} 慢慢摆。
 * 步长 ＝ {@code min(ALIGN_MAX_STEP_DEGREES 45°, max(ALIGN_DEGREES_PER_TICK 5.0°, |本 tick 身体转角|))}，
 * 与单板同一构造：速度每 tick <b>至少</b>追上身体转过的量，所以<b>永不落后于身体</b>；身体没转的 tick 退回
 * 5.0°/tick（90°/s，180° 需 36 tick ＝ 1.8 s）。双向对齐是<b>为了倒滑</b>：双板能滑得与身体反着来（倒滑），
 * 只认「身体前方」会在松手那一刻把倒滑拽正；换侧要当前侧残差超过 {@link #ALIGN_SIDE_SWITCH_DEGREES} 120°
 * 才翻，侧滑（残差 ≈ 90°）时不会两侧来回翻，见该常量的 javadoc。
 *
 * <p><b>为什么只有这一套（「转向期间由身体朝向推导」那套已删除）</b>：旧版另有一道只在整 tick 末尾跑的写入
 * （两张跨 tick 的「入弯方向角 / 入弯朝向」表）—— 只要这一 tick 身体真的被 {@link #turnBody} /
 * {@link #turnTowardView} 转过，就把水平速度方向<b>直接写成</b>「入弯方向角 + 身体累计转角」，比 5.0°/tick
 * 的限幅式快。于是同一段弯里同时存在两种速率：身体还在追视角时它把方向瞬间钉平，身体一停下来就掉回限幅式 ——
 * 两套之间的<b>接缝就是落地手感的差</b>（坡上落地那一瞬方向跟得死，平地上要滑一段才跟）。现在只剩限幅式一种：
 * 「速度不落后于身体」由 max 步长（步长至少等于本 tick 身体转角）保证，不需要「入弯方向角 / 入弯朝向」这类
 * 跨 tick 基准，撞墙、蹭墙、从任意角度起弯也都不用特殊处理。<b>与单板的
 * {@code SnowboardControl#alignCarveHeading} 完全独立</b>（各一套表、各一个方法，互相不借用）。
 *
 * <p><b>视角</b>：<b>不限位</b>（与单板同一套，见 {@code client/SkiViewSmoothing}）—— 鼠标能转满一圈、背后也能看。
 * <b>按 A / D 转身时视角跟着转同样多</b>（同速同向，见上），其它时候视角在世界坐标里不动、身体在下面转。
 * 限的只是<b>头模型</b>：渲染出来的那颗头相对身体朝向硬夹在
 * ±{@code HEAD_MODEL_LIMIT_DEGREES} 120°（{@link SnowboardControl#headModelOffset}，两块板共用同一套无状态现算）。
 * 曾经有一条 {@code VIEW_LIMIT_DEGREES} 把<b>视角</b>夹在身体左右各 90°，用户 2026-11-18 要求改成单板那套之后已删除。
 */
public final class AlpineSkiControl {
	/** <b>客户端</b>那张表：实体 id → 双板的身体朝向（度）。A/D 只改它，<b>不碰视角</b>。 */
	private static final IdMap<Float> BODY_YAW_CLIENT = new IdMap<>();
	/** <b>服务端</b>那张表：同一份语义（为什么分两份见 {@link #table}）。 */
	private static final IdMap<Float> BODY_YAW_SERVER = new IdMap<>();
	/**
	 * 双板：按住 A / D 时每 tick 转身体多少度（<b>4.0</b>°/tick ＝ 80°/s，转满 180° 需 45 tick ＝ 2.25 s）。
	 * 8.0 → 4.5 → 3.5 → 2.0（用户 2026-10-31 要「再慢一档」）→ <b>4.0</b>。
	 * 速度方向由 {@link #alignVelocity} 以限幅式追（步长 max(5.0°, |本 tick 转角|)），所以模型每 tick
	 * 转多少，速度方向至少追上多少。
	 *
	 * <p><b>2.0 → 4.0 是按「每端各跑一次」重新标定</b>（见 {@link #table}）：这个常量是<b>累加型</b>
	 * 的每 tick 固定步长，拆表前单机里客户端与服务端各减一次 2.0（同一张 {@code BODY_YAW} 每 tick 走 4.0），
	 * 拆表后每端只写自己那张表，取 4.0 才能让单机每 tick 的转角不变；专用服务器也随之从 2.0 提到 4.0
	 * （＝终于和单机一致）。饱和步长型的 {@link #VIEW_TURN_RATE_DEGREES} 同理。
	 */
	private static final float TURN_RATE_DEGREES = 5.0F;
	// 视角限位（VIEW_LIMIT_DEGREES 90°）已按用户 2026-11-18 的要求删除：双板视角与单板一样不限位，
	// ±120° 只剩「头模型」的夹（SnowboardControl.HEAD_MODEL_LIMIT_DEGREES / headModelOffset），见类注释。

	/**
	 * W 时身体每 tick 朝视角方向转多少度（<b>4.8</b>°/tick ＝ 96°/s；90° 残余约 19 tick ≈ 0.9 s 对齐，
	 * 转满 180° 需 37.5 tick ≈ 1.9 s）。4.0 → 2.4 → <b>4.8</b>：与 A / D 同步。
	 *
	 * <p>2.4 → 4.8 同 {@link #TURN_RATE_DEGREES} 的理由（每端各跑一次）。这一项是<b>饱和步长</b>
	 * （{@code clamp(delta, ±rate)}）：两次复合正好等于一次 2×rate，所以 ×2 是<b>逐 tick 精确等价</b>的
	 * （残余 ≤ rate 时两端各走一步就到目标，一次 2×rate 也一样到目标）。
	 */
	private static final float VIEW_TURN_RATE_DEGREES = 4.8F;

	/** 残余偏角小于它就当成对齐（防抖，不要每 tick 无限逼近）。 */
	private static final float VIEW_TURN_MIN_DEGREES = 0.5F;

	// ---------------------------------------------------------------- 转向侧倾（纯观感，只动上半身）

	/**
	 * <b>双板转向时上身侧倾的角度</b>（度）：这一 tick 身体<b>向右转</b>就向右倾、<b>向左转</b>就向左倾，
	 * 取这个幅度。<b>6.0</b>（用户 2026-11-18：「上半身侧倾幅度减半」，12.0 → 6.0）—— 看得出在压刃、
	 * 又不会觉得人快倒了。想更夸张改 9、想只微微一动改 4。
	 *
	 * <p><b>只倾上半身</b>（躯干 {@code body} / 头 {@code head} / 两支手臂绕<b>腰</b>刚性侧倾，一个
	 * {@code poseStack} 都不碰）。<b>下半身另有一条</b>：转向时<b>外侧腿</b>整条（大腿 → 雪鞋 → 板）
	 * 绕<b>髋</b>刚性侧倒 {@link #TURN_LEG_TILT_DEGREES}，与这里的上身侧倾是两件事、两个常量 ——
	 * 内侧腿仍保持屈膝站姿，见 {@code HumanoidModelMixin#placeLeg} / {@code AlpineSkiModel#setLegTilt}。
	 *
	 * <p>渲染侧的符号推导见 {@code HumanoidModelMixin#skis$applyUpperBodyRoll}。
	 */
	public static final float TURN_ROLL_DEGREES = 6.0F;

	/**
	 * <b>双板转向时外侧腿整条绕髋侧倒的角度</b>（度，<b>15.0</b>）。
	 *
	 * <p><b>哪条腿是外侧腿</b>由 {@link #turnLean(int)} 的符号定（{@code +1} ＝ 向左转 ⇒ 右腿是外侧腿）：
	 * 向左转时<b>整条右腿（含雪鞋与板）向右倒出去</b>，向右转反之。系数已经在
	 * {@link #tickTurnLean} 里按 {@link #TURN_LEAN_LERP} 平滑过，这里只乘幅度、<b>不再新开一张表</b>。
	 *
	 * <p><b>枢轴在髋（模型 y=12），髋一点不动</b>：腿的 {@code zRot} 天然绕髋转；
	 * {@code AlpineSkiModel} 的 {@code ski_<side>} 组枢轴也从 y=0 搬到 y=12（cube 的 y 统一减 12，
	 * 静止时世界位置逐字不变），于是大腿 / 小腿（雪鞋）/ 板绕同一个点、同一个角转，三截保持共线。
	 * 该腿的大腿前屈角按「1 − 侧倒系数」缩到 0（否则膝口有拐点）。
	 *
	 * <p>内侧腿<b>一点不动</b>（照旧屈膝站姿）；系数为 0 时两条腿的外观与原先逐字一致。
	 * 渲染侧一律经 {@link #legTiltRadians} 读（避开跨源集常量折叠，见 {@link #turnRollRadians()}）。
	 */
	public static final float TURN_LEG_TILT_DEGREES = 15.0F;


	/**
	 * <b>「这一 tick 身体真的转了」的死区</b>（度 / tick，<b>0.25</b>）：本 tick 的 {@code bodyYaw} 与上一 tick
	 * 那个值的差、经 {@link Mth#wrapDegrees} 折回后取绝对值，超过它才给侧倾目标，否则目标 0（回站姿）。
	 *
	 * <p><b>为什么是 0.25</b>：远低于本类最小的转向速率 —— A / D 是 {@link #TURN_RATE_DEGREES} 5.0°/tick、
	 * 按 W 追视角是 {@link #VIEW_TURN_RATE_DEGREES} 4.8°/tick（两者叠起来 9.8°/tick），真在转的每一 tick 都远超它；
	 * 而浮点末位噪声、{@link #ensureLocked} 的幂等写入都远低于它，不会让躯干抖。
	 */
	private static final float TURN_LEAN_MIN_STEP_DEGREES = 0.25F;

	/**
	 * <b>侧倾系数的「满量程」参考转角</b>（度 / tick，<b>4.0</b>）：本 tick 的转角除以它、
	 * 夹在 {@code [-1, +1]} 就是侧倾目标（带符号的<b>模长系数</b>）—— 转得越多倾得越狠。
	 *
	 * <p><b>为什么是 4.0</b>：A / D 单独按一档正好是 {@link #TURN_RATE_DEGREES} 5.0°/tick ⇒ 系数顶满 ±1
	 * （6° 上身侧倾 / 15° 外侧腿侧倒，与旧「只要有转就顶满」的手感一致）；按 W 追视角 {@link #VIEW_TURN_RATE_DEGREES}
	 * 4.8°/tick 也被夹到 ±1；两键叠加 8.8°/tick 封顶；W 追视角收尾（残余小、步长按剩余角缩）时系数自然渐退。
	 *
	 * <p><b>与 {@link #TURN_RATE_DEGREES} 同值但不合并</b>：一个是身体的<b>转向速率</b>（改它模型转速就变），
	 * 一个是<b>倾角的参考值</b>（改它只改「同样的转速倾多少」，不碰转速）。想更敏感就调小、更迟钝就调大。
	 */
	private static final float TURN_LEAN_RATE_REF_DEGREES = 5.0F;

	/**
	 * 侧倾系数每 tick 向目标靠拢的比例（<b>0.35</b>）：约 6 tick 到 88%、第 7 tick 收尾
	 * （{@link #TURN_LEAN_EPSILON}）。所以身体刚开始转的那一下不会硬抽，转向结束时躯干先回正再停。
	 *
	 * <p>这是<b>比例型</b>、且<b>只在客户端跑</b>（`SkisClient` 每 tick 一次、渲染侧读），单机里也只有一次写入 ——
	 * 所以按「表按端拆分」的口径<b>不翻倍</b>。
	 */
	private static final float TURN_LEAN_LERP = 0.35F;

	/** 系数与目标差小于它就吸附到目标（不然会无限逼近、永远留着 1e-6 的残角）。 */
	private static final float TURN_LEAN_EPSILON = 0.05F;

	/**
	 * 实体 id → 转向侧倾的<b>平滑系数</b>（带符号，{@code +1} ＝ 全量向左倾、{@code -1} ＝ 全量向右倾、
	 * {@code 0} ＝ 没在转向 / 表里没记录；中间值是「转得没那么急」）。
	 *
	 * <p><b>符号口径</b>：MC 的水平朝向是 {@code (-sin yaw, cos yaw)}，<b>yaw 增大 ＝ 向右转</b>。
	 * 所以「上一 tick → 这一 tick 的 yaw 差 &gt; 0」＝ 这一 tick 向右转 ⇒ 系数为<b>负</b>（渲染侧
	 * {@code zRot} 取负 ＝ 向实体右侧倾）；差 &lt; 0 ⇒ <b>正</b>（向左倾）。系数里正号始终是
	 * 「向左倾」，与 {@code HumanoidModelMixin#skis$applyUpperBodyRoll} 的符号约定一致（正角＝向左倾）。
	 * <b>模长</b>按转角线性：{@code clamp(|差| / TURN_LEAN_RATE_REF_DEGREES, 0, 1)} —— 上身侧倾与外侧腿侧倒
	 * 都跟着这个比例走。
	 *
	 * <p><b>为什么这张表（和下面那张 {@link #TURN_LEAN_LAST_YAW}）不按端拆</b>：它们只在客户端写
	 * （{@code SkisClient#tickAlpineLean}）、只在客户端读（渲染侧按 {@code AvatarRenderState.id} 取值），
	 * 服务端从不碰 —— 单机里也就只有一次写入，不存在「同一份增量被加两次」那个坑（见 {@link #table}）。
	 * 远端玩家永远查不到（只 tick 本机），渲染侧读到 0 ＝ 地面站姿。
	 */
	private static final IdMap<Float> TURN_LEAN = new IdMap<>();

	/**
	 * 实体 id → <b>上一 tick 的 body yaw</b>（{@link #BODY_YAW_CLIENT} 的那个值，只在客户端单份）。
	 *
	 * <p>侧倾的触发判据就是它：「本 tick 身体实际转了多少」＝ {@code bodyYaw 现在 − 它}（{@link Mth#wrapDegrees}
	 * 折回）。<b>不看按键、也不看是否贴地</b>（用户 2026-11-18 明确要求）：A / D 转身体、按 W 追视角
	 * （{@link #turnTowardView}）转身体，两条路都只改 {@code BODY_YAW}，所以这里比对<b>实际写入量</b>就够 ——
	 * 视角带动身体转、以及空中照转，都会被这条判据接住。
	 *
	 * <p>与 {@link #TURN_LEAN} 一起在 {@link #clearTurnLean} / {@link #forgetBody} /
	 * {@link #forgetBodyAll} 里清掉：否则脱板再穿板（yaw 可能被重锁成别的值）那一 tick 会算出一个大跳变。
	 */
	private static final IdMap<Float> TURN_LEAN_LAST_YAW = new IdMap<>();

	/**
	 * <b>本 tick 的身体转角</b>（度，带符号）：{@link #turnBody} / {@link #turnTowardView} 每 tick 实际写进
	 * {@code BODY_YAW} 的量，没转写 0（两端各一张，见 {@link #table}）。
	 *
	 * <p><b>只有一个消费方</b>：{@link #alignVelocity} 算回正的步长 —— 步长取
	 * {@code max(ALIGN_DEGREES_PER_TICK 5.0, |这个值|)}，于是「速度永不落后于身体」由构造保证（身体这一 tick
	 * 转了 8°，速度这一 tick 就至少能转 8°）。<b>与单板的 {@code TURN_STEP_*} 各一套、不共用表</b>
	 * （单板那两张在 {@link SnowboardControl} 里，由 {@code applyCarve} 写）。
	 */
	private static final IdMap<Float> TURN_STEP_CLIENT = new IdMap<>();
	/** <b>服务端</b>那张表：同一份语义，见 {@link #table}。 */
	private static final IdMap<Float> TURN_STEP_SERVER = new IdMap<>();

	/**
	 * 下落加速的基数：每下落 1 格加多少。
	 *
	 * <p>0.1 → 0.12 → 0.08 → <b>0.1</b>：取 <b>0.1</b> 是因为它下坡给得出推背感，又不至于一两格就顶到速度上限。
	 * 每格 ≈ 7.2 km/h；每 0.5 格结算一次 ＝ 单次 0.05。
	 * 实际增量 = {@code 基数 × 累计下落格数^指数}（见 {@link SkiGlide} 的 {@code FALL_GAIN_EXPONENT}，
	 * 现在指数是 1.0 ＝ 线性；指数 < 1 时才是「越掉越快不起来」）。
	 */
	private static final double FALL_GAIN_PER_BLOCK = 0.1D;

	/** 单 tick 下落加速上限（防止悬崖一瞬间给爆）。 */
	private static final double FALL_GAIN_PER_TICK_MAX = 0.3D;

	/*
	 * <b>穿双板、<u>贴地</u>时的重力倍数</b>：<b>不再是一个固定常量</b> —— 它随水平速度线性爬升
	 * {@code clamp(1.2 + 0.6 × min(v / 0.85, 1), 1.2, 1.8)}（原版 0.08 格/tick² 是基准，1.0 = 原版）：
	 * 静止 <b>1.2</b>（0.096 格/tick²）、双板满速 0.85 时 <b>1.8</b>（0.144）。滑得越快贴地越沉、慢滑不砸；
	 * <b>只在 {@code onGround()} 时生效</b>（滑行贴地、落地压雪）。腾空时改用 {@link #AIR_GRAVITY_MULTIPLIER}。
	 *
	 * <p>曲线与那三个常量（{@code GROUND_GRAVITY_MIN} / {@code GROUND_GRAVITY_SPEED_GAIN} / {@code GROUND_GRAVITY_MAX}）
	 * 都在共用骨架 {@code SkiGlide#applyGravity} 里，<b>两块板共用这一条基准</b>（满档点就是 {@link #MAX_SPEED} 0.85）——
	 * 双板上限正好是满速，所以它吃满 1.2–1.8。
	 * 跳高主体<b>不吃贴地档</b>（空中按 {@link #AIR_GRAVITY_MULTIPLIER} 0.076 反解，只有起跳首 tick 仍读贴地档
	 * 0.096–0.144，看起跳那一刻的速度 —— 见 {@link #JUMP_MAX_HEIGHT}、{@link #JUMP_POWER_BY_SPEED_LUT}）。
	 */


	/**
	 * <b>穿双板、<u>腾空</u>时的重力倍数</b>（跳跃 / 下落全程，按 {@code onGround()} 二选一，<b>不分上升 / 下落段</b>）：
	 * 0.08 × 0.95 = <b>0.076</b> 格/tick²，比原版轻一点 —— 空中飘一点、滞空更长（空翻能按住的 tick 更多）。
	 * 1.0 = 原版（0.08）。终端速度（{@code 49 × g}）3.92 → <b>3.72</b> 格/tick。
	 * {@link #JUMP_POWER_BY_SPEED_LUT} 就是按这个重力反解的（起跳首 tick 例外，仍是贴地档 0.096–0.144，随起跳速度）。
	 */
	private static final double AIR_GRAVITY_MULTIPLIER = 0.95D;

	/** 双板速度上限（格/tick）：0.85 格/tick ＝ 61.2 格/秒 ≈ 61 km/h（撑杖冲刺的峰值也封顶在这里）。 */
	private static final double MAX_SPEED = 0.85D;

	/**
	 * <b>双板：跳高上限</b>（格）。满速起跳在离散物理（每 tick 先位移、再 {@code vy = (vy − g) × 0.98}）下
	 * 正好落在 <b>1.50</b> 格 —— 下面的 {@link #JUMP_POWER_BY_SPEED_LUT} 就是按它反解出来的。
	 *
	 * <p>这里的 g 分两段：<b>首 tick 用贴地档</b>（{@code 0.08 × 贴地倍数}，随起跳那一刻的水平速度在
	 * <b>0.096–0.144</b> 之间：静止 1.2 → 满速 1.8），<b>第二 tick 起</b>换腾空档 <b>0.076</b>
	 * （0.08 × {@link #AIR_GRAVITY_MULTIPLIER} 0.95）。
	 * <b>只是表的上限依据</b>：代码不拿它反推力度（表才是唯一事实源），改上限要整张表重算。
	 */
	private static final double JUMP_MAX_HEIGHT = 1.5D;
	/**
	 * <b>双板：速度 → 起跳力度</b>（格/tick）的 11 点查找表，下标 = s × 10（s = 0.0 / 0.1 / … / 1.0，
	 * s ＝ 水平速度 / {@link #MAX_SPEED}），两点之间由 {@link SkiAir.Tuning#jumpPower} <b>线性插值</b>。
	 *
	 * <p>表来自<b>对数曲线</b> {@code h(s) = 0.36 + (1.5 − 0.36) × ln(1 + 9s) / ln(10)}（h = 跳高，格）
	 * 在<b>新物理</b>下反解力度（<b>首 tick 贴地档 0.096–0.144（随该点的速度）、第二 tick 起腾空 0.076</b>；
	 * 起跳点略高于单板，所以同一档力度略高）：
	 * <b>前半段涨得快、越往后越平、末段增量趋于 0</b> —— 20% 速度已经拿到 58% 的高度，
	 * 满速恰好卡在 {@link #JUMP_MAX_HEIGHT} 1.50 格。
	 *
	 * <p>对应跳高（格）：0.36 / 0.68 / 0.87 / 1.01 / 1.11 / 1.20 / 1.28 / 1.35 / 1.41 / 1.46 / 1.50。
	 * 与单板各一份：调这里不动单板。表长（{@link AirTuningSpec#JUMP_CURVE_SAMPLES}）、插值口径与摔落结算
	 * 等通用语义见 {@link AirTuningSpec}。
	 */
	private static final double[] JUMP_POWER_BY_SPEED_LUT = {
			0.211D, 0.307D, 0.356D, 0.389D, 0.415D, 0.437D, 0.455D, 0.471D, 0.485D, 0.498D, 0.510D
	};
	/** <b>双板：离地后的逗留窗</b>（土狼时间，tick）：离地后 <b>6 tick</b> 内按空格仍算「刚离地」可起跳（语义见 {@link AirTuningSpec}）。 */
	private static final int COYOTE_TICKS = 6;
	/** <b>双板：输入缓冲</b>（tick）：按下空格后 <b>5 tick</b> 内条件成立就自动发出起跳。 */
	private static final int JUMP_BUFFER_TICKS = 5;
	/** <b>双板：起跳冷却</b>（tick）：起跳后 <b>10 tick</b> 内不再因「按住」重复起跳。 */
	private static final int JUMP_COOLDOWN_TICKS = 10;
	/**
	 * <b>双板</b>：空中<b>每 tick 实时判</b>的水平速度门槛（格/tick）：低于它这一 tick 就不转角（普通小跳）。
	 * <b>0.15 ≈ 双板上限 0.85 的 18%</b>。
	 */
	private static final double FLIP_MIN_SPEED = 0.15D;
	/**
	 * <b>双板</b>：后空翻<b>按住空格</b>时每 tick 转多少度（<b>16.0</b>°/tick ＝ 320°/s，
	 * 一圈 360° 要 <b>22.5 tick</b> ＝ <b>1.125 s</b>）；计数与静止段的完整口径见 {@link AirTuningSpec}。
	 * <b>与单板同值（两板都是 16.0°/tick ＝ 22.5 tick ＝ 1.125 s）</b>，各一个常量、改一块不动另一块。
	 */
	private static final double FLIP_DEGREES_PER_TICK = 16.0D;
	/** <b>双板</b>：连续按住空格 <b>4</b> tick <b>之后</b>才开始累加角度（判据严格大于；短按＝纯跳跃、一点不转）。 */
	private static final int FLIP_HOLD_DELAY_TICKS = 4;
	/**
	 * <b>双板</b>：落地时与<b>直立</b>（0°/360°/720°…）的角距在 ±45° 内＝干净落地；超出＝摔倒（多翻几圈只要停在
	 * 直立附近也算净落）。<b>±45° 与单板同值</b>（两块板各一个常量，改一块不动另一块）。
	 */
	private static final double FLIP_LANDING_TOLERANCE_DEGREES = 45.0D;
	/** <b>双板</b>：摔倒时水平速度保留的比例（<b>0.5</b> ＝ 掉一半）；丢掉的那一半由 {@code SkiGlide} 的落地调整负账本在 2 秒内线性补回（{@code LANDING_ADJUST_TICKS} 40 tick）。 */
	private static final double CRASH_SPEED_MULTIPLIER = 0.5D;
	/** <b>双板</b>：摔倒后失控多少 tick（20 tick ＝ 1 s）：转向 / 压刃 / carve / 追视角全部跳过。 */
	private static final int CRASH_STUN_TICKS = 20;
	/** <b>双板</b>：摔倒扣血的上限（4.0 ＝ 偏差 180° 扣 2 颗心、90° 扣 1 颗心）；为什么用 {@code generic()} 而不是 {@code fall()} 见 {@link AirTuningSpec}。 */
	private static final double CRASH_DAMAGE_MAX = 4.0D;
	/**
	 * <b>双板：净落奖励</b>（水平速度倍率，<b>1.30</b>）：这一趟真的翻过（落地角度 ≠ 0 mod 360）
	 * 且干净落地时，水平速度 ×1.30，<b>多出来的那一份在 2 秒（40 tick）内线性衰减到 0</b>
	 * （相当于一小段冲刺，衰退期间允许短暂超过 {@link #MAX_SPEED}）。
	 * 判据与写法在 {@link SkiAir#applyLanding}、衰减在 {@code SkiGlide} 的<b>落地调整正账本</b>
	 * （{@code LANDING_ADJUST_TICKS}；惩罚是同一套的负账本，各自只差一个符号与倍率）。
	 * 想更猛改 1.45，想几乎没有感觉改 1.10，{@code 1.0} ＝ 关闭；游戏内「空翻成功奖励」开关也能整份关掉。
	 */
	private static final double FLIP_LANDING_BOOST = 1.30D;

	/**
	 * 双板这一份起跳 / 空翻数值（状态机在 {@link SkiAir}，数值留在这里，容器、表长校验与
	 * {@link SkiAir.Tuning} 的装配在 {@link AirTuningSpec}）。
	 */
	private static final SkiAir.Tuning AIR_TUNING = new AirTuningSpec(
			JUMP_POWER_BY_SPEED_LUT, JUMP_MAX_HEIGHT,
			COYOTE_TICKS, JUMP_BUFFER_TICKS, JUMP_COOLDOWN_TICKS, MAX_SPEED,
			FLIP_MIN_SPEED, FLIP_DEGREES_PER_TICK, FLIP_HOLD_DELAY_TICKS, FLIP_LANDING_TOLERANCE_DEGREES,
			CRASH_SPEED_MULTIPLIER, CRASH_STUN_TICKS, CRASH_DAMAGE_MAX, FLIP_LANDING_BOOST).toTuning();

	/**
	 * 动量每 tick 保留比例 ＝ 有效摩擦力：<b>0.998 ＝ 每 tick 保留 99.8%</b>（1 秒 −4%，半衰期 ≈ 17.3 s）；
	 * 两板同值，滑行手感的基线。
	 */
	private static final double MOMENTUM_DECAY = 0.998D;

	/**
	 * <b>双板刹车：每 tick 线性减掉的水平速度</b>（格/tick，<b>0.01</b>）。
	 *
	 * <p>满速 {@link #MAX_SPEED}（0.85）时 {@code 0.85 / 0.01 = 85} tick（≈ 4.2 s）线性降到 0 ——
	 * 按下就<b>立即、均匀</b>地减，不卡顿也不突然。旧写法是指数衰减 {@code speed × 0.92}：
	 * 判据（点积 0.3）没进闸时完全不刹、一进闸又每 tick 乘 0.92，低速度时一两 tick 就归零
	 * （用户实测的「一减就瞬间到 0」）。
	 *
	 * <p><b>0.03 → 0.01 ＝ 减速时长 ×3</b>（用户实测「减速太快」要求时间延长到 3 倍）：
	 * 原来满速 0.85 / 0.03 ≈ 28 tick（≈ 1.4 s）就停住，现在 85 tick（≈ 4.2 s），其余常量
	 * （{@link #BRAKE_ALIGN_MIN} / {@link #BRAKE_HOLD_TICKS} / {@link #BRAKE_STOP_SPEED}）不动。
	 *
	 * <p><b>想更慢改小、想更利落改大，只改这一个数</b>（<b>只服务双板</b>，单板的摩擦看
	 * {@link SnowboardControl}；两个方向共用：正向按 S 与反脚按 W 是同一个动作的两侧）。
	 */
	private static final double BRAKE_DECAY = 0.95D;

	/**
	 * <b>双板刹车接管的最小同向度</b>：速度单位向量与<b>身体轴线</b>同侧的点积阈值（<b>0.05</b>）——
	 * 正向按 S 看 {@code > +0.05}、反脚按 W 看 {@code < −0.05}，见 {@link #isBrakingInput(Entity, SkiKeys)}。
	 *
	 * <p>比 {@link #BRAKE_MIN_ALIGN} 0.3 小得多，目的就是<b>一按就刹</b>：0.3 的口径要等速度
	 * 与身体轴线夹角进到 72° 以内才成立，按下后的前一段（速度还横着 / 斜着走）完全不减速 ——
	 * 那正是用户实测的「按住 S 前一段完全不减速」。{@link #BRAKE_MIN_ALIGN} 仍只用于
	 * 「按键是刹车还是真的要往后走」的方向判定（{@link GlideSteering}），<b>不要</b>拿它当刹车接管阈值。
	 */
	private static final double BRAKE_ALIGN_MIN = 0.05D;

	/**
	 * <b>双板刹到 0 后保持 0 的 tick 数</b>（<b>8</b> tick ＝ 0.4 s）：
	 * 速度归零后这段时间水平速度锁 0、动量清掉，期间即使还按着反向键也不往后走（「减到 0 稍微停一下」），
	 * 过了才允许沿反方向起滑。
	 *
	 * <p><b>客户端 / 服务端各一张保持表</b>（{@link #BRAKE_HOLD_CLIENT} / {@link #BRAKE_HOLD_SERVER}）：
	 * 客户端那张由 {@link #applyBrake} 的保持段读写（唯一真正锁水平的写点）；服务端那张由
	 * {@link #brakeBookkeeping} 维护 —— <b>只记账、不写速度、不置 {@code hurtMarked}</b>，
	 * 因为服务端手里那份速度不是玩家真实速度（见 {@link #brakeBookkeeping}）。
	 */
	private static final int BRAKE_HOLD_TICKS = 8;

	/**
	 * <b>双板刹车「已经停下」的门槛</b>（格/tick，<b>0.02</b>）：线性减到 ≤ 它就当已停 ——
	 * 水平速度直接写 0（不然会留 0.01 这种几乎不动却还在漂的量），并进入
	 * {@link #BRAKE_HOLD_TICKS} 的保持段。与动量下限 {@code SkiGlide.MOMENTUM_MIN} 同值，
	 * 但<b>用途不同、各留一个名字</b>：那个是「动量小到不值得记」，这里是「速度已经可以当 0」。
	 */
	private static final double BRAKE_STOP_SPEED = 0.02D;

	/** <b>客户端</b>那张表：实体 id → 刹车到 0 后还要保持 0 的剩余 tick 数（两端各一张，理由见 {@link #table}）。 */
	private static final IdMap<Integer> BRAKE_HOLD_CLIENT = new IdMap<>();
	/** <b>服务端</b>那张表：同一份语义（见 {@link #table}）。 */
	private static final IdMap<Integer> BRAKE_HOLD_SERVER = new IdMap<>();

	/**
	 * <b>客户端</b>实体 id → <b>按下刹车那一刻</b>的水平速度（S₀，格/tick）。
	 *
	 * <p>存在的理由：客户端的减速斜坡（{@code SkisClient#tickBrakeAfterTravel}）在 {@code travel}
	 * <b>之后</b>才跑，那时速度已经被地面摩擦乘过 ≈0.546；拿它当 S₀ 会让「按下去的第一 tick」
	 * 先掉掉近一半，之后才是 0.95^n 的缓降。所以由 {@link #applyBrake} 在 {@code aiStep} 的 HEAD
	 * （travel 之前）记下真实 S₀，斜坡按它算 {@code S₀ × 0.95^n}。
	 *
	 * <p>只有双板读这张表（单板那边有自己的那条路，不改）；写入点是 {@link #applyBrake} 的客户端分支，
	 * 清理点是 {@link #startBrakeHold} / {@link #forgetBrakeEntry}（斜坡结束）与 {@link #forgetBody}。
	 */
	private static final IdMap<Double> BRAKE_ENTRY_CLIENT = new IdMap<>();

	/**
	 * <b>双板刹车的方向</b>判定阈值：速度方向与<b>身体轴线</b>（水平）的点积超过它（正向）／
	 * 低于它的相反数（反脚），就算「还在沿这一侧滑」。
	 *
	 * <p>也就是与<b>身体前方</b>夹角小于约 72° ⇒ 按 S 是<b>刹车 / 倒滑</b>（只减速、不拨方向）；
	 * 与<b>身体后方</b>夹角同样小于约 72°（点积 &lt; −{@link #BRAKE_MIN_ALIGN}，见
	 * {@link #isMovingBackward(Entity)}）⇒ <b>按 W 也是刹车 / 倒滑</b>，与正向完全对称。
	 * 中间 {@code [−0.3, +0.3]}（与身体轴线夹角 &gt; 72°，横着滑）两边都不算 —— 那时按 S 是真的
	 * 「往后走」、按 W 是真的「往前滑」。
	 *
	 * <p><b>只用于方向判定</b>（{@link GlideSteering} 决定按键是刹车还是真的往反方向走），
	 * <b>不是</b>刹车接管阈值 —— 接管看 {@link #BRAKE_ALIGN_MIN} 0.05（一按就刹）。
	 */
	private static final double BRAKE_MIN_ALIGN = 0.3D;

	/**
	 * <b>双板落地对齐的速度方向步长</b>（度/tick）：贴地后把水平速度的<b>方向</b>朝<b>身体轴线</b>
	 * 每 tick 最多掰这么多度 —— <b>5.0°/tick</b>（90°/s；180° 需 36 tick ＝ 1.8 s）。
	 *
	 * <p>目标不再是「身体前方」而是<b>身体轴线取近侧</b>（{@link #alignVelocity}：前 ＝ {@code BODY_YAW}、
	 * 后 ＝ {@code BODY_YAW + 180}，取离当前速度更近的那一例，换侧要当前侧残差超过
	 * {@link #ALIGN_SIDE_SWITCH_DEGREES} 120° 才翻）—— <b>双板能倒滑</b>，倒着滑松手不会被拽正。
	 * 锁侧后残差恒 ≤ 120°，5.0°/tick 下最坏 120° 要 24 tick ＝ 1.2 s 就贴上身体轴线
	 * （常见情形残差 ≤ 90° 时 18 tick ＝ 0.9 s；180° 需 36 tick ＝ 1.8 s）。
	 *
	 * <p>13.5 → <b>5.0</b>（与 26.2 准绳一致）：这个数是<b>下限</b>，真正的步长是
	 * {@code min(ALIGN_MAX_STEP_DEGREES 45°, max(本常量, |本 tick 身体转角|))} —— 身体在转的那几 tick
	 * 速度跟着身体转多少就转多少，只有身体没转时才退回 5.0°/tick。旧版 13.5°/tick 是另一套「入弯方向角推导」
	 * 的兜底值（那套已删），留着会让身体静止时速度也一 tick 扫 270°，看着像被就地掰正。
	 *
	 * <p>只转方向、不动大小；按 S（刹车 / 倒滑）那一 tick 不对齐（见 {@link #shouldAlignOnGround}）。
	 * 调手感：调「落地后方向跟上得多快」；单板那一侧是 {@code SnowboardControl} 的
	 * {@code ALIGN_BASE_DEGREES_PER_TICK}（5.0，<b>两块板各一个常量、互不影响</b>，数值统一但不要合并）。
	 *
	 * <p><b>只服务双板</b>：单板有自己的一份基准步长，见 {@code SnowboardControl} 的
	 * {@code ALIGN_BASE_DEGREES_PER_TICK}（那边自己读、不再借用这个常量）。这里保留包内可见性
	 * 只是不给 {@code private}，改这个数<b>只影响双板</b>。
	 */
	static final double ALIGN_DEGREES_PER_TICK = 5.0D;

	/**
	 * <b>双板对齐目标的换侧阈值</b>（度，<b>120.0</b>）：{@link #alignVelocity} 的目标是「身体轴线取近侧」
	 * （前 ＝ {@code BODY_YAW}、后 ＝ {@code BODY_YAW + 180}），而两侧的分界就在残差 90° ——
	 * 侧着滑（速度与身体轴垂直）时两侧距离几乎相等，逐 tick 取近侧会让目标在 0° 与 180° 之间来回翻、
	 * 速度方向跟着抖。
	 *
	 * <p><b>规则（两侧对称）</b>：已经锁过一侧时，<b>只有当前侧的残差绝对值超过这个角才翻到另一侧</b>
	 * （等价于「另一侧必须已经近到 &lt; 180° − 120° ＝ 60°」）；<b>没锁过侧</b>（刚上板 / 刚清表）仍直接取近的那侧
	 * （残差 ≤ 90° 取前，否则取后）。正滑与倒滑用同一条阈值。
	 *
	 * <p><b>已知副作用：90°–120° 这一段是「往回拽」</b>。偏角落在 90°–120° 之间时当前侧残差仍 ≤ 120°、
	 * <b>不翻侧</b>，速度方向于是沿长弧往<b>原侧</b>回正 —— 手感是「被往回拽」，而不是「直接变倒滑」。
	 * 想更早变倒滑就调小（90° 附近＝一过中线就翻），想更顽固就调大。
	 */
	static final double ALIGN_SIDE_SWITCH_DEGREES = 120.0D;

	/**
	 * <b>双板回正的硬上限</b>（度 / tick，<b>45.0</b>）：{@link #alignVelocity} 的步长先取
	 * {@code max(ALIGN_DEGREES_PER_TICK 5.0, |本 tick 身体转角|)}，再夹到本值。
	 *
	 * <p>残差最多 180°，单步必须 &lt; 90° 才能保证 {@link Mth#wrapDegrees} 取的一定是短弧；45° 远大于现在实际
	 * 可能的步长（双板每 tick 身体转角上限是 {@link #TURN_RATE_DEGREES} 5.0，W 追视角
	 * {@link #VIEW_TURN_RATE_DEGREES} 4.8 与它互斥，两者不会相加），所以正常滑行永远碰不到它，纯粹是兜底 ——
	 * 与单板 {@code ALIGN_MAX_STEP_DEGREES} 同值同构造，但<b>各一个常量</b>（改一块不动另一块）。
	 */
	private static final float ALIGN_MAX_STEP_DEGREES = 45.0F;

	/**
	 * <b>回正的死区</b>（度，<b>0.05</b>）：{@link #alignVelocity} 里角差小于它就当已经对上 ——
	 * <b>不写速度、不置 {@code hurtMarked}</b>（既防抖，也防每 tick 多发一份整份速度包）。
	 *
	 * <p>已经对齐时少一份同步，旋转量与改前不可分辨（0.05° 在 0.55 格/tick 下每 tick 只差不到 0.001 格位移，
	 * 远在客户端移动预测的容差里）。<b>与单板 {@code SkiGlide.ALIGN_DEAD_ZONE_DEGREES} 同值</b>
	 * （数值统一，但那一个在两块板共用的核心 {@code rotateHorizontalToward} 里；1.20.1 没有那个核心，
	 * 这里在本地复写同一份数学，所以各一个常量）。
	 */
	private static final float ALIGN_DEAD_ZONE_DEGREES = 0.05F;

	/** <b>客户端</b>那张表：实体 id → 对齐目标落在身体轴线的哪一侧（{@code +1} ＝ 前 / {@code -1} ＝ 后）。 */
	private static final IdMap<Float> ALIGN_SIDE_CLIENT = new IdMap<>();
	/** <b>服务端</b>那张表：同一份语义（为什么分两份见 {@link #table}）；与 {@link #BODY_YAW_CLIENT} 同生命周期。 */
	private static final IdMap<Float> ALIGN_SIDE_SERVER = new IdMap<>();

	private AlpineSkiControl() {
	}

	/**
	 * 按端选一份表（照 {@link SkiAir} 的 {@code CLIENT_STATES} / {@code SERVER_STATES}，与
	 * {@link SnowboardControl} 同一套做法）。
	 *
	 * <p><b>为什么每张表都要两份</b>：单机（集成服务端与客户端在同一个 JVM）里 {@code LocalPlayer} 与
	 * {@code ServerPlayer} <b>共用同一个 entity id</b>，而 {@link #turnBody} / {@link #turnTowardView}
	 * 这类「每 tick 加一个增量」的方法是<b>两端各调一次</b>。共用一张表时同一份增量被加两次 ——
	 * 单机的转向速率因此是专用服务器的 2 倍（`TURN_RATE_DEGREES` 2.0 在单机实际是 4.0）。
	 *
	 * <p><b>常量按「每端各跑一次」标定</b>：拆开后单机每 tick 只有一次写入，所以累加型 / 饱和步长型的
	 * {@link #TURN_RATE_DEGREES} 与 {@link #VIEW_TURN_RATE_DEGREES} 都 ×2，
	 * 单机逐 tick 与拆表前相同、专用服务器终于和单机一致。只在一端跑的
	 * {@link #ALIGN_DEGREES_PER_TICK}（{@link #alignVelocity}）<b>不翻倍</b>。
	 *
	 * @param clientSide {@code true} ＝ 客户端那一份、{@code false} ＝ 服务端那一份
	 */
	private static <T> IdMap<T> table(IdMap<T> clientTable, IdMap<T> serverTable, boolean clientSide) {
		return clientSide ? clientTable : serverTable;
	}

	// ---------------------------------------------------------------- 身体朝向

	/**
	 * 穿双板时锁住身体朝向：<b>第一次调用</b>记下当时的朝向，之后只由 {@link #turnBody} 改。
	 *
	 * @param clientSide {@code true} ＝ 客户端（{@code SkisClient}）、{@code false} ＝ 服务端（{@link SkiGlide}）
	 */
	public static void ensureLocked(int entityId, float yaw, boolean clientSide) {
		table(BODY_YAW_CLIENT, BODY_YAW_SERVER, clientSide).putIfAbsent(entityId, yaw);
	}

	/** 拿不到锁时用传入的视角兜底。 */
	public static float bodyYaw(int entityId, float fallback, boolean clientSide) {
		return table(BODY_YAW_CLIENT, BODY_YAW_SERVER, clientSide).getOrDefault(entityId, fallback);
	}

	/**
	 * 按输入转身体一步（+1 左 / -1 右 / 0 不转），返回新朝向。
	 *
	 * <p>MC 的水平朝向向量是 {@code (-sin yaw, cos yaw)}：<b>yaw 增大 ＝ 向右转</b>，
	 * 所以按 A（左）要<b>减</b>、按 D（右）要加。这里<b>只动身体朝向</b>，一个字的视角都不写。
	 * <b>客户端视角跟着转是调用点的事</b>：{@code SkisClient} 拿这里前后两次 {@link #bodyYaw} 的差交给
	 * {@code client/SkiViewSmoothing}（{@code noteBodyInputTurn}），由它按帧把 {@code yRot} 同量转过去 ——
	 * 所以「模型转多少、视角就转多少」，而本类（含服务端那一端）仍然只认 {@code BODY_YAW}。
	 *
	 * @param clientSide 写哪一端那张表（{@code SkisClient} 传 {@code true}、{@link SkiGlide} 传 {@code false}）
	 */
	public static float turnBody(int entityId, float fallback, double side, boolean clientSide) {
		IdMap<Float> bodyYaw = table(BODY_YAW_CLIENT, BODY_YAW_SERVER, clientSide);
		if (SkiAir.isStunned(entityId)) {
			// 硬着陆失控：A / D 不再转身体；本 tick 转角记 0（回正步长不该被上一段的转角抬高）
			table(TURN_STEP_CLIENT, TURN_STEP_SERVER, clientSide).put(entityId, 0.0F);
			return bodyYaw.getOrDefault(entityId, fallback);
		}
		float before = bodyYaw.getOrDefault(entityId, fallback);
		float yaw = before - (float) side * TURN_RATE_DEGREES;
		bodyYaw.put(entityId, yaw);
		// 把<b>本 tick 实际写入量</b>记下来（side = 0 时是 0）：alignVelocity 用它抬回正步长，
		// 保证速度不落后于身体（见 TURN_STEP_* 表）。
		table(TURN_STEP_CLIENT, TURN_STEP_SERVER, clientSide).put(entityId, Mth.wrapDegrees(yaw - before));
		return yaw;
	}

	/**
	 * <b>W：把身体朝视角方向转一步</b>（步长限幅、不越过目标），返回新朝向。
	 *
	 * <p>只转 {@code BODY_YAW}（本端那张），<b>不碰视角</b>：视角在世界坐标里不动，身体在下面转过去；
	 * 「视角相对身体」的偏角因此每 tick 收窄 {@link #VIEW_TURN_RATE_DEGREES} 度，
	 * 由 {@code client/SkiViewSmoothing} 的 {@code headOffset -= bodyStep} 自动收敛。
	 * 残余偏角小于 {@link #VIEW_TURN_MIN_DEGREES} 就不动（防抖）。
	 *
	 * <p><b>A / D 有输入的那一 tick 不许调本方法</b>（闸门在<b>调用点</b>：{@code SkisClient} 与 {@code SkiGlide}
	 * 各一处，判 {@code SnowboardControl.sideSign(keys) == 0}）。这是「W 与 A / D 同时按，两个都要生效」的
	 * <b>唯一</b>修法 —— 之前按 W 时身体追视角，追的步长 {@link #VIEW_TURN_RATE_DEGREES} 4.8°/tick
	 * <b>大于</b> A / D 的 {@link #TURN_RATE_DEGREES} 4.0°/tick，两者写同一张 {@code BODY_YAW}：
	 * 视角偏角 {@code δ = 视 − 身体} 换个符号，追视角那一项就把 A / D 的那一项抵消掉（|δ| ≥ 4.8 时甚至反号，
	 * 按 D 反而往左转）—— 用户看到的就是「按着 W 时 A / D 只生效一个 / 不起作用」。
	 * <b>输入本身一个字都不动</b>：W 的前后分量照旧交给原版（照旧前进），A / D 照旧转身体。
	 *
	 * <p>客户端与服务端各跑一次同一条规则（顺序：先 A / D 的 {@link #turnBody}，再这里），各写自己那张表。
	 *
	 * @param clientSide 写哪一端那张表（{@code SkisClient} 传 {@code true}、{@link SkiGlide} 传 {@code false}）
	 */
	public static float turnTowardView(int entityId, float fallback, float viewYaw, boolean clientSide) {
		IdMap<Float> bodyYaw = table(BODY_YAW_CLIENT, BODY_YAW_SERVER, clientSide);
		float yaw = bodyYaw.getOrDefault(entityId, fallback);
		if (SkiAir.isStunned(entityId)) {
			return yaw;   // 硬着陆失控：W 不再把身体朝视角追过去
		}
		float delta = Mth.wrapDegrees(viewYaw - yaw);
		if (Float.isNaN(delta) || Math.abs(delta) < VIEW_TURN_MIN_DEGREES) {
			return yaw;
		}
		float step = Mth.clamp(delta, -VIEW_TURN_RATE_DEGREES, VIEW_TURN_RATE_DEGREES);
		yaw += step;
		bodyYaw.put(entityId, yaw);
		// 覆写本 tick 转角（调用顺序：先 turnBody 再这里）：回正步长的 max 用它
		table(TURN_STEP_CLIENT, TURN_STEP_SERVER, clientSide).put(entityId, step);
		return yaw;
	}

	/**
	 * 脱板 / 换板：清掉这个实体的身体朝向与转向推导状态。
	 *
	 * @param clientSide {@code true} ＝ 客户端调用（{@code SkisClient}）、{@code false} ＝ 服务端调用
	 *                   （{@link SkiGlide}）；决定清哪一端的表 —— 单机里两端共用同一个 entity id，
	 *                   客户端清表不能把服务端的失控 / 冷却（以及服务端那份转向推导状态）一起抹掉
	 */
	public static void forgetBody(int entityId, boolean clientSide) {
		table(BODY_YAW_CLIENT, BODY_YAW_SERVER, clientSide).remove(entityId);
		// 对齐目标落在身体轴线哪一侧（前 / 后）：脱板 / 换板之后重新按当时的速度方向取近侧，
		// 不带着上一段的符号 —— 再穿板时身体可能已经被重锁成反方向
		table(ALIGN_SIDE_CLIENT, ALIGN_SIDE_SERVER, clientSide).remove(entityId);
		// 本 tick 身体转角（回正步长用）一起清：脱板 / 换板之后不能拿着上一段滑行的转角当这一 tick 的
		table(TURN_STEP_CLIENT, TURN_STEP_SERVER, clientSide).remove(entityId);
		// 刹到 0 的保持段：脱板 / 换板之后不能再锁着「停一下」（与 SkiGlide#forgetPhysics 同一条口径）
		table(BRAKE_HOLD_CLIENT, BRAKE_HOLD_SERVER, clientSide).remove(entityId);
		// 「按下刹车那一刻的速度」（客户端单份）：脱板 / 换板之后不能拿上一段的速度当 S₀
		BRAKE_ENTRY_CLIENT.remove(entityId);
		// 侧倾系数与「上一 tick 的 body yaw」（都是客户端单份，见 TURN_LEAN / TURN_LEAN_LAST_YAW）：
		// 脱板 / 换板 / 换飞行立刻回站姿，同时把 yaw 基准丢掉 —— 再穿板时 yaw 会被重锁成别的值，
		// 留着旧基准会在重锁那一 tick 算出一个大跳变、躯干凭空抽一下
		TURN_LEAN.remove(entityId);
		TURN_LEAN_LAST_YAW.remove(entityId);
		// 空中状态（含失控计时）只清本端那张，见 SkiAir#forgetClient 的注释
		if (clientSide) {
			SkiAir.forgetClient(entityId);
		} else {
			SkiAir.forgetServer(entityId);
		}
	}

	/**
	 * 整表清空：换世界 / 重连 / 换维度时由客户端（{@code SkisClient}）调用 —— 那些场合所有 id 都作废，
	 * 留着只会在 id 被复用时把上一段的身体朝向当成「已经锁好」。
	 *
	 * @param clientSide 清哪一端那套表；客户端调用传 {@code true}
	 */
	public static void forgetBodyAll(boolean clientSide) {
		table(BODY_YAW_CLIENT, BODY_YAW_SERVER, clientSide).clear();
		table(ALIGN_SIDE_CLIENT, ALIGN_SIDE_SERVER, clientSide).clear();
		table(TURN_STEP_CLIENT, TURN_STEP_SERVER, clientSide).clear();
		table(BRAKE_HOLD_CLIENT, BRAKE_HOLD_SERVER, clientSide).clear();
		BRAKE_ENTRY_CLIENT.clear();
		TURN_LEAN.clear();
		TURN_LEAN_LAST_YAW.clear();
	}

	// ---------------------------------------------------------------- 转向侧倾（纯观感）

	/**
	 * {@link #TURN_ROLL_DEGREES} 换成弧度（模型要弧度）。
	 *
	 * <p><b>为什么渲染侧要绕一层方法而不是直接读常量</b>：`AlpineSkiControl` 在 <b>main</b> 源集、渲染侧的
	 * `HumanoidModelMixin` 在 <b>client</b> 源集（两个编译任务）。`final static float` 会被 javac
	 * <b>常量折叠</b>进调用方的字节码 —— 光改这里的数、只重编 main 时，mixin 里躺着的还是旧字面量
	 * （「看起来像没生效」）。方法体在 main 里，改数值一定跟着重编，读的就一定是新值。
	 */
	public static float turnRollRadians() {
		return TURN_ROLL_DEGREES * Mth.DEG_TO_RAD;
	}

	/**
	 * 客户端每 tick 推进「转向侧倾」的平滑系数（<b>只对本机玩家</b>调一次）。
	 *
	 * <p><b>目标只看一件事：本 tick 身体实际转了多少</b>（用户 2026-11-18 改的口径 ——
	 * 「不用判定是否在地面上，只要按了身体就倾斜；视角跟着转、模型也在转的时候，也要做出对应的
	 * 左转右转动作，取决于模型转向方向是左还是右」）：
	 * <ol>
	 *   <li>取本 tick 的 {@code bodyYaw}（{@link #bodyYaw}，客户端那张 {@link #BODY_YAW_CLIENT}），
	 *       与 {@link #TURN_LEAN_LAST_YAW} 里上一 tick 的值作差、{@link Mth#wrapDegrees} 折回；</li>
	 *   <li>|差| ≥ {@link #TURN_LEAN_MIN_STEP_DEGREES}（0.25°）才算「在转」，目标取
	 *       <b>{@code -clamp(差 / TURN_LEAN_RATE_REF_DEGREES, -1, +1)}</b> —— 带符号的<b>模长系数</b>：
	 *       差 &gt; 0（yaw 增大 ＝ 向右）→ 负（向右倾）、差 &lt; 0 → 正（向左倾），转得越多绝对值越大、
	 *       单 tick 转角到 {@link #TURN_LEAN_RATE_REF_DEGREES}（4.0°）就顶满；没超过死区 → 0；</li>
	 *   <li>表里还没有上一 tick 的值（刚穿板 / 刚清表）—— 本 tick 先记基准、目标 0，下一 tick 才可能倾。</li>
	 * </ol>
	 *
	 * <p><b>不再看按键、也不再要求贴地</b>：A / D 转身体、按 W 追视角（{@link #turnTowardView}）转身体，
	 * 两条路都只改 {@code BODY_YAW}，所以空中按 A / D 照样倾、按 W 追视角也倾 —— 只要模型在转。
	 * <b>摔倒失控不用单独判</b>：{@link #turnBody} / {@link #turnTowardView} 在 {@link SkiAir#isStunned}
	 * 时都直接返回、不再改 {@code BODY_YAW}，差自然为 0。
	 *
	 * <p>当前值按 {@link #TURN_LEAN_LERP} 向目标靠拢（比例 lerp，约 6 tick 到 88%、第 7 tick 吸附），
	 * 所以身体刚开始转的那一刻不会硬抽；停转后躯干平滑回正。写入 {@link #TURN_LEAN}（客户端单份）；
	 * 渲染侧只读它，不做任何写入。
	 *
	 * @param entityId 本机玩家的实体 id
	 * @param bodyYaw  本 tick 结束时的身体朝向（度，{@link #bodyYaw(int, float, boolean)} 客户端那份）
	 */
	public static void tickTurnLean(int entityId, float bodyYaw) {
		Float lastYaw = TURN_LEAN_LAST_YAW.put(entityId, bodyYaw);   // 同时把本 tick 的值记成下一 tick 的基准
		float step = lastYaw == null || Float.isNaN(bodyYaw) ? 0.0F : Mth.wrapDegrees(bodyYaw - lastYaw);
		float target = 0.0F;
		if (Math.abs(step) >= TURN_LEAN_MIN_STEP_DEGREES) {
			// 转角归一成 ±1 内的连续模长系数；yaw 增大 ＝ 向右转 ⇒ 取负（向右倾），与渲染侧正角＝左倾同号
			target = -Mth.clamp(step / TURN_LEAN_RATE_REF_DEGREES, -1.0F, 1.0F);
		}
		float current = TURN_LEAN.getOrDefault(entityId, 0.0F);
		float next = current + (target - current) * TURN_LEAN_LERP;
		if (Math.abs(target - next) < TURN_LEAN_EPSILON) {
			next = target;   // 收尾：残差小于 5% 就吸附，不然永远留着一点点残角
		}
		if (next == 0.0F) {
			TURN_LEAN.remove(entityId);
		} else {
			TURN_LEAN.put(entityId, next);
		}
	}

	/**
	 * 系数立刻归零（脱板 / 换板 / 创造飞行 / 旁观：模型不再转，站姿立刻回正），
	 * <b>连「上一 tick 的 body yaw」一起清</b> —— 下一段滑行的第一 tick 重新取基准，
	 * 不会拿停顿前那个 yaw 算出一个大跳变（换板 / 换世界时 yaw 本就会被重锁）。
	 */
	public static void clearTurnLean(int entityId) {
		TURN_LEAN.remove(entityId);
		TURN_LEAN_LAST_YAW.remove(entityId);
	}

	/**
	 * 当前「转向侧倾」的平滑系数：{@code +1} ＝ 全量向左倾、{@code -1} ＝ 全量向右倾、
	 * 中间值 ＝ 按本 tick 转角比例倾（{@code TURN_LEAN_RATE_REF_DEGREES} 4.0°/tick 顶满）、{@code 0} ＝ 站姿。
	 * <b>渲染侧（{@code HumanoidModelMixin}）每帧读一次</b>，按 tick 取、不做 partialTick 插值
	 * （与单板的 {@code SnowboardControl.tiltValue} 同一口径：本身是渐进量，20 Hz 已经够顺）。
	 *
	 * <p>表里没记录（远端玩家 / 刚穿板 / 已经回到站姿）一律 {@code 0} —— 于是「非 Avatar、远端玩家、
	 * 表里没记录」在渲染侧是同一条路径：地面站姿，逐字不变。
	 */
	public static float turnLean(int entityId) {
		return TURN_LEAN.getOrDefault(entityId, 0.0F);
	}

	/**
	 * {@link #TURN_LEG_TILT_DEGREES} 换成弧度（渲染侧读）。同样<b>走方法而不是读常量</b>，理由见
	 * {@link #turnRollRadians()}：main 源集的 {@code final static float} 会被 javac 折进 client 源集的字节码。
	 */
	public static float turnLegTiltRadians() {
		return TURN_LEG_TILT_DEGREES * Mth.DEG_TO_RAD;
	}

	/**
	 * <b>某一条腿本 tick 的侧倒角</b>（弧度，<b>带符号</b>：正 ＝ 脚朝实体<b>右</b>侧倒、负 ＝ 朝左）。
	 *
	 * <p>{@code zRot} 的符号：模型里腿从髋<b>往下</b>长（局部 +y），{@code Rz} 把脚底 {@code (0, 12)} 映到
	 * {@code (−12·sinθ, 12·cosθ)}，而模型 <b>+x ＝ 实体左侧</b>，所以 <b>θ &gt; 0 ⇒ 脚朝实体右侧倒</b>
	 * （与上身侧倾正好相反：上身是头往上、θ &gt; 0 时朝左倒）。
	 *
	 * <p><b>只给外侧腿</b>：{@link #turnLean(int)} 系数的符号定哪条腿在外侧 —— {@code +1}（向左转）⇒
	 * <b>右腿</b>是外侧腿、向右倒（{@code θ > 0}）；{@code -1}（向右转）⇒ 左腿、向左倒（{@code θ < 0}）。
	 * 另一条腿恒返回 {@code 0}（保持屈膝站姿）。系数是<b>连续</b>的，转身到一半两条腿自然换身份，不会跳变。
	 *
	 * @param entityId 渲染对象（avatar）的实体 id；表里没记录（远端玩家 / 没穿板）返回 0
	 * @param rightLeg {@code true} ＝ 右腿、{@code false} ＝ 左腿
	 */
	public static float legTiltRadians(int entityId, boolean rightLeg) {
		float lean = turnLean(entityId);
		float outward = Math.max(0.0F, rightLeg ? lean : -lean);
		float radians = outward * turnLegTiltRadians();
		// 右腿正角（脚朝右）、左腿负角（脚朝左）—— 两侧都朝「外侧」
		return rightLeg ? radians : -radians;
	}

	/**
	 * 该腿的大腿前屈角要乘的比例（<b>0…1</b>）：侧倒多少就收掉多少屈膝，全倒时收到 0（膝口没有拐点，
	 * 大腿 / 小腿 / 脚在一条直线上）。
	 *
	 * <p>内侧腿（系数 0）恒 {@code 1.0F} —— 屈膝站姿逐字不变；没在转向时两条腿都是 {@code 1.0F}，
	 * 外观与改前完全一致。
	 */
	public static float legBendScale(int entityId, boolean rightLeg) {
		float lean = turnLean(entityId);
		return 1.0F - Math.max(0.0F, rightLeg ? lean : -lean);
	}

	// ---------------------------------------------------------------- 参数

	/** 双板：每下落 1 格加多少水平速度。 */
	public static double fallGainPerBlock() {
		return FALL_GAIN_PER_BLOCK;
	}

	/** 双板：速度上限（格/tick）。 */
	public static double maxSpeed() {
		return MAX_SPEED;
	}

	/** 双板这一份起跳 / 空翻数值（{@link SkiAir} 用；两块板各一份，互不影响）。 */
	public static SkiAir.Tuning airTuning() {
		return AIR_TUNING;
	}

	/** 双板：单 tick 下落加速上限。 */
	public static double fallGainPerTickMax() {
		return FALL_GAIN_PER_TICK_MAX;
	}

	/** 双板：动量衰减（越接近 1 越滑）。 */
	public static double momentumDecay() {
		return MOMENTUM_DECAY;
	}

	/*
	 * 双板：<b>贴地时的重力倍数</b>不再是常量 —— 它随水平速度每 tick 变
	 * （{@code clamp(1.2 + 0.6 × min(v / 0.85, 1), 1.2, 1.8)}：静止 1.2 ＝ 0.096 格/tick²、满速 0.85 时
	 * 1.8 ＝ 0.144），所以没有常量 getter。曲线与三个常量都在 {@code SkiGlide#applyGravity}，
	 * 两块板共用一条基准（满档点就是 {@link #maxSpeed()}）。1.0 = 原版 0.08 格/tick²。
	 */

	/** 双板：<b>穿板腾空时的重力倍数</b>（原版 0.08 格/tick² × 这个值 ＝ 0.076；见 {@link #AIR_GRAVITY_MULTIPLIER}）。 */
	public static double airGravityMultiplier() {
		return AIR_GRAVITY_MULTIPLIER;
	}

	/**
	 * 双板：刹车时<b>每 tick 保留的速度比例</b>（见 {@link #BRAKE_DECAY}）。
	 * 0.95 ＝ 每 tick 掉 5%：满速 0.85 约 73 tick（3.65 s）落到 0.02，半速约 62 tick（3.1 s）——
	 * 与初速无关，这是「不管多快都要差不多同样久」的唯一做法。取值必须 &lt; 1，1.0 ＝ 永不衰减（刹车失效）。
	 */
	public static double brakeDecay() {
		return BRAKE_DECAY;
	}

	/** 双板：<b>刹车接管的最小同向度</b>（与身体轴线的点积阈值，见 {@link #BRAKE_ALIGN_MIN}）。 */
	public static double brakeAlignMin() {
		return BRAKE_ALIGN_MIN;
	}

	/** 双板：<b>刹到 0 后保持 0 的 tick 数</b>（见 {@link #BRAKE_HOLD_TICKS}）。 */
	public static int brakeHoldTicks() {
		return BRAKE_HOLD_TICKS;
	}

	/** 双板：<b>刹车「已经停下」的门槛</b>（格/tick，见 {@link #BRAKE_STOP_SPEED}）。 */
	public static double brakeStopSpeed() {
		return BRAKE_STOP_SPEED;
	}

	/**
	 * <b>服务端包装</b>：与 {@link #isMovingForward(Entity)} 同一份实现，只把 {@code ServerPlayer} 接上去
	 * （{@link SkiGlide} 的双板分支、{@link GlideSteering#desiredDirection} 都是服务端调用点）。
	 */
	public static boolean isMovingForward(ServerPlayer player) {
		return isMovingForward((Entity) player);
	}

	/**
	 * 速度方向与<b>身体前方</b>（水平）的点积 &gt; {@link #BRAKE_MIN_ALIGN} 就算「还在往前滑」
	 * —— 此时按 S 是刹车（见 {@link SkiGlide} 的双板刹车分支）。
	 *
	 * <p><b>两端通用</b>：按 {@code entity.level().isClientSide()} 选本端那张 {@code BODY_YAW}
	 * （与 {@link #alignVelocity(Entity, SkiKeys)} 同一套选表写法），所以客户端 / 服务端都能问。
	 * 用<b>身体朝向</b>而不是视角：双板视角可以独立于滑行方向，拿视角判「在往前滑」会在转过身后失效。
	 */
	public static boolean isMovingForward(Entity entity) {
		return bodyAxisAlignment(entity) > BRAKE_MIN_ALIGN;
	}

	/**
	 * <b>反脚（倒滑）判据 —— 与 {@link #isMovingForward(Entity)} 完全对称</b>：速度方向与<b>身体前方</b>
	 * （水平）的点积 &lt; <b>−{@link #BRAKE_MIN_ALIGN}</b>（即与身体<b>后方</b>的夹角同样小于约 72°）
	 * 就算「还在往后滑」—— 此时按 W 是刹车，与「往前滑时按 S 刹车」是同一件事的两侧。
	 *
	 * <p><b>同一张 {@code BODY_YAW} 表、同一个阈值</b>（不新开常量、不改任何现有数值）：
	 * 两段区间 {@code (> +0.3, < −0.3)} 关于 0 对称，中间 {@code [−0.3, +0.3]}（横向滑，与身体轴线
	 * 夹角 &gt; 72°）两边都不算 —— 那一档按键才是真的「换方向 / 起步」。
	 * 两端通用，选表方式同 {@link #isMovingForward(Entity)}。
	 */
	public static boolean isMovingBackward(Entity entity) {
		return bodyAxisAlignment(entity) < -BRAKE_MIN_ALIGN;
	}

	/**
	 * 速度单位向量与<b>身体前方</b>单位向量（都在水平面上）的点积，{@code +1 ＝ 正对前方}、
	 * {@code −1 ＝ 正对后方}；没有水平速度时返回 {@code 0}（既不是往前也不是往后 ——
	 * 两个判据都因 {@link #BRAKE_MIN_ALIGN} 0.3 而不成立）。
	 *
	 * <p>{@link #isMovingForward(Entity)} / {@link #isMovingBackward(Entity)} 共用的唯一一份取值逻辑，
	 * 不复制成两份。
	 */
	private static double bodyAxisAlignment(Entity entity) {
		Vec3 motion = entity.getDeltaMovement();
		Vec3 horizontal = new Vec3(motion.x, 0.0D, motion.z);
		if (horizontal.lengthSqr() < 1.0E-6D) {
			return 0.0D;
		}
		// 用身体朝向而不是视角（理由见 isMovingForward(Entity)）；按端读自己那张 BODY_YAW
		float yaw = bodyYaw(entity.getId(), entity.getYRot(), entity.level().isClientSide()) * Mth.DEG_TO_RAD;
		Vec3 front = new Vec3(-Mth.sin(yaw), 0.0D, Mth.cos(yaw));
		return horizontal.normalize().dot(front);
	}

	// ---------------------------------------------------------------- 刹车（双板专用）

	/**
	 * <b>这一 tick 是不是「刹车按键」</b>（双板，<b>两个方向共用这一份判据</b>）：
	 * 按 S 且速度还在身体<b>前方</b>一侧（点积 &gt; {@link #BRAKE_ALIGN_MIN}），
	 * 或按 W 且速度还在身体<b>后方</b>一侧（点积 &lt; −{@link #BRAKE_ALIGN_MIN}）。
	 *
	 * <p>阈值用 {@link #BRAKE_ALIGN_MIN}（0.05）而<b>不是</b> {@link #BRAKE_MIN_ALIGN}（0.3）：
	 * 0.05 几乎「只要还沿这一侧走就接管」，所以<b>一按就开始减速</b>，没有「点积不到 0.3 就完全不刹」的空档。
	 * 0.3 那份仍只服务方向判定（{@link GlideSteering}：按键到底是刹车还是真的往后走），
	 * {@link #canAlignOnGround} 也改用本方法，与刹车保持同一口径。
	 *
	 * <p>速度几乎为 0 时 {@link #bodyAxisAlignment(Entity)} 返回 0，两个判据都不成立 ——
	 * 那时按键是「起步 / 换方向」，不是刹车；刚刹到 0 的那一小段由保持段（{@link #isBrakeHolding}）接管。
	 *
	 * <p>1.20.1 的按键快照是 {@link SkiKeys}（客户端来自 {@code LocalPlayer.input}，服务端来自
	 * {@link PlayerInput#get}），与 26.2 的 {@code Input} record 同一份语义。
	 */
	public static boolean isBrakingInput(Entity entity, SkiKeys input) {
		if (input == null) {
			return false;
		}
		double along = bodyAxisAlignment(entity);
		return (input.backward() && along > BRAKE_ALIGN_MIN)
				|| (input.forward() && along < -BRAKE_ALIGN_MIN);
	}

	/**
	 * <b>这一 tick 的按键里有没有刹车键</b>（双板：S 或 W，方向对不对由 {@link #isBrakingInput} 判）。
	 *
	 * <p>与 {@link #isBrakingInput} 的分工：那个还要求「速度还在这一侧」（点积 0.05 口径），
	 * 速度被写成 0 的那一 tick 它会翻假；这个方法<b>只看按键</b>，给客户端的刹车斜坡判「用户还按着没松手」。
	 * 斜坡靠它决定「判据翻假时是否保留已记下的 S₀」—— 详见
	 * {@code SkisClient#tickBrakeAfterTravel}。
	 */
	public static boolean isBrakeKeyHeld(SkiKeys input) {
		return input != null && (input.backward() || input.forward());
	}

	/**
	 * <b>双板刹车（客户端）</b>：按下即减速、掉多少留多少、松手维持当前速度。
	 *
	 * <p><b>为什么速度只由客户端写</b>：1.20.1 的玩家位置是<b>客户端权威</b>，决定位移的是客户端自己的速度。
	 * 服务端手里那份 {@code deltaMovement} 不是玩家真实速度 —— 它不接收客户端的移动包（
	 * {@code ServerGamePacketListenerImpl} 只 {@code absMoveTo} 位置、不 {@code setDeltaMovement}），
	 * 只按它自己的 {@code travel} + 摩擦衰减，刹车中的玩家那份往往已经 ≈ 0。服务端一旦用这份 ≈ 0 的速度判停
	 * （{@code braked <= BRAKE_STOP_SPEED}），就会 {@code setDeltaMovement(0) + hurtMarked} →
	 * {@code ClientboundSetEntityMotionPacket} → 客户端 {@code Entity#lerpMotion} <b>整份覆盖</b>，
	 * 客户端斜坡每 tick 写下去的速度在下一 tick 的 {@code travel} 之前就被抹成 0 ——
	 * 表现就是「一按刹车就停住」（单板没有这条服务端写 0 的路径，所以它正常）。
	 *
	 * <p>所以分工是：<b>客户端斜坡独占写权</b>（{@code SkisClient#tickBrakeAfterTravel}，
	 * {@code S₀ × 0.95ⁿ}），服务端只跑 {@link #brakeBookkeeping} 记账。
	 *
	 * <p><b>三种情形</b>（<b>只服务双板</b>，单板直接返回）：
	 * <ol>
	 *   <li><b>保持段还没走完</b>：水平速度写 0（{@code y} 不动）、剩余 −1、返回 ——
	 *       刹到停了之后锁 0 {@link #BRAKE_HOLD_TICKS} tick，期间按键不产生任何水平位移；</li>
	 *   <li><b>这一 tick 是刹车按键</b>（{@link #isBrakingInput}，双向共用 0.05 口径）：
	 *       只记下「按下那一刻」的速度 S₀（{@link #BRAKE_ENTRY_CLIENT}），<b>不写速度</b> ——
	 *       减速交给 {@code SkisClient#tickBrakeAfterTravel} 的 {@code S₀ × 0.95ⁿ}；</li>
	 *   <li><b>都不是</b>：什么都不做。</li>
	 * </ol>
	 *
	 * <p><b>调用位置</b>：客户端在 {@code LocalPlayerJumpMixin} 的 {@code aiStep} HEAD（本机玩家）——
	 * 必须在 {@code travel} 之前（S₀ 要在摩擦之前取）。服务端<b>不再调本方法</b>，
	 * 改调 {@link #brakeBookkeeping}（{@code SkiGlide.applyMomentumSkis}）。
	 *
	 * @param entity 穿板的玩家（本方法只对客户端实体生效，服务端转 {@link #brakeBookkeeping}）
	 * @param input  这一 tick 的按键；{@code null} 当作没按
	 */
	public static void applyBrake(Entity entity, SkiKeys input) {
		if (SnowboardControl.isSnowboard(entity)) {
			return;   // 只服务双板：单板的减速在 SnowboardControl / SkiGlide 的单板分支
		}
		if (!entity.level().isClientSide()) {
			// 服务端：<b>只记账、不写速度</b>。守卫放在这里而不是靠调用方记得别调 ——
			// 任何一端误调都不会再往服务端速度里写 0、也不会再每 tick 发一份整份覆盖的 SetEntityMotion。
			brakeBookkeeping(entity, input);
			return;
		}
		int id = entity.getId();
		Vec3 motion = entity.getDeltaMovement();
		Integer hold = BRAKE_HOLD_CLIENT.get(id);
		if (hold != null) {
			// 保持段：水平锁 0、y 不动；剩余到 0 就放行（下一 tick 才允许反向起滑）
			entity.setDeltaMovement(0.0D, motion.y, 0.0D);
			entity.hurtMarked = true;
			if (hold <= 1) {
				BRAKE_HOLD_CLIENT.remove(id);
			} else {
				BRAKE_HOLD_CLIENT.put(id, hold - 1);
			}
			return;
		}
		if (!isBrakingInput(entity, input)) {
			return;   // 没按刹车键：松手维持当前速度（不补速、不托底）
		}
		// ——— 客户端：本方法只留「保持段」+ 记下「按下那一刻」的速度 ———
		// 斜坡是 {@code SkisClient#tickBrakeAfterTravel}（按 S₀ × {@link #brakeDecay()}^n 写，
		// 与单板同一份代码、同一个 {@link #brakeDecay()}），所以客户端这一端只该由它写速度。
		//
		// <b>为什么不能在这里按「这一 tick 读到的速度」判衰减 / 判停</b>：1.20.1 的玩家位置与速度
		// 是客户端权威，服务端每 tick 的 {@code hurtMarked} 会广播一份
		// {@code ClientboundSetEntityMotionPacket}，而那是<b>整份覆盖</b>（{@code Entity#lerpMotion}）——
		// 服务端手里那份水平速度是它自己 {@code travel} + 摩擦出来的 ~0，于是客户端随时可能读到一帧 0。
		// 一旦在这里读到 0，`braked <= BRAKE_STOP_SPEED` 就成立：写 0 + 进 8 tick 保持段，
		// 而 {@code tickBrakeAfterTravel} 看到保持段又会整段让路 —— 这一下就是「按 S 一下就停」。
		// 单板没有保持段（{@code SnowboardControl} 那条路），所以只有双板会出现这个症状。
		//
		// <b>顺手记下 S₀</b>：这里是 {@code aiStep} 的 HEAD，也就是 travel（地面摩擦 ×0.546）之前 ——
		// 斜坡在 travel 之后才读速度，拿那个当 S₀ 会让按下刹车的第一 tick 先掉掉近一半。
		// putIfAbsent：整段刹车只记第一次（松手 / 刹停时由斜坡或 startBrakeHold 清掉）。
		BRAKE_ENTRY_CLIENT.putIfAbsent(id, motion.horizontalDistance());
	}

	/**
	 * <b>服务端刹车记账</b>（只服务双板）：维护服务端那张保持表（{@link #BRAKE_HOLD_SERVER}），并返回
	 * 「这一 tick 之后应有的水平速度」，供 {@code SkiGlide} 更新动量账本。
	 *
	 * <p><b>本方法绝不写 {@code deltaMovement}、绝不置 {@code hurtMarked}</b>，这是它与
	 * {@link #applyBrake} 的唯一区别，也是「双板刹车一下就停」的修法所在：
	 * <ul>
	 *   <li>服务端的 {@code deltaMovement} 不是玩家真实速度：{@code ServerGamePacketListenerImpl}
	 *       只把客户端上报的位置 {@code absMoveTo} 进来，<b>不写速度</b>，所以服务端那份速度只有它自己的
	 *       {@code travel} + 摩擦在管，刹车中的玩家常常已经掉到 {@code ≤ BRAKE_STOP_SPEED}；</li>
	 *   <li>服务端一旦 {@code hurtMarked}，{@code ServerEntity#sendChanges} 就发一份
	 *       {@code ClientboundSetEntityMotionPacket}，客户端 {@code Entity#lerpMotion} <b>整份覆盖</b>
	 *       三个分量（含水平）。客户端斜坡在 {@code aiStep} RETURN 写下的 S₀ × 0.95ⁿ 会在下一 tick 的
	 *       {@code travel} <b>之前</b>被这份包抹成 0 —— 客户端这一 tick 位移为 0，看起来就是「一按就停」；</li>
	 *   <li>于是服务端只留记账：<b>写权归客户端斜坡</b>（{@code SkisClient#tickBrakeAfterTravel}），
	 *       服务端不广播、不覆盖，客户端算出来的速度就一直是它自己那一条 0.95ⁿ 曲线。</li>
	 * </ul>
	 * <p>保持表语义照旧：刹停（服务端视角的「已停」）后进 {@link #BRAKE_HOLD_TICKS} 的保持段，
	 * 期间返回 0，让 {@link #isBrakeHolding} 的消费方（贴地对齐 / {@code SkiBoost}）在这段时间让路。
	 *
	 * @param entity 穿板的玩家（只在服务端调用；传客户端实体会走客户端表的语义，别这么用）
	 * @param input  这一 tick 的按键；{@code null} 当作没按
	 * @return 这一 tick 之后的水平速度（格/tick）：保持段 0、刹车中 {@code speed × BRAKE_DECAY}、
	 *         没在刹就是当前速度
	 */
	public static double brakeBookkeeping(Entity entity, SkiKeys input) {
		if (SnowboardControl.isSnowboard(entity)) {
			return entity.getDeltaMovement().horizontalDistance();   // 单板不在这条路上
		}
		int id = entity.getId();
		Integer hold = BRAKE_HOLD_SERVER.get(id);
		if (hold != null) {
			if (hold <= 1) {
				BRAKE_HOLD_SERVER.remove(id);
			} else {
				BRAKE_HOLD_SERVER.put(id, hold - 1);
			}
			return 0.0D;   // 保持段：账面速度 0（<b>不</b>写进实体）
		}
		double speed = entity.getDeltaMovement().horizontalDistance();
		if (!isBrakingInput(entity, input)) {
			return speed;   // 没在刹：账面速度就是当前速度
		}
		double braked = speed * BRAKE_DECAY;
		if (braked <= BRAKE_STOP_SPEED) {
			// 服务端这份速度已经到「当 0」的门槛：只进保持段记账，<b>不再写 0 + hurtMarked 广播</b>
			BRAKE_HOLD_SERVER.put(id, BRAKE_HOLD_TICKS);
			return 0.0D;
		}
		return braked;   // 线性/比例减速只记账，实体速度由客户端斜坡独占
	}

	/**
	 * <b>进入「刹到 0 后的保持段」</b>（只服务双板）：本端那张保持表写
	 * {@link #BRAKE_HOLD_TICKS}，水平速度立即写 0（{@code y} 不动）。
	 *
	 * <p>为什么要有这个入口：客户端的刹车现在分两段 —— {@code aiStep} HEAD 的
	 * {@link #applyBrake}（保持段 / 什么都不做）与 {@code aiStep} RETURN 的斜坡接管
	 * （{@code SkisClient#tickBrakeAfterTravel}，按 {@code S₀ − BRAKE_STEP × n} 直接写速度）。
	 * 斜坡走到 0 时必须能把「保持 0」交回 {@link #applyBrake} 的现有机制（下一 tick HEAD 就会看到
	 * 表里的剩余 tick 数并继续锁 0）。
	 *
	 * @param entity 穿板的玩家（按 {@code level().isClientSide()} 选本端那张表）
	 */
	public static void startBrakeHold(Entity entity) {
		if (SnowboardControl.isSnowboard(entity)) {
			return;   // 只服务双板
		}
		boolean clientSide = entity.level().isClientSide();
		table(BRAKE_HOLD_CLIENT, BRAKE_HOLD_SERVER, clientSide).put(entity.getId(), BRAKE_HOLD_TICKS);
		// S₀ 用完了：斜坡已经走到 0，下一次按刹车要重新记（否则拿上一段的速度当基准）
		BRAKE_ENTRY_CLIENT.remove(entity.getId());
		Vec3 motion = entity.getDeltaMovement();
		entity.setDeltaMovement(0.0D, motion.y, 0.0D);
		entity.hurtMarked = true;
	}

	/**
	 * <b>读「按下刹车那一刻的速度」</b>（格/tick；没有记录时返回 {@code 0}）。
	 *
	 * <p>唯一读者是客户端斜坡 {@code SkisClient#tickBrakeAfterTravel}（只对双板）：
	 * 用它当 S₀ 而不是 travel 之后那个被摩擦吃掉一半的速度，见 {@link #BRAKE_ENTRY_CLIENT}。
	 */
	public static double brakeEntrySpeed(int entityId) {
		return BRAKE_ENTRY_CLIENT.getOrDefault(entityId, 0.0D);
	}

	/** 忘掉「按下刹车那一刻的速度」（斜坡结束时由 {@code SkisClient#forgetBrakeRamp} 调）。 */
	public static void forgetBrakeEntry(int entityId) {
		BRAKE_ENTRY_CLIENT.remove(entityId);
	}

	/**
	 * <b>这个实体在本端是不是还在「刹到 0 后的保持段」里</b>（读本端那张 {@link #BRAKE_HOLD_CLIENT} /
	 * {@link #BRAKE_HOLD_SERVER}）。
	 *
	 * <p>三个消费方：{@link #canAlignOnGround}（保持段不回正）、{@link #applyBrake} 自己，
	 * 以及 {@code SkiGlide.applyMomentumSkis} / {@code SkiBoost} / {@code ClientInputMixin}（保持段不推速度）。
	 */
	public static boolean isBrakeHolding(Entity entity) {
		return table(BRAKE_HOLD_CLIENT, BRAKE_HOLD_SERVER, entity.level().isClientSide())
				.get(entity.getId()) != null;
	}

	// ---------------------------------------------------------------- 落地对齐（双板专用）

	/**
	 * <b>这一 tick 要不要做「贴地对齐」</b>（双板专用，判据<b>只有这一份</b>）：{@link #shouldAlignOnGround}
	 * 与 {@link #alignVelocity(Entity, SkiKeys)} 自己都走这里。
	 *
	 * <ol>
	 *   <li>{@code SkiAir.isStunned(entity.getId())} —— 硬着陆失控时跳闸（那张表两端各一份，
	 *       {@code isStunned} 内部两张都查，所以这里直接传 id 就够）；</li>
	 *   <li>{@link SkiGlide#isNearGroundForSpeed} —— <b>贴地口径与 26.2 统一</b>：{@code onGround()} 为真，
	 *       或脚底往下 {@link SkiGlide#NEAR_GROUND_RANGE}（现 1.5 格，中心列 + 3×3 邻列、每列往下
	 *       {@code SCAN_DEPTH} 3 格取最高方块上表面）内有方块且 {@code vy ≤ 0}
	 *       （后者兜坡面 {@code onGround} 逐 tick 抖动；{@code vy ≤ 0} 把起跳 / 上升段挡住）。
	 *       真腾空 / 跳崖时仍不掰方向（空中改速度方向会把人「拽」着走）；</li>
	 *   <li><b>没按「反向键」</b>：{@code input} 为 <b>null 时放行</b>（拿不到输入不该关掉对齐），
	 *       {@link #isBrakingInput} 为 true 直接返回 false（0.05 口径，与刹车接管同一份判据）—— 刹车 / 倒滑
	 *       这一 tick 不拨方向；<b>对称的一条</b>：{@code input.forward()} 且速度还在身体后方一侧（反脚刹车）
	 *       也返回 false —— 否则按 W 会先把倒滑速度沿短弧摆回前面（用户实测的「掰回前方」），
	 *       而刹车分支要的是先刹住倒滑、刹到停了才换成往前滑。横着滑（两个判据都不成立）时按 W 照旧摆方向；
	 *       刹到 0 的<b>保持段</b>（{@link #isBrakeHolding}）同样不拨方向。</li>
	 *   <li>水平速度<b>平方 &gt; 1.0E-4</b> —— 几乎停下就不值得掰方向；</li>
	 *   <li><b>没顶着墙</b>：{@link SkiGlide#isAgainstWall} 为真 → 不掰 —— <b>顶墙那一 tick 跳过</b>：
	 *       这一 tick 刚掰过去的角度会在同一 tick 的 {@code Entity#move()} 里被逐轴裁剪吃掉，
	 *       位移一点没变却把「身体前方 vs 实际位移」的夹角白白拉开一次。</li>
	 * </ol>
	 */
	private static boolean canAlignOnGround(Entity entity, SkiKeys input) {
		if (SkiAir.isStunned(entity.getId())) {
			return false;   // 硬着陆失控：落地对齐也跳闸（不另开写速度的点）
		}
		if (!SkiGlide.isNearGroundForSpeed(entity)) {
			return false;
		}
		// 反向键那一 tick 不回正（双向对称）：正向按 S ＝ 刹车 / 倒滑；反脚按 W ＝ 刹车。
		// 用 isBrakingInput（0.05 口径，与刹车接管同一份判据）：横着滑时按 W 仍是「往前摆方向」，不会一并挡掉。
		if (isBrakingInput(entity, input)) {
			return false;
		}
		// 刹到 0 的保持段也不回正：那段水平速度被锁 0，「方向」本来就没意义；
		// 更要紧的是保持段结束那一 tick 不能顺手把刚归零的方向掰到身体轴线上（刹车整段都不该拨方向）。
		if (isBrakeHolding(entity)) {
			return false;
		}
		Vec3 motion = entity.getDeltaMovement();
		if (motion.x * motion.x + motion.z * motion.z <= 1.0E-4D) {
			return false;
		}
		return !SkiGlide.isAgainstWall(entity);   // 顶墙 tick 不掰（见本方法 javadoc 第 5 条）
	}

	/**
	 * <b>这一 tick 要不要做「贴地对齐」</b>（服务端包装；判据见 {@link #canAlignOnGround}）。
	 *
	 * <p>跟 {@link #alignVelocity(Entity, SkiKeys)} 内部那道判据<b>一模一样</b>，所以「先问再调」与
	 * 「直接调」等价：{@code alignVelocity} 自己也会判一遍。
	 */
	public static boolean shouldAlignOnGround(ServerPlayer player, SkiKeys input) {
		return canAlignOnGround(player, input);
	}

	/**
	 * <b>贴地对齐（两端各跑一遍）</b>：把水平速度的<b>方向</b>朝<b>身体轴线</b>转
	 * {@code min(|残差|, min(ALIGN_MAX_STEP_DEGREES 45°, max(ALIGN_DEGREES_PER_TICK 5.0, |本 tick 身体转角|)))} 度
	 * —— <b>只改方向、大小一点不动</b>（绕 Y 旋转水平分量，{@code y} 原样保留），写回
	 * {@code setDeltaMovement} 并置 {@code hurtMarked = true}（服务端不置会被客户端的移动预测抹掉；
	 * 客户端不置则服务端那边不知道速度变了）。
	 *
	 * <p><b>目标 ＝ 身体轴线取近侧（双板能倒滑）</b>：身体轴线的两例是前 ＝ {@code BODY_YAW}（拿不到锁时用
	 * 实体 yaw 兜底）、后 ＝ {@code BODY_YAW + 180}；由 {@link #alignSide} 决定这一 tick 落在哪一侧 ——
	 * 没锁过侧时取<b>更近的那一例</b>，倒着滑时目标是「身体后方」＝ 与速度同向，松手不会被拽正。
	 * <b>换侧要当前侧残差超过 {@link #ALIGN_SIDE_SWITCH_DEGREES} 120° 才翻</b>，侧滑（残差 ≈ 90°）时
	 * 不会逐 tick 来回翻。
	 *
	 * <p><b>数学核心是 {@link #rotateHorizontalToward}</b>（26.2 里那份在 {@code SkiGlide} 的共用骨架里，
	 * 1.20.1 分叉没有它 —— 这里在本地复写同一份语义）：残差用 {@link Mth#wrapDegrees(float)} 取最短弧、
	 * 夹到本 tick 的步长、绕 Y 旋转水平分量、写回并置 {@code hurtMarked}，角差小于
	 * {@link #ALIGN_DEAD_ZONE_DEGREES} 0.05° 就当已对上（不写、不发包）。
	 *
	 * <p><b>角度换算</b>：{@code BODY_YAW} 是 {@code atan2(−x, z)} 口径（yaw 增大 ＝ 向右转），
	 * 核心用的是 {@code atan2(z, x)}，两者差恒定 90°，所以目标角传 {@code yaw + 90}。
	 *
	 * <p><b>服务端与客户端各跑一遍</b>（{@link SkiGlide} 的双板分支 + 客户端 {@code LocalPlayer#aiStep} HEAD，
	 * 客户端只对<b>本机玩家</b>跑；与单板 {@code SnowboardControl#alignCarveHeading} 同一做法）：
	 * 1.20.1 的位置是<b>客户端权威</b>，真正决定位移的是客户端自己的速度；服务端的速度写入要靠
	 * {@code hurtMarked} → {@code ClientboundSetEntityMotionPacket} 才传得下去，而这个包只在服务端算出误差
	 * 时才发 —— 客户端撞墙把方向裁歪后服务端那边没有误差、不发包，歪方向就永远没人掰。
	 * 两端只读<b>各自</b>那张 {@code BODY_YAW}（{@code entity.level().isClientSide()} 选表），
	 * 所以不会互相读错、也不会互相抵消：每端每实体每 tick 只跑这一次。
	 */
	public static void alignVelocity(Entity entity, SkiKeys input) {
		if (!canAlignOnGround(entity, input)) {
			return;
		}
		boolean clientSide = entity.level().isClientSide();   // 带 Entity 的调用点直接取端
		float yaw = bodyYaw(entity.getId(), entity.getYRot(), clientSide);   // 每端读自己那张表
		float targetYaw = alignSide(entity, yaw, clientSide) > 0.0F ? yaw : yaw + 180.0F;   // 身体轴线取近侧
		// 步长：基准 5.0°/tick，再让「速度不能落后于身体」兜底（max，与本 tick 身体实际转角比），
		// 最后夹到单次不越过半圈的硬上限 45°。转角由 turnBody / turnTowardView 写进 TURN_STEP_*。
		float bodyTurn = Math.abs(table(TURN_STEP_CLIENT, TURN_STEP_SERVER, clientSide)
				.getOrDefault(entity.getId(), 0.0F));
		float maxStep = Math.min(ALIGN_MAX_STEP_DEGREES,
				(float) Math.max(ALIGN_DEGREES_PER_TICK, bodyTurn));
		// yaw 是 atan2(−x, z) 口径、核心吃 atan2(z, x)：加 90° 换算（残差与旋转量完全等价）
		rotateHorizontalToward(entity, targetYaw + 90.0F, maxStep);
	}

	/**
	 * <b>贴地对齐（服务端薄包装）</b>：{@link SkiGlide} 的双板分支用它（输入取 {@link PlayerInput#get}
	 * 的按键快照），实际实现是 {@link #alignVelocity(Entity, SkiKeys)} —— 判据、限幅步长、
	 * {@code hurtMarked} 全在同一份里。
	 */
	public static void alignVelocity(ServerPlayer player) {
		alignVelocity(player, PlayerInput.get(player));
	}

	/**
	 * <b>这一 tick 对齐到身体轴线的哪一侧</b>（{@link #alignVelocity} 的唯一目标角来源）。
	 *
	 * <p>两个残差：朝前 ＝ {@code |wrapDegrees(BODY_YAW − 速度方向角)|}（0…180），朝后 ＝ 180 − 它 ——
	 * 角度都按 {@code atan2(−x, z)} 口径（与 {@code BODY_YAW} 同一套，yaw 增大 ＝ 向右转）。
	 * <b>没存过侧别</b> ⇒ 直接取残差小的那侧（残差 ≤ 90° 取前，否则取后）；<b>已经存过</b> ⇒
	 * 只有<b>当前侧残差绝对值超过 {@link #ALIGN_SIDE_SWITCH_DEGREES} 120°</b> 才翻
	 * （等价于另一侧已近到 &lt; 60°）。
	 *
	 * <p>读写的表按端分开（{@link #ALIGN_SIDE_CLIENT} / {@link #ALIGN_SIDE_SERVER}，见 {@link #table}），
	 * 与 {@code BODY_YAW} 同生命周期、由 {@link #forgetBody} / {@link #forgetBodyAll} 一起清 —— 不另开清理点。
	 * 这一份只是「上一 tick 选了哪侧」的锁存值，每端每实体每 tick 只写一次，所以不属于翻倍清单。
	 *
	 * @return {@code +1} ＝ 身体前方（{@code BODY_YAW}）、{@code -1} ＝ 身体后方（{@code BODY_YAW + 180}）
	 */
	private static float alignSide(Entity entity, float yaw, boolean clientSide) {
		IdMap<Float> sides = table(ALIGN_SIDE_CLIENT, ALIGN_SIDE_SERVER, clientSide);
		Vec3 motion = entity.getDeltaMovement();
		Float stored = sides.get(entity.getId());
		if (motion.x * motion.x + motion.z * motion.z < 1.0E-6D) {
			// 没有水平速度：没有「更近的一侧」可算，保持上一 tick 的侧别（没有就当前方）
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
			// 换侧：当前侧残差超过 120°（另一侧已 < 60°）才翻，否则维持原侧；
			// 90°–120° 之间不翻，速度方向沿长弧往原侧回正（「往回拽」而不是「直接变倒滑」）
			side = previousResidual > ALIGN_SIDE_SWITCH_DEGREES ? -previous : previous;
		}
		sides.put(entity.getId(), side);
		return side;
	}

	/**
	 * <b>把水平速度方向朝 {@code targetDegrees} 限幅转一步</b>（26.2 {@code SkiGlide#rotateHorizontalToward}
	 * 的本地复写；1.20.1 分叉里没有那个共用核心，语义逐条照抄）：
	 * 只改<b>方向</b>、大小与 {@code y} 都不动，写回 {@code setDeltaMovement} 并置 {@code hurtMarked = true}。
	 *
	 * <p>残差用 {@link Mth#wrapDegrees(float)}（−180…180，永远走短弧），夹到 {@code ±maxStepDegrees}；
	 * 残差 ≤ {@link #ALIGN_DEAD_ZONE_DEGREES}（0.05°）时当已经对上 —— <b>不写、不发包</b>。
	 * 没有水平速度（平方 &lt; 1e-6）也直接返回：没有方向可掰。
	 *
	 * @param targetDegrees 目标方向角（度，{@code atan2(z, x)} 口径）
	 * @param maxStepDegrees 本 tick 最多转多少度（正数）
	 * @return 这一 tick 有没有真的改过速度
	 */
	private static boolean rotateHorizontalToward(Entity entity, float targetDegrees, float maxStepDegrees) {
		Vec3 motion = entity.getDeltaMovement();
		if (motion.x * motion.x + motion.z * motion.z < 1.0E-6D) {
			return false;   // 没有水平速度：没有方向可掰
		}
		float currentDegrees = (float) Math.toDegrees(Math.atan2(motion.z, motion.x));
		float residual = Mth.wrapDegrees(targetDegrees - currentDegrees);
		if (Math.abs(residual) <= ALIGN_DEAD_ZONE_DEGREES) {
			return false;   // 死区：当作已对上（不写、不发包）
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
}
