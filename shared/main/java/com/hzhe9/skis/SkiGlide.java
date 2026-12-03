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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 穿着滑雪板时的滑行物理（每 tick 一次）：
 *
 * <ul>
 *   <li><b>滑行惯性（低摩擦）</b>：原版玩家在地面每 tick 会掉掉约 45% 的水平速度（10 tick 就基本停住），
 *       所以这里自己维护一份“动量”，按该板的动量衰减（{@link AlpineSkiControl#momentumDecay()} /
 *       {@link SnowboardControl#momentumDecay()}，0.998 ＝ 每 tick 保留 99.8%）慢慢衰减，
 *       并保证玩家速度不低于它——被撑出去、被下落加速加出来的速度能滑很久才停；</li>
 *   <li><b>下落加速</b>：每累计下降 1 格高度就换一点水平速度（踩地滑下坡、空中掉落都算），<b>方向永远沿当前水平速度</b>
 *       （单板也一样：不投影到身体横轴、不跟随身体朝向，空中转身后不会把速度拽向新朝向）；</li>
 *   <li><b>重力加重</b>：穿着板时把原版重力（{@code Attributes.GRAVITY}）改成该板倍数的值 ——
 *       真的改重力，不是每 tick 补一份向下的速度（全程生效：上升段也一起变沉，跳得更矮、落得更快）；</li>
 *   <li><b>雪面推进</b>：在雪面上时每 0.5 秒沿移动方向补一点推进（只认雪；冰面按普通地面处理）。
 * </ul>
 *
 * <p><b>单板只保留“下落加速”这一条</b>：低摩擦动量不捕获玩家自己走出来的速度、也不做雪面推进，
 * 免得平地走路 / 站坡上都会"莫名往前"。下落加速的方向<b>只沿当前水平速度</b>（不投影、不跟随身体朝向）；
 * 只有几乎没速度时才按 A / D 的侧向，否则不给。
 * W / S 只改姿态（前倾 / 后倾）与相机，<b>不给任何推进</b>。
 *
 * <p>不需要药水效果。
 */
public final class SkiGlide {
	private static final int REFRESH_INTERVAL_TICKS = 10;
	private static final double MIN_MOTION_SQR = 0.008D;
	private static final double GLIDE_PUSH = 0.055D;

	/**
	 * 地形扫描的<b>水平半径</b>（格）：中心列 + 3×3 邻列。
	 *
	 * <p>为什么不是只扫中心列：坡上 / 崖边一跳，地面往往不在人的正下方而是斜下方一格 ——
	 * 只看正下方会在「离地其实很近」时判成没有地面（扬雪有了、速度方向却不回正，就是这一条漏的）。
	 */
	private static final int SCAN_RADIUS = 1;
	/**
	 * 地形扫描的<b>深度</b>（方块，从脚底那一格往下数）：{@code dy} 0…{@link #SCAN_DEPTH} 共
	 * {@code SCAN_DEPTH + 1} 行。
	 *
	 * <p>取 3：脚底在格子最下面（y = k + 0.01）时 1.5 格以下已经落到 k−2 格，3 格深度才盖得住；
	 * 脚底在格子最上面（k + 0.99）时 1.5 格只到 k−1 格，多出来的深度就是留给斜坡与跳起的余量。
	 */
	private static final int SCAN_DEPTH = 3;
	/** 允许脚底陷进地面这么多格（站在雪层里 / 雪压到腿）仍然算「在地面上」。 */
	private static final double EMBED_TOLERANCE = 0.35D;
	/**
	 * <b>「踩在雪上」的距离容差</b>（格）：{@link #isOnSnow(Entity)} 的门槛 ——
	 * 脚底到雪面上表面（{@link GroundScan#snowGap()}）这么多以内就算踩在雪上（含轻微陷进雪层）。
	 *
	 * <p><b>它和 1.5 格那三条不是一回事</b>：滑行音 {@code GlideSounds#GROUND_RANGE} / 扬雪
	 * {@code SnowSpray#AIR_RANGE} / 贴地 {@code SnowboardControl#NEAR_GROUND_RANGE} 判的是
	 * 「离地多近还看得见 / 听得见 / 还能改速度方向」，这里判的是<b>脚是不是真的在雪面上</b>
	 * （雪面推进、落地闷响用）。所以不要把它们并成一个数。
	 */
	private static final double SNOW_TOUCH_GAP = 0.05D;

	/** 下落加速曲线的指数：1 = 线性、0.5 = 开方；0.7 = 略缓的边际递减（越小衰减越猛）。 */
	private static final double FALL_GAIN_EXPONENT = 1.0D;   // 1.0 = 线性：加速只跟累计格数成正比，掉多少格换多少速度，可预期
	/** 滑上一格台阶时扣掉多少水平速度（格/tick，0.04 ≈ 满速的 5% —— 顿一下但不至于卡住）。 */
	private static final double STEP_UP_PENALTY = 0.04D;
	/** 判定“上了一格台阶”的最小抬升高度（格）：半砖 / 整格都算，普通 0.6 步高不算。 */
	private static final double STEP_UP_MIN_HEIGHT = 0.5D;
	/**
	 * <b>穿板时的台阶高度</b>（格）：原版玩家默认 0.6，穿板时 1.0 —— 能直接滑上 1 格高的地面。
	 * 只在进入穿板状态那一 tick 写一次，脱板写回进入前的原值（见 {@link #enterSkiAttributes}）。
	 */
	private static final double SKI_STEP_HEIGHT = 1.0D;
	/**
	 * 每累计下落这么多格算一次，按次均匀给速度（**双板**；单板用 {@link SnowboardControl#descentStepBlocks()} 的 0.5）。
	 *
	 * <p>双板也按每 0.5 格结算：单次 = 0.1 × 0.5 = 0.05，
	 * 每格总量仍是 0.1（乘 step 保证“步长细” ≠ “给得多”），只是下坡降没半格就有第一份。
	 */
	private static final double STEP_BLOCKS = 0.5D;
	// 各板的滑行数值不在这里 —— 双板在 {@link AlpineSkiControl}，单板在 {@link SnowboardControl}，
	// 两边完全独立，调一个不会动到另一个。这里只留两板共用的“物理骨架”常量。
	/**
	 * 撞到方块（横向碰撞）时的额外衰减，避免一直顶着墙滑。
	 *
	 * <p><b>两板口径不同</b>：<b>单板</b>只在连续撞墙 ≥ {@link #MOMENTUM_HIT_TICKS_BEFORE_DECAY}
	 * tick 时才生效 —— 坡面上一次 {@code horizontalCollision} 很常见（贴面滑、蹭台阶边），
	 * 单 tick 就砍半会让整段弯回不来，真正「顶着墙」才该止损；<b>而且正在 carve 的 tick 整段豁免</b>
	 * （门槛与非 carve 的贴墙硬滑都保留）：转弯本身每 tick 把速度扫过方块面，连续贴面是常态而不是硬顶墙，
	 * 见 {@code applyMomentum} 里 A-3 那段。双板仍是撞一下即砍
	 * （不看 {@link #HIT_TICKS}，{@code horizontalCollision} 为真就乘本值）。
	 */
	private static final double MOMENTUM_DECAY_ON_HIT = 0.5D;
	/**
	 * 连续撞墙多少 tick 之后才按 {@link #MOMENTUM_DECAY_ON_HIT} 砍半（3 tick ＝ 0.15 s）。
	 * <b>只对单板生效</b>；双板撞一下即砍，不看这个门槛。
	 */
	private static final int MOMENTUM_HIT_TICKS_BEFORE_DECAY = 3;
	/** 动量低于这个值就丢掉。 */
	private static final double MOMENTUM_MIN = 0.02D;
	/**
	 * <b>速度方向回正的死区</b>（度）：{@link #rotateHorizontalToward} 里角差小于它就当已经对上 ——
	 * 不写速度、不发包（防抖，也防每 tick 多发一份同步包）。
	 *
	 * <p><b>两块板共用这一个常量</b>（单板 {@code SnowboardControl#alignCarveHeading} 用它，双板
	 * {@code AlpineSkiControl#alignVelocity} 合并后也用它 —— 双板以前没有死区，多出来的 0.05° 不可见）。
	 */
	public static final float ALIGN_DEAD_ZONE_DEGREES = 0.05F;

	/** 玩家实体 id → 上一 tick 的 Y。 */
	private static final IdMap<Double> LAST_Y = new IdMap<>();
	/** 玩家实体 id → 已累计但还没结算的下落高度。 */
	private static final IdMap<Double> DESCEND_ACCUM = new IdMap<>();
	/** 玩家实体 id → 当前滑行动量（水平速度）。 */
	private static final IdMap<Double> MOMENTUM = new IdMap<>();
	/** 玩家实体 id → <b>连续撞墙的 tick 数</b>（撞一下 +1、不撞清零），只有单板拿它当门槛，见 {@link #MOMENTUM_DECAY_ON_HIT}。 */
	private static final IdMap<Integer> HIT_TICKS = new IdMap<>();
	/**
	 * 玩家实体 id → <b>刹车到 0 后还要保持 0 的剩余 tick 数</b>（初值 {@link AlpineSkiControl#brakeHoldTicks()}，
	 * 8 tick ＝ 0.4 s）。「减到 0 稍微停一下」全靠这张表：期间水平速度锁 0、动量清掉，按键不造成后退；
	 * 剩余到 0 才允许沿反方向起滑（之后按 S 同时给方向）
	 * —— 否则刹到 0 那一 tick 之后按 S 立刻被当成「往后走」，用户的体感就是「刹不住、直接开始后退」。
	 *
	 * <p>{@link GlideSteering} 也读它（{@link #isHoldingBrake(int)}）：保持段里不拨方向。
	 * 与动量等一起在 {@link #forgetPhysics} 里清。
	 *
	 * <p><b>客户端另有一张同语义的表</b>（{@code AlpineSkiControl.BRAKE_HOLD_CLIENT}）：
	 * 26.2 玩家位置是客户端权威，这条刹车必须<b>两端各跑一遍</b>才压得住本机速度 ——
	 * 客户端那一份见 {@code AlpineSkiControl#applyBrake}，由 {@code LocalPlayerJumpMixin} 的
	 * {@code aiStep} HEAD 调用。两张表数值同源（{@code AlpineSkiControl.brakeDecay() / brakeHoldTicks() /
	 * brakeStopSpeed()}），互不读取，不会「同一份剩余被减两次」。
	 */
	private static final IdMap<Integer> BRAKE_HOLD = new IdMap<>();

	/**
	 * 玩家实体 id → <b>进入穿板状态前</b> {@code STEP_HEIGHT} 的 base 值。
	 *
	 * <p>这是「我们改过这个人的属性」的标记：<b>在表里＝当前处于穿板状态</b>（进出各写一次属性，
	 * 而不是每 tick 覆盖）。脱板时把记下来的原值写回去，而不是写死 0.6 / 默认值 —— 见 {@link #enterSkiAttributes}。
	 */
	private static final IdMap<Double> PRE_STEP_HEIGHT = new IdMap<>();
	/**
	 * 玩家实体 id → <b>当前这一格台阶高度是不是「细雪里还原后的原版值」</b>（{@code true} = 已按原值写过）。
	 *
	 * <p>细雪里要把 {@code STEP_HEIGHT} 从穿板时的 {@link #SKI_STEP_HEIGHT}（1.0）还原成进入前的原值
	 * （玩家 0.6）：1.0 的台阶高度本身就是「人能一步踩上雪面」的那条通道之一，细雪里必须按原版走。
	 * 只在<b>状态翻转那一 tick</b>写一次（进入细雪 / 离开细雪），不每 tick 覆盖属性 ——
	 * 与 {@link #APPLIED_GRAVITY} 同一条口径。
	 */
	private static final IdMap<Boolean> POWDER_STEP_HEIGHT = new IdMap<>();
	/** 玩家实体 id → <b>进入穿板状态前</b> {@code GRAVITY} 的 base 值（脱板还原用）。 */
	private static final IdMap<Double> PRE_GRAVITY = new IdMap<>();
	/** 玩家实体 id → 上一次真正写进 {@code GRAVITY} 的 base 值（值没变就不重写，避免抹掉别人的修改）。 */
	private static final IdMap<Double> APPLIED_GRAVITY = new IdMap<>();

	/**
	 * 玩家实体 id → <b>最近一次地形扫描</b>（结果 + 当时的 {@code gameTime} + 端 + level）。
	 *
	 * <p>同 tick 内对齐 / 滑行音 / 扬雪会反复问「离地多近」（客户端一 tick 里最多三处：
	 * {@code applyCarve} / {@code alignCarveHeading} / 双板的 {@code canAlignOnGround}，加扬雪与滑行音），
	 * 一次扫描 {@code 9 列 × (SCAN_DEPTH + 1) 格}，不缓存就是同一份数据扫四五遍。
	 *
	 * <p><b>复用条件</b>：{@code gameTime} 相等 <b>且</b> 同一端（{@code level.isClientSide()}）
	 * <b>且</b> 同一个 {@code Level} 实例 —— 服务端与客户端各有自己的 {@code gameTime}，
	 * 换维度 / 换世界时 {@code gameTime} 也可能撞上，所以三样都得对上。
	 * 清理点就挂在 {@link #forgetPhysics}（脱板 / 断线 / 换世界的既有入口），不另开一处。
	 */
	private static final IdMap<CachedScan> GROUND_SCAN = new IdMap<>();

	/**
	 * 玩家实体 id → <b>最近一次细雪检测</b>（结果 + 当时的 {@code gameTime} + 端 + {@code level}）。
	 *
	 * <p>存在理由与 {@link #GROUND_SCAN} 相同：同一 tick 里 {@code applyGravity} / {@code applyMomentum} /
	 * {@code isOnSnow} / {@code isNearGroundForSpeed} / 客户端刹车判据会反复问「在不在细雪里」，
	 * 而 {@link #computeInPowderSnow} 要按包围盒扫最多 2×4×2 格，不缓存就是同一份数据扫五六遍。
	 * 复用条件同样是「{@code gameTime} 相等 且 同一端 且 同一个 {@code Level}」，清理点也挂在
	 * {@link #forgetPhysics}。
	 */
	private static final IdMap<CachedPowder> POWDER_SNOW = new IdMap<>();

	/**
	 * <b>一次地形扫描的结果</b>（{@link #scanGround}）：<b>三个消费方读同一份数据</b>，只是各比各的阈值 ——
	 * 落地对齐 / carve 转速度看 {@link #terrainGap}（任意地表），滑行音看 {@link #snowGap}，
	 * 扬雪看 {@link #snowGap} + 用 {@link #snowSurfaceY} 定粒子出生高度。
	 *
	 * <p><b>只量方块形状，打死不靠碰撞箱</b>：每格用 {@code state.getShape(level, pos).max(Direction.Axis.Y)}
	 * 取顶面（1 层雪 = 0.125、满方块 = 1.0），距离一律是 {@code 脚底 y − 顶面 y}。
	 * 碰撞射线穿透无碰撞面的薄雪层、也只看正下方那一列 —— 坡上高速腾空时正下方是空的、
	 * 斜下方一格的雪面却近在咫尺，射线会说「离地很远」而实际贴着雪飞。
	 *
	 * @param terrainGap   脚底到「中心列 + 3×3 邻列里<b>最高</b>的那个非空气方块顶面」的距离（格）；
	 *                     扫描范围内一个非空气方块都没有就是 {@link Double#MAX_VALUE}。
	 *                     <b>不认材质</b>：石头 / 泥土 / 冰 / 水 / 植物都算 —— 对齐要的是「任何地表」，
	 *                     只认雪会让雪线以下的石坡、泥土坡彻底失去回正。
	 *                     （液体按它的方块形状算，水面形状顶 ≈ 方块底，所以水面通常量出来是「很深」；
	 *                     冰是完整方块，按普通地面算。）
	 * @param snowGap      同一口径，但<b>只算雪</b>（{@link BlockTags#SNOW}，冰不算）；没有雪就是
	 *                     {@link Double#MAX_VALUE}
	 * @param snowSurfaceY 上面那个雪面的 y（格，方块 y + 形状最高点）；没有雪就是 {@link Double#NaN}。
	 *                     它<b>不</b>按阈值过滤：可能落在 1.5 格之外 —— 用之前先看 {@link #snowGap}
	 */
	public record GroundScan(double terrainGap, double snowGap, double snowSurfaceY) {
	}

	/** {@link #GROUND_SCAN} 的缓存条目：结果 + 当时的 tick / 端 / level（复用条件见那张表的注释）。 */
	private record CachedScan(long gameTime, boolean clientSide, Level level, GroundScan scan) {
	}

	/** {@link #POWDER_SNOW} 的缓存条目：细雪检测结果 + 当时 tick / 端 / level。 */
	private record CachedPowder(long gameTime, boolean clientSide, Level level, boolean inPowderSnow) {
	}

	private SkiGlide() {
	}

	// ——— 起跳：必须在实体 tick 之前 ———
	// 原版是「这一 tick 写速度（jumpFromGround）→ 这一 tick 立刻位移（travel）」。服务端一旦 hurtMarked，
	// ServerEntity#sendChanges 就把整个 Entity 打包成 ClientboundSetEntityMotionPacket 发给玩家本人，
	// 客户端 Entity#lerpMotion 是**整份覆盖** deltaMovement。滑行时下面那些写速度的分支几乎每 tick 都
	// hurtMarked，所以只要服务端这一 tick 自己没跳，包里带的就是「下落速度」，会把客户端在实体 tick 里
	// 写的起跳冲量抹掉（穿板按空格"没反应"）。放在 START_SERVER_TICK：服务端在同一 tick 的最前面起跳，
	// 它发出去的包带的就是起跳速度。
	/**
	 * 服务端 tick <b>开始</b>时跑：起跳。装载器侧把它接到「服务端 tick 开始」事件
	 * （Fabric {@code START_SERVER_TICK} / NeoForge {@code ServerTickEvent.Pre}），逻辑双端共用。
	 */
	public static void onServerTickStart(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!isSkiing(player)) {
				continue;   // 没穿板 / 创造飞行 / 载具上：原版跳跃（或不跳）不管
			}
			// 服务端读不到「本 tick 有没有按住空格」，只能用客户端同步上来的上一份输入
			Input input = player.getLastClientInput();
			SkiAir.tryJump(player, SkiAir.tuning(player), input != null && input.jump(), player.onGround());
		}
	}

	/** 服务端 tick <b>结束</b>时跑：每个玩家一次物理结算。 */
	public static void onServerTickEnd(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			tickPlayer(player);
		}
	}

	/** 断线：这个 id 的所有表都丢掉（含「进入穿板前的属性原值」，理由见 forgetPlayer）。 */
	public static void onDisconnect(ServerPlayer player) {
		forgetPlayer(player.getId());
	}

	/** 服务端每 tick 每个玩家一次：兜底下车 → 起跳后的物理 → 该板自己的转向 → 动量。 */
	private static void tickPlayer(ServerPlayer player) {
		// 兜底：已经在车上 / 生物上，再右键穿上板 —— 新上车那一侧由 EntityStartRidingMixin 拦，
		// 已经在骑的这一侧只能靠「每 tick 检查一次，穿板就下车」。放在 isSkiing 早退之前：
		// 骑乘时 isSkiing 本来就是 false（见下面那个方法），不能等它。
		if (player.isPassenger() && SkisMod.isSkiFeet(player.getItemBySlot(EquipmentSlot.FEET))) {
			player.stopRiding();
		}
		if (!isSkiing(player)) {
			// 属性只在「刚脱板」这一 tick 还原一次（边沿），不是每 tick 写 —— 每 tick 无条件
			// setBaseValue 会把别的模组 / 药水对 STEP_HEIGHT / GRAVITY 的修改永久抹掉。
			exitSkiAttributes(player);
			forgetPhysics(player.getId());
			SnowboardControl.forget(player.getId(), false);
			AlpineSkiControl.forgetBody(player.getId(), false);
			// 空中状态 / 失控计时由上面两个 forget 清各自那一端（这里传 false ＝ 只清服务端的表）
			return;
		}
		// 起跳力度 / 后空翻 / 落地：服务端只管失控计时 —— 角度只有客户端知道（按住空格），
		// 落地时客户端发 {@code SkiFlip} 包过来，服务端用同一份判定结算（见 {@link SkiAir#applyLanding}）
		SkiAir.tickServer(player, SkiAir.tuning(player));
		if (SnowboardControl.isSnowboard(player)) {
			tickSnowboard(player);
		} else {
			tickSkis(player);
		}
		// 穿板时能直接滑上 1 格高的地面（原版玩家只能上 0.6 格）：只在进入穿板状态那一 tick 写一次
		enterSkiAttributes(player);
		// 细雪里把台阶高度还原成进入前的原值（0.6），离开细雪再写回 1.0 —— 只在翻转那一 tick 写
		applyStepHeight(player);
		applyGravity(player);   // 穿板时重力 ×倍数（单板 / 双板各一份，见 SnowboardControl / AlpineSkiControl）
		trackDescent(player);
		applyMomentum(player);
		if (SnowboardControl.isSnowboard(player)) {
			SnowboardControl.guardCarveSpeed(player);   // 单板：转向期间给速度下限（撞墙那一 tick 除外）
			// 单板：整 tick 最后一个写速度的点 —— 速度方向每 tick 朝**板轴**限幅回正
			// （只在贴地时生效 —— 空中速度方向一点都不动，落地后再朝板轴追，与双板同一条口径；
			// 不需要在 carve 里，也没有入弯基准这种状态）。
			// 客户端（SkisClient，只对本机玩家）跑的是同一个方法：位置是客户端权威，
			// 客户端歪掉的方向只能由客户端自己掰回来。
			SnowboardControl.alignCarveHeading(player, player.getLastClientInput());
		} else {
			// 双板：整 tick 最后一个写速度的点 —— 速度方向每 tick 朝**身体轴线近侧**限幅回正，
			// 步长 max(基准 5.0°, |本 tick 身体转角|) 再夹 45°（贴地且没按 S 时才跑；空中 / 顶墙一律不动）。
			// 与单板 alignCarveHeading 同一构造，不再有「转向期间由入弯方向推导」那一套 ——
			// 落地 / 转向 / 撞墙共用一个速率，不会出现坡上与平地落地手感不一致。
			if (AlpineSkiControl.shouldAlignOnGround(player, player.getLastClientInput())) {
				AlpineSkiControl.alignVelocity(player);
			}
		}
		if (player.level().getGameTime() % REFRESH_INTERVAL_TICKS == 0L) {
			glidePush(player);
		}
	}

	/** 单板这一 tick 的转向：服务端这一端一律传 false（只写 / 读服务端那张表）。 */
	private static void tickSnowboard(ServerPlayer player) {
		// ——— 单板 ———
		// 服务端这一端一律传 false：只写 / 读服务端那张表（客户端写它自己那张，见 SnowboardControl#table）
		SnowboardControl.ensureLocked(player.getId(), player.getYRot(), false);
		carve(player);
	}

	/** 双板这一 tick 的转向：A / D 转身体（4.0°/tick）；W 再朝视角方向补 4.8°/tick。视角一律不动。 */
	private static void tickSkis(ServerPlayer player) {
		// ——— 双板：A / D 转身体（4.0°/tick）；W 再朝视角方向补 4.8°/tick。视角一律不动 ———
		AlpineSkiControl.ensureLocked(player.getId(), player.getYRot(), false);
		Input input = player.getLastClientInput();
		double side = SnowboardControl.sideSign(input);
		// 每 tick 都调（side = 0 时写入量就是 0）：turnBody 顺带记下本 tick 实际转角（回正步长 = max(7°, 它)），
		// 这张表每 tick 必须从本 tick 的量起算，不能沿用上一 tick 的。客户端 SkisClient 也是每 tick 都调，两端一致。
		AlpineSkiControl.turnBody(player.getId(), player.getYRot(), side, false);
		// 顺序：先 A/D 再 W；S（后退）不触发。只转身体，视角靠 SkiViewSmoothing 收敛。
		// <b>A / D 有输入就不追视角</b>：追视角 4.8°/tick > A / D 的 4.0°/tick，两个一起写同一张
		// BODY_YAW 会互相抵消 / 反向（「按着 W 时 D 不起作用」），W 的前进不受影响 —— 口径与客户端
		// SkisClient 那一处相同，理由写在 AlpineSkiControl#turnTowardView 的 javadoc。
		if (input != null && input.forward() && side == 0.0D) {
			AlpineSkiControl.turnTowardView(player.getId(), player.getYRot(), player.getYRot(), false);
		}
	}

	/**
	 * 穿着滑雪板（双板 / 单板）、且不在创造飞行 / 骑乘等状态下才算滑行。
	 *
	 * <p>「穿板 + 不在创造飞行」这一条是共有判据 {@link SkisMod#isSkiMotionActive}（客户端也读它，
	 * 见 {@code ClientInputMixin} / {@code SkisClient}）—— 免得同一个条件两端各写一份之后走偏。
	 * 这里只多一条服务端特有的「骑乘时不算」（骑乘由下面的兜底请下车）。
	 */
	private static boolean isSkiing(ServerPlayer player) {
		return SkisMod.isSkiMotionActive(player) && !player.isPassenger();
	}

	/** 下落加速：比较每 tick 的 Y 变化，累计下降高度；每满 STEP_BLOCKS 格就沿当前方向加一点速度。 */
	private static void trackDescent(ServerPlayer player) {
		Integer id = player.getId();
		double y = player.getY();

		Double lastY = LAST_Y.put(id, y);
		if (lastY != null) {
			double down = lastY - y;
			if (down > 0.0D) {
				DESCEND_ACCUM.merge(id, down, Double::sum);
			} else if (-down >= STEP_UP_MIN_HEIGHT && player.onGround()) {
				stepUpPenalty(player);   // 滑上去一格：按每格 STEP_UP_PENALTY 减速
			}
		}

		double accumulated = DESCEND_ACCUM.getOrDefault(id, 0.0D);
		boolean board = SnowboardControl.isSnowboard(player);
		// 结算步长按板取：两板现在同粒度 0.5 格一次（双板 STEP_BLOCKS、单板 DESCENT_STEP_BLOCKS，各自独立）
		double step = board ? SnowboardControl.descentStepBlocks() : STEP_BLOCKS;
		if (accumulated < step) {
			return;
		}

		double steps = Math.floor(accumulated / step);
		DESCEND_ACCUM.put(id, accumulated - steps * step);

		// 各取各的（双板 AlpineSkiControl / 单板 SnowboardControl），互不影响
		// 两板同一种曲线：基数 × (累计格数)^FALL_GAIN_EXPONENT
		// 指数 < 1 时才边际递减；当前取 1（线性）—— 下坡加速不随下落距离打折，手感可预期。
		// ⚠ 乘 step 是为了让“步长细”不等于“给得多”：总量仍是「每下降 1 格 = 基数」。
		double cap = board ? SnowboardControl.fallGainPerTickMax() : AlpineSkiControl.fallGainPerTickMax();
		double base = board ? SnowboardControl.fallGainPerBlock() : AlpineSkiControl.fallGainPerBlock();
		double gain = Math.min(Math.pow(steps, FALL_GAIN_EXPONENT) * base * step, cap);
		Vec3 direction = descentDirection(player);
		if (direction == null) {
			return;   // 单板：没有横向速度也没按 A / D —— 不给加速（否则就是“莫名往前”）
		}
		player.addDeltaMovement(direction.scale(gain));
		MOMENTUM.merge(id, player.getDeltaMovement().horizontalDistance(), Math::max);   // 让加速出来的速度被动量托住
		clampToMaxSpeed(player);
		player.hurtMarked = true;   // 让客户端也吃到这份加速，不然会被客户端的移动预测抹掉
	}

	/**
	 * <b>穿板状态开始</b>（进入边沿，每段只跑一次）：记下 {@code STEP_HEIGHT} / {@code GRAVITY} 的<b>原值</b>，
	 * 再把台阶高度写成 {@link #SKI_STEP_HEIGHT}（26.2 里它不是 {@code setMaxUpStep}，而是属性
	 * {@link Attributes#STEP_HEIGHT}，原版玩家默认 0.6 格）。重力交给 {@link #applyGravity}（它按贴地 / 腾空换档）。
	 *
	 * <p><b>为什么记原值</b>：{@code setBaseValue} 是覆盖式写入。以前每 tick 都写「脱板恢复 0.6 / 默认重力」，
	 * 于是别的模组、药水或数据包对这两条属性的 base 值改动会被我们**永久抹掉**。现在只记一次、只还原一次，
	 * 还的是「我们自己进来之前那个值」——别人的修改原样还在。
	 */
	private static void enterSkiAttributes(ServerPlayer player) {
		Integer id = player.getId();
		AttributeInstance step = player.getAttribute(Attributes.STEP_HEIGHT);
		if (step != null) {
			// putIfAbsent 返回 null ＝ 这一段刚进来：这时才记原值 + 写一次台阶高度。
			// 之后每 tick 都会调到这里，但那两次写入都跳过了（否则还是「每 tick 覆盖式写属性」）。
			if (PRE_STEP_HEIGHT.putIfAbsent(id, step.getBaseValue()) == null) {
				step.setBaseValue(SKI_STEP_HEIGHT);
			}
		}
		AttributeInstance gravity = player.getAttribute(Attributes.GRAVITY);
		if (gravity != null) {
			PRE_GRAVITY.putIfAbsent(id, gravity.getBaseValue());
		}
	}

	/**
	 * <b>细雪里的台阶高度</b>：在细雪里把 {@code STEP_HEIGHT} 还原成进入穿板前的原值
	 * （玩家默认 0.6），离开细雪再写回 {@link #SKI_STEP_HEIGHT}（1.0）。
	 *
	 * <p>为什么细雪里必须还原：穿板时 1.0 的台阶高度是为了「一步滑上 1 格地面」；在细雪里它会让
	 * 玩家在雪面边缘被<b>台阶抬升</b>托一下，配合其它每 tick 写速度的分支，人就停在雪面上不陷进去。
	 * 原版玩家在细雪里是 0.6 —— 这里照着还原，原版重力才把人带下去。
	 *
	 * <p>只在<b>状态翻转那一 tick</b>写（{@link #POWDER_STEP_HEIGHT} 记当前状态），不每 tick 覆盖；
	 * 脱板时 {@link #exitSkiAttributes} 会把原值写回并清掉这张表。
	 */
	private static void applyStepHeight(ServerPlayer player) {
		Integer id = player.getId();
		Double original = PRE_STEP_HEIGHT.get(id);
		AttributeInstance step = player.getAttribute(Attributes.STEP_HEIGHT);
		if (original == null || step == null) {
			return;
		}
		boolean powder = isInPowderSnow(player);
		Boolean applied = POWDER_STEP_HEIGHT.get(id);
		if (applied != null && applied == powder) {
			return;   // 状态没翻转：不写（避免每 tick 覆盖属性）
		}
		step.setBaseValue(powder ? original : SKI_STEP_HEIGHT);
		POWDER_STEP_HEIGHT.put(id, powder);
	}

	/**
	 * <b>穿板状态结束</b>（离开边沿，每段只跑一次）：把 {@link #enterSkiAttributes} 记下的原值写回去。
	 *
	 * <p>没记过（这一段根本没穿板 / 已经还原过）就什么都不写 —— 不再对全场玩家每 tick 无条件
	 * {@code setBaseValue} 一次。{@link #APPLIED_GRAVITY} 一并清掉，下一段穿板重新按档写。
	 */
	private static void exitSkiAttributes(ServerPlayer player) {
		Integer id = player.getId();
		POWDER_STEP_HEIGHT.remove(id);   // 台阶高度的「细雪还原」状态：脱板这一段结束，下次穿板重新判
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

	/**
	 * <b>贴地重力倍数的下限</b>（静止时）：0.08 × 1.2 = <b>0.096</b> 格/tick²。
	 * <p>贴地倍数随水平速度线性爬升，两块板共用这一条基准（曲线只在 {@link #groundGravityMultiplier} 一处）。
	 */
	private static final double GROUND_GRAVITY_MIN = 1.2D;
	/** 贴地倍数随水平速度的爬升斜率：速度涨到基准 {@link AlpineSkiControl#maxSpeed()}（双板 0.85）时再加 0.6（1.2 → 1.8）。 */
	private static final double GROUND_GRAVITY_SPEED_GAIN = 0.6D;
	/** <b>贴地重力倍数的上限</b>（双板满速 0.85 格/tick 时达到）：0.08 × 1.8 = <b>0.144</b> 格/tick²。 */
	private static final double GROUND_GRAVITY_MAX = 1.8D;
	/** 写 GRAVITY 前的比较容差：贴地倍数每 tick 都可能随速度变，差值 ≤ 它就不写（避免每 tick 无意义覆盖）。 */
	private static final double GRAVITY_WRITE_EPSILON = 0.0001D;

	/**
	 * <b>穿板时的重力</b>：26.2 里重力就是属性 {@link Attributes#GRAVITY}（默认 0.08 格/tick²，就是这里的基准，
	 * 倍数 1.0 = 原版），这里把它改成「原版默认 × 倍数」。
	 *
	 * <p><b>贴地 / 腾空两档</b>，按 {@code player.onGround()} 二选一（<b>只有这一刀，没有「上升段 / 下落段」第三相位</b>）：
	 * <ul>
	 * <li><b>贴地</b>（滑行、落地压雪）：随<b>水平速度线性爬升</b> ——
	 * {@code clamp(1.2 + 0.6 × min(v / 0.85, 1), 1.2, 1.8)}，v = 当前 {@code deltaMovement} 的水平速度（格/tick）。
	 * 静止 <b>1.2</b>（0.096 格/tick²）、双板满速 0.85 时 <b>1.8</b>（0.144）；单板满速只有 0.55，
	 * 所以它最高只到 <b>1.588</b>（0.127 格/tick²）。<b>两块板共用这一条基准</b>：满档点是
	 * {@link AlpineSkiControl#maxSpeed()}（0.85），所以快滑贴地更沉、慢滑不砸。</li>
	 * <li><b>腾空</b>（跳跃 / 坠落）：各板自己的 {@code AIR_GRAVITY_MULTIPLIER}（两板 <b>0.95</b> = 0.076 格/tick²），
	 * 比原版轻一点 —— 空中飘一点、滞空更长。</li>
	 * <li><b>细雪</b>（{@code player.isInPowderSnow}）：<b>原版重力</b>（倍数 1.0）—— 陷进细雪是原版行为，
	 * 穿板那两档都不该作用在它上面。</li>
	 * </ul>
	 *
	 * <p><b>只在值真的变了的时候写</b>（换档 / 换板 / 速度变化超过 {@link #GRAVITY_WRITE_EPSILON}）：
	 * {@code setBaseValue} 是覆盖式写入，每 tick 都写一遍会把别人对这条属性 base 值的修改抹掉。
	 * 因为贴地倍数现在每 tick 都可能变，写回前的比较用<b>容差 1.0E-4</b>而不是「完全相等」。
	 * 写 GRAVITY 的地方全类只有两处 —— 这里（换档时）与 {@link #exitSkiAttributes}（脱板还原成进入前的原值）——
	 * 不要另加第三个写点（本工程踩过「两处各 clamp 一次」的坑）。
	 *
	 * <p>原版重力在穿板时太轻（贴地下落像飘在空里），所以贴地要「比平时更快」这一档；空中则比原版还轻 ——
	 * 跳高表就是按空中的 0.076 反解的（起跳首 tick 仍读贴地档）。
	 * （试过「贴地 / 腾空两态 + 前馈地形跟随」的控制器，实测贴太紧、会瞬间吸到下一格，
	 * 已回退到这条重力方案 —— 别再自作主张加贴地控制。）
	 */
	private static void applyGravity(ServerPlayer player) {
		AttributeInstance attribute = player.getAttribute(Attributes.GRAVITY);
		if (attribute == null) {
			return;
		}
		boolean board = SnowboardControl.isSnowboard(player);
		boolean grounded = player.onGround();
		// 贴地 → 随水平速度线性爬升的倍数（两板共用一条基准）；腾空 → 该板的 AIR_GRAVITY_MULTIPLIER（两板 0.95）
		// 细雪 → 原版重力（倍数 1.0）：穿板那套「贴地更沉 / 空中更轻」都不该作用在细雪上，
		// 否则要么沉得更快、要么飘在雪面上，都不是原版「陷进去」的手感。
		double multiplier = isInPowderSnow(player)
				? 1.0D
				: (grounded
						? groundGravityMultiplier(player.getDeltaMovement().horizontalDistance())
						: (board ? SnowboardControl.airGravityMultiplier() : AlpineSkiControl.airGravityMultiplier()));
		double value = Attributes.GRAVITY.value().getDefaultValue() * multiplier;
		Double applied = APPLIED_GRAVITY.get(player.getId());
		if (applied != null && Math.abs(applied - value) <= GRAVITY_WRITE_EPSILON) {
			return;   // 值没实质变化（也没换板）：不必再覆盖一遍
		}
		attribute.setBaseValue(value);
		APPLIED_GRAVITY.put(player.getId(), value);
	}

	/**
	 * <b>贴地重力倍数</b>：{@code clamp(1.2 + 0.6 × min(v / 0.85, 1), 1.2, 1.8)} ——
	 * 随水平速度线性爬升，<b>两块板共用一条基准</b>（满档点 0.85 直接取 {@link AlpineSkiControl#maxSpeed()}，
	 * 不另写一份；单板满速 0.55 只到 1.588）。
	 */
	private static double groundGravityMultiplier(double horizontalSpeed) {
		double t = Math.min(horizontalSpeed / AlpineSkiControl.maxSpeed(), 1.0D);
		double multiplier = GROUND_GRAVITY_MIN + GROUND_GRAVITY_SPEED_GAIN * t;
		return Math.max(GROUND_GRAVITY_MIN, Math.min(GROUND_GRAVITY_MAX, multiplier));
	}

	/**
	 * 滑上一格台阶的减速：每上一格扣 {@link #STEP_UP_PENALTY} 格/tick。
	 *
	 * <p>动量要一起扣 —— 不然下一步 {@code applyMomentum} 又用旧的动量把速度托回来，等于没减。
	 */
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

	/** 把水平速度压到 {@link GlideSteering#maxGlideSpeed(ServerPlayer)} 以内（垂直分量不动）。 */
	private static void clampToMaxSpeed(ServerPlayer player) {
		// 上限按板取（单板 / 双板各自一个值）；正账本（净落奖励）期间允许临时超出这一份，见 LANDING_ADJUST
		Vec3 motion = player.getDeltaMovement();
		double speed = motion.horizontalDistance();
		double max = GlideSteering.maxGlideSpeed(player) + landingAdjustExtra(player.getId());
		if (speed > max) {
			double keep = max / speed;
			player.setDeltaMovement(motion.x * keep, motion.y, motion.z * keep);
		}
	}

	// ---------------------------------------------------------------- 落地调整（只服务端，带符号账本）

	/**
	 * <b>落地调整的持续时间</b>（tick）：<b>40 ＝ 2 秒</b>。奖励与惩罚<b>共用这一条</b> ——
	 * 账本里那一份带符号的速度在这段时间里每 tick 走固定的一步（线性），正好 2 秒走完。
	 */
	public static final int LANDING_ADJUST_TICKS = 40;

	/**
	 * 实体 id → <b>还没走完的落地调整量</b>（格/tick，<b>带符号</b>）。
	 *
	 * <p><b>正数 ＝ 待褪掉的「额外速度」</b>（净落奖励：落地当 tick 水平速度 ×1.3 多出来的那一份），
	 * 每 tick 从实际速度与动量里各扣掉一步，40 tick 后正好褪干净；
	 * <b>负数 ＝ 待补回的「缺失速度」</b>（摔倒惩罚：落地当 tick 水平速度 ×0.5 丢掉的那一份），
	 * 每 tick 往实际速度与动量里各补一步，40 tick 后沿直线回到摔倒前的速度。
	 *
	 * <p><b>为什么两边同推</b>（与旧的冲刺衰减同一条理由）：只改实际速度，下一 tick 的
	 * {@code momentum = max(momentum, speed)} 会拿旧的动量把它托回去；只改动量，玩家自己那条
	 * {@code deltaMovement} 不变、速度掉不下来。负账本这边反过来：动量每 tick 会被摩擦（×0.998 与撞墙衰减）
	 * 吃掉一部分，只靠动量补的话速度永远补不满 —— 所以两边各走一步，速度才按 2 秒的斜率平滑变化。
	 *
	 * <p><b>只有正账本才放开速度上限</b>（见 {@link #landingAdjustExtra}）：奖励期间可以临时超过该板的
	 * {@code MAX_SPEED}，随账本褪到 0 自己回到原上限；惩罚是「把丢掉的那一份补回来」，不抬上限。
	 *
	 * <p>只在服务端写（速度权威在服务端），脱板 / 断线 / 换世界由 {@link #forgetPhysics} 清掉。
	 */
	private static final IdMap<Double> LANDING_ADJUST = new IdMap<>();

	/** 实体 id → 落地调整每 tick 走多少（格/tick，带符号）＝ 起账那一刻 {@code 金额 / LANDING_ADJUST_TICKS}，固定不变。 */
	private static final IdMap<Double> LANDING_ADJUST_STEP = new IdMap<>();

	/**
	 * 起一笔<b>落地调整</b>：{@code signedDelta} 是「刚写进速度的那一份调整量」——<b>正 ＝ 多给的</b>
	 * （净落奖励）、<b>负 ＝ 少给的</b>（摔倒惩罚），单位格/tick。
	 *
	 * <p>调用方（{@link SkiAir#applyLanding}）已经在落地当 tick 把 {@code deltaMovement} 改完了
	 * （奖励 ×1.3 / 惩罚 ×0.5），这里只接管<b>之后 2 秒</b>怎么把这份差额线性走完 —— 奖励褪掉、惩罚补回。
	 *
	 * <p><b>上一笔还没走完</b>：同号取绝对值更大的那一笔（同一次落地重复触发不叠成 2 倍），
	 * 异号直接换掉（刚摔完又跳好了一次，旧的惩罚不该抵消新奖励）；两种情况都重新按整段 2 秒摊斜率。
	 */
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

	/**
	 * <b>摔倒结算：把动量压到「摔倒后的速度」，并清掉上一笔落地调整</b>。
	 *
	 * <p>{@link SkiAir#applyLanding} 的摔倒分支把水平速度乘上 {@code CRASH_SPEED_MULTIPLIER}（0.5）之后调这里，
	 * 随后再起一笔<b>负</b>账本（{@link #startLandingAdjust}），让丢掉的那一份在 2 秒内线性补回来。
	 *
	 * <p><b>为什么必须与降速同时做</b>（两处少一处都白改）：
	 * <ul>
	 *   <li><b>只降速不压动量</b> —— {@link #applyMomentum} 每 tick 都先做 {@code momentum = max(momentum, speed)}，
	 *       而 {@code MOMENTUM} 里存的还是摔倒<b>之前</b>的速度，于是下一 tick 就把速度托回原值的 99.8%，
	 *       惩罚只在落地那一 tick 存在；</li>
	 *   <li><b>只压动量不降速</b> —— 玩家自己那条 deltaMovement 还是满速，动量高低根本不影响它
	 *       （{@code applyMomentum} 只在 {@code speed < momentum} 时才插手）。</li>
	 * </ul>
	 *
	 * <p><b>压到「摔倒后的速度」而不是 0</b>：清零会让地心引力 / 小坡 / 玩家的按键都推不动
	 * （动量归零后 {@code applyMomentum} 不托底，雪面摩擦每 tick 还吃掉一大截）；也不是保留 1.0。
	 * 摔倒当 tick 速度是真的降到 50%，之后由<b>负账本</b>在 2 秒内沿直线补回摔倒前的速度
	 * （这一段<b>不是</b>失控：摔倒已不再置失控）。
	 *
	 * <p>同时清 {@link #LANDING_ADJUST} / {@link #LANDING_ADJUST_STEP}：上一笔正账本是「翻好了」的奖励，
	 * 摔倒后不该继续生效（否则刚摔完还带着几秒的额外速度，且 {@code clampToMaxSpeed} 的上限也被放开）。
	 */
	public static void applyCrashMomentum(ServerPlayer player) {
		if (player == null) {
			return;
		}
		Integer id = player.getId();
		// 读的是调用方**已经写完**的新速度（摔倒降速 ×CRASH_SPEED_MULTIPLIER 之后的水平速度）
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

	/**
	 * 这个 id 当前<b>正账本</b>还没褪掉的额外速度（格/tick）；负账本 / 没有账本＝0。
	 *
	 * <p>给速度上限用：{@code clampToMaxSpeed} 与 {@code applyMomentum} 都把上限加这么多，
	 * 所以奖励期间可以短暂超过该板的上限，褪干净后上限自己回到原值；惩罚（负账本）<b>不</b>放开上限。
	 */
	public static double landingAdjustExtra(int entityId) {
		return Math.max(0.0D, LANDING_ADJUST.getOrDefault(entityId, 0.0D));
	}

	/**
	 * 取本 tick 要走的<b>带符号</b>一步（正 ＝ 从速度里扣掉、负 ＝ 往速度里补）；没有账本返回 0。
	 *
	 * <p>量由调用方<b>同时</b>加到动量与实际速度上（见 {@link #applyMomentum}）：只动一边的话，
	 * 正账本会被动量托回去、负账本会被摩擦吃掉 —— 速度都不会按 2 秒的斜率走。
	 */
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

	/**
	 * 低摩擦滑行：维护一份动量，每 tick 按该板的动量衰减（{@link AlpineSkiControl#momentumDecay()} /
	 * {@link SnowboardControl#momentumDecay()}，0.998 ＝ 每 tick 保留 99.8%）缓慢衰减，并保证玩家水平速度不低于它。
	 * 玩家自己（走路/冲刺/右键冲刺）比动量快时完全不插手。
	 */
	private static void applyMomentum(ServerPlayer player) {
		Integer id = player.getId();
		Vec3 motion = player.getDeltaMovement();
		double speed = motion.horizontalDistance();

		// 细雪：动量账本整段停用。托底（下面 momentum = max(momentum, speed) 再按旧动量补速度）
		// 会把原版「陷进细雪、每 tick ×0.9 减速」的效果抵消掉；刹车保持段也不该在细雪里锁 0。
		// 这里的账本直接丢掉，离开细雪后从当前速度重新攒。
		// 判据是 SkiGlide#isInPowderSnow（方块扫描 + 原版标志）：人踩在雪面上时原版标志是 false，
		// 只用它会导致这段旁路永不触发（自锁）。
		if (isInPowderSnow(player)) {
			MOMENTUM.remove(id);
			BRAKE_HOLD.remove(id);
			return;
		}

		// 撞墙累计（两板共用这条物理骨架）：撞一下 +1、不撞清零。
		// 单 tick 就砍半会把「坡面上蹭一下」当成撞墙 —— 起弯时速度被清零一半，整段弯再也回不来。
		// 这里只数不砍，砍不砍看下面连续多少 tick（**门槛只给单板用**，双板撞一下即砍）。
		int hitTicks = SkiGlide.isAgainstWall(player) ? HIT_TICKS.getOrDefault(id, 0) + 1 : 0;
		if (hitTicks > 0) {
			HIT_TICKS.put(id, hitTicks);
		} else {
			HIT_TICKS.remove(id);
		}

		double momentum = MOMENTUM.getOrDefault(id, 0.0D);
		Input keys = player.getLastClientInput();
		boolean board = SnowboardControl.isSnowboard(player);   // true ＝ 单板
		// 「这一 tick 在不在 carve」只算一次：分支里用它挑衰减常数，下面的撞墙减速也用它（见 A-3）。
		// 判据与 applyCarve / guardCarveSpeed 完全同源（SnowboardControl.isCarving），不在这里另写一份。
		boolean carving = board && SnowboardControl.isCarving(id, keys, speed);
		// 动量先托住当前速度：两条分支原本各写一次这一句，提到分派之前（早退路径不读它，等价）
		momentum = Math.max(momentum, speed);
		// 落地调整：这一 tick 从「动量」与「实际速度」里同时走一步 —— 正账本褪掉额外速度、负账本补回缺失速度。
		// 只动一边不行：只动速度会被下一 tick 的动量托回去（正账本）或被摩擦吃掉（负账本），
		// 只动量则玩家自己那条 deltaMovement 不变。两边同推，速度才按 LANDING_ADJUST_TICKS 的斜率平滑走。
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
			return;                                             // 刹车那一 tick 已在分支里结算并返回
		}
		// 分支里刚写过速度大小（落地调整账本）—— 重读一次，别拿陈旧值往下走
		motion = player.getDeltaMovement();
		speed = motion.horizontalDistance();

		// 撞墙减速（两条分支各一份口径，别共用门槛）：
		//   单板 —— 只有**连续**顶住墙（≥ MOMENTUM_HIT_TICKS_BEFORE_DECAY tick）才砍，
		//           坡面上偶尔一次 horizontalCollision 不该被当成撞墙砍半，否则整段弯的速度回不来；
		//           **正在 carve 时一律不砍（A-3）**：见下面那段注释；
		//   双板 —— 撞一下即砍（与 0bbc10c 相同：horizontalCollision 为真就乘 MOMENTUM_DECAY_ON_HIT）。
		boolean hitDecay = SkiGlide.isAgainstWall(player)
				&& (!board || (!carving && hitTicks >= MOMENTUM_HIT_TICKS_BEFORE_DECAY));
		// A-3：单板 carve 期间整段豁免这次砍半（门槛 3 tick 与非 carve 的贴墙硬滑都保留）。
		// ①「撞墙」在弯里是 carve 自己造出来的：每 tick 16° 把速度扫过方块面，弧的上坡半段速度指向坡面，
		//    连续 3 tick horizontalCollision 是转弯的常态，不是「顶着墙硬滑」；
		// ②砍了也回不来：momentum *= 0.5 之后，下一 tick 的 `momentum = max(momentum, speed)` 拿的是
		//    **摩擦后**的速度（雪面 0.546×入场），所以动量永远爬不回入场速度 —— 整段弯里每次撞墙都停在
		//    0.30，一自由就跳回 0.55（0.30 ↔ 0.55 的阶跌就是这么来的），要到出弯才彻底恢复。
		momentum *= hitDecay ? MOMENTUM_DECAY_ON_HIT : decay;
		// 速度上限（按板）；正账本期间临时放开这一份额外速度，随它褪到 0 自己回到原上限（负账本不放开）
		momentum = Math.min(momentum, GlideSteering.maxGlideSpeed(player) + landingAdjustExtra(id));

		if (momentum < MOMENTUM_MIN) {
			MOMENTUM.remove(id);
			return;
		}
		MOMENTUM.put(id, momentum);

		if (speed >= momentum) {
			return;   // 玩家自己滑得更快，不插手
		}
		if (Math.abs(momentum - speed) <= 1.0E-4D) {
			return;   // 托底量与当前速度只差一个容差内的小量：不写 setDeltaMovement、不置 hurtMarked，
			          // 免得为一丁点大小变化多发一份整份速度包
		}
		// 托底只管**大小**，不管方向：方向取玩家当前的水平速度方向，不拿 steerDirection 当首选。
		// 原因：双端各跑一遍 tick 时，服务端这份写速度会整包覆盖客户端 END_CLIENT_TICK 刚回正的方向，
		// 平地落地后方向就被冻住；转向本来就由 GlideSteering.steer 单独负责，这里沿原方向把速度补长即可。
		// 只有水平速度几乎为 0（没法定向）时才退回 steerDirection；两者都拿不到就与改前一样直接放弃。
		Vec3 direction = motion.horizontalDistanceSqr() > 1.0E-6D
				? new Vec3(motion.x, 0.0D, motion.z).normalize()
				: steerDirection(player);
		if (direction == null) {
			return;
		}
		player.setDeltaMovement(direction.x * momentum, motion.y, direction.z * momentum);
		player.hurtMarked = true;
	}

	/**
	 * 单板分支：压刃 / 换刃 / 刹车，返回本 tick 的动量衰减；已经结算并返回时为 {@code null}。
	 *
	 * @param carving 这一 tick 在不在 carve（调用方 {@link #applyMomentum} 已经算过，撞墙减速也要用同一个值 ——
	 *                见那里的 A-3；这里不再重复调 {@link SnowboardControl#isCarving}，两处判定必须逐位一致）
	 */
	private static Double applyMomentumSnowboard(ServerPlayer player, Integer id, Vec3 motion, double speed,
				double momentum, Input keys, boolean carving) {
		// ——— 单板 ———
		double side = SnowboardControl.sideSign(keys);
		// 正在转向（压着刃）时，反向侧压是「换刃转向」而不是刹车 ——
		// 走刹车分支（不托底、动量被对齐成当前速度）的话，起弯那一下速度会被原版摩擦＋反向输入吃掉一大截
		// （实测 0.5 → 0.165，占 67%），而且动量被清掉后整段弯都回不到原来的速度。
		if (side != 0.0D && !carving) {
			// 分“同向 / 反向”两种按法：
			//   反向（向左滑时按 D / 向右滑时按 A）＝刹车 —— 每 tick ×SnowboardControl#brakeDecay()
			//   （满速 0.55 走 20 tick ＝ 1.0 s，与双板同口径）；基准取**动量账本**而不是本 tick 读到的
			//   speed —— travel 已把 speed 乘过方块摩擦 0.546，用它当基准会退化成乘性衰减
			//   （旧实现就是这样：撤掉托底、让摩擦当刹车片，满速 0.27 s 就停，且不可调）。
			//   同向（顺着滑行方向按）＝不与玩家作对，让动量**托住**已有速度 ——
			//   否则下落加速攒出来的速度每 tick 被地面摩擦（约 ×0.55）吃掉，滑多长都只剩原版横向移动的基础速度
			//   （症状就是：一直按住 A / D 下坡，速度叠加触发不了，一直是基础速度滑动）。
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
		// 转向期间用专门的（更小的）摩擦：转弯不该比直行还涩
		return carving ? SnowboardControl.carveMomentumDecay() : SnowboardControl.momentumDecay();
	}

	/**
	 * 双板分支：刹车（按下即线性减速、到 0 短暂保持）/ 落地对齐，返回本 tick 的动量衰减；
	 * 刹车或保持段的这一 tick 已经结算时为 {@code null}。
	 */
	private static Double applyMomentumSkis(ServerPlayer player, Integer id, Vec3 motion, double speed,
			double momentum, Input keys) {
		// ——— 双板 ———
		// ——— 保持段：刹到 0 之后锁 0 一小会儿（「稍微停一下」）———
		// 期间即使还按着 S / W 也不往后走：否则刹到 0 的下一 tick 按键立刻被当成「往反方向起步」，
		// 体感就是「一减就瞬间到 0、然后直接开始后退」。剩余 tick 归零之后才放行（那时才允许反向起滑）。
		Integer hold = BRAKE_HOLD.get(id);
		if (hold != null) {
			player.setDeltaMovement(0.0D, motion.y, 0.0D);   // 水平锁 0：期间按键不产生任何水平位移
			player.hurtMarked = true;
			MOMENTUM.remove(id);
			if (hold <= 1) {
				BRAKE_HOLD.remove(id);
			} else {
				BRAKE_HOLD.put(id, hold - 1);
			}
			return null;
		}
		// ——— 刹车：双向共用一份判据（正向按 S / 反脚按 W），按下即接管 ———
		// 判据是 AlpineSkiControl.isBrakingInput（点积 0.05 口径）：只要速度还沿这一侧走就刹，
		// 没有旧写法「点积不到 0.3 就完全不减速」的空档 —— 那是用户实测的「按住 S 前一段不减速」。
		boolean braking = AlpineSkiControl.isBrakingInput(player, keys);
		if (braking) {
			// 按比例减速（每 tick ×BRAKE_DECAY），方向**不翻**（只按比例缩），y 分量不动。
			// 基准取 max(动量账本, 本 tick 速度)：speed 已乘过一次摩擦，单用它会让服务端这份比客户端快一倍。
			// <b>客户端另有一份同数值的刹车</b>（{@code AlpineSkiControl#applyBrake}，本机玩家、
			// {@code LocalPlayer#aiStep} HEAD）：26.2 是客户端权威，这一份是给其他玩家看 + 管动量账本的，
			// 光靠它压不住本机速度。两边数值一律取 AlpineSkiControl 的 getter，不许在这里写字面量。
			double braked = Math.max(speed, momentum) * AlpineSkiControl.brakeDecay();
			if (speed > 1.0E-6D) {
				double keep = braked / speed;
				player.setDeltaMovement(motion.x * keep, motion.y, motion.z * keep);
				player.hurtMarked = true;
			}
			// 动量跟着刹车后的速度走（不再 max(momentum, speed) 托回）：刹车必须把「下落加速攒下的那一截」也吃掉，
			// 否则刹到近 0 后动量托底又会按旧动量把速度写回来（卡在原地、松手就走）。
			// 于是松手时 momentum ≈ 当前 speed，下面「speed < momentum 才托底」那条不会把速度抬高。
			if (braked <= AlpineSkiControl.brakeStopSpeed()) {
				// 归零（含 braked 已小于停下门槛的截断）：水平速度直接写 0，并进入保持段锁 0 一小会
				player.setDeltaMovement(0.0D, motion.y, 0.0D);
				player.hurtMarked = true;
				MOMENTUM.remove(id);
				BRAKE_HOLD.put(id, AlpineSkiControl.brakeHoldTicks());
			} else {
				MOMENTUM.put(id, braked);
			}
			return null;   // 刹车这一 tick 不走下面「朝视角方向重写速度」那套（否则就又拨方向了）
		}
		// ——— 贴地对齐不在这里：它挪到 tickPlayer 末尾（整 tick 最后一个写速度的位置），
		// 这样下面 momentum 托底 / steer 写的方向不会把刚掰过去的角度又覆盖掉。
		// 没按反向键（或已停下 / 在倒滑的另一侧）时才走常规托底：动量原样托住速度。
		return AlpineSkiControl.momentumDecay();
	}

	/**
	 * 单板 carve：前倾（W）＋ 横移（A / D）→ 身体朝向朝那一侧持续转（{@link SnowboardControl#applyCarve}），
	 * 同时沿身体前方补一点前冲力 —— 与横移合成“右前方 / 左前方”，一直按着就是在雪地上画圈。
	 */
	private static void carve(ServerPlayer player) {
		// 注意：腾空时也允许「转」——但只转身体 / 模型（BODY_YAW 照常推进），速度方向一点不动，
		// 落地后由 alignCarveHeading 朝板轴追（与双板同一条口径：空中改速度方向会把人拽偏）。
		Input input = player.getLastClientInput();
		double speed = player.getDeltaMovement().horizontalDistance();
		if (SnowboardControl.applyCarve(player, input, speed) == 0.0F) {
			return;
		}
		// W / S 只转向、不加力；转向过程中把已有的速度用动量托住（不然摩擦会把它吃掉）
		MOMENTUM.merge(player.getId(), player.getDeltaMovement().horizontalDistance(), Math::max);
		clampToMaxSpeed(player);
		player.hurtMarked = true;
	}

	/**
	 * 雪面上的推进（只认雪；冰面按普通地面处理）：正在移动就沿移动方向补一点。
	 * 判据是 {@link #isOnSnow(Entity)} —— 读本 tick 那次扫描的雪面距离，不另查方块。
	 */
	private static void glidePush(ServerPlayer player) {
		if (SnowboardControl.isSnowboard(player) || !isOnSnow(player)) {
			return;   // 单板不做雪面推进：那是“没人碰它自己往前”的来源之一
		}
		Vec3 motion = player.getDeltaMovement();
		if (motion.horizontalDistanceSqr() > MIN_MOTION_SQR) {
			Vec3 direction = new Vec3(motion.x, 0.0D, motion.z).normalize();
			player.addDeltaMovement(direction.scale(GLIDE_PUSH));
			player.hurtMarked = true;
		}
	}

	/**
	 * 下落加速的方向。
	 *
	 * <p><b>单板：只沿当前水平速度方向</b>（{@code horizontal.normalize()}）—— <b>不投影到身体横轴、不跟随身体朝向</b>，
	 * 所以空中转完身，这份加速只会把已有速度往长了加，不会把速度方向拽到新朝向。
	 * 只有几乎没速度（{@code ≤ MIN_MOTION_SQR}）时才按 A / D 的侧向给（{@link SnowboardControl#sideSign}），
	 * 没速度也没按 A / D → 不给（返回 {@code null}）。
	 *
	 * <p><b>双板</b>：有横向速度就沿当前移动方向；几乎没速度（{@code ≤ MIN_MOTION_SQR}）时才定方向 ——
	 * 先问 {@link GlideSteering#desiredDirection(ServerPlayer)}（W → 身体前方；静止按 S → 身体<b>后方</b>；
	 * 只按 A / D → 身体前方；什么都没按 / 拿不到输入 → {@code null}），**它非 null 就用它**；
	 * 只有它返回 {@code null}（没按键）才退回<b>视角水平方向</b>（旧行为，不变成「不加力」）。
	 *
	 * <p><b>为什么不能直接读视角</b>：双板静止按 S 起步时，人会朝<b>身体后方</b>倒滑，而视角仍朝前 ——
	 * 旧写法把下落加速沿视角（正前方）推，速度方向与人的实际移动方向相反（用户实测）。
	 * {@code desiredDirection} 里已经封装了「S 且已经在往前滑 → 刹车不拨方向」与单板 / 空中的例外，
	 * 不要在这里再抄一份按键判据。
	 *
	 * <p>这个兜底<b>只在「起步初期、几乎没速度」的几个 tick 生效</b>：一旦有了水平速度，
	 * 上面那条就沿<b>当前速度方向</b>推（不会把已有速度拽到新朝向）。
	 */
	private static Vec3 descentDirection(ServerPlayer player) {
		Vec3 motion = player.getDeltaMovement();
		Vec3 horizontal = new Vec3(motion.x, 0.0D, motion.z);

		if (SnowboardControl.isSnowboard(player)) {
			if (horizontal.lengthSqr() > MIN_MOTION_SQR) {
				return horizontal.normalize();        // 沿当前速度方向：不投影到身体横轴、不跟随朝向
			}
			double side = SnowboardControl.sideSign(player.getLastClientInput());
			return side == 0.0D ? null : SnowboardControl.sideLocked(player.getId(), player.getYRot(), side, false);
		}

		if (horizontal.lengthSqr() > MIN_MOTION_SQR) {
			return horizontal.normalize();   // 已有水平速度：沿当前速度（不跟随视角 / 朝向）
		}
		// 起步初期（几乎没速度）才定方向：优先按键方向（S → 身体后方），没按键才退回视角水平方向。
		Vec3 desired = GlideSteering.desiredDirection(player);
		if (desired != null) {
			return desired;
		}
		return steerDirection(player);   // 无输入：退回旧行为（视角水平方向），仍是「给力」而不是「不给」
	}

	/** 加速方向：在滑行方向的基础上按玩家按键转向（两块板在空中都锁死方向）；单板可能返回 null＝不给加速。 */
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
			// 单板：**不在这里改方向** —— 没有速度就返回 null（不加力），有速度就走上面的“沿当前方向”。
			// 这样 A / D 和 W / S 的“方向变化”是同一套机制：都靠 carve 的每 tick 旋转，
			// 而不是按 A / D 时把速度一下子拨到侧向、按 W / S 时却慢慢转 —— 两种键位的转向手感必须一致。
			return null;
		}
		Vec3 look = player.getLookAngle();
		Vec3 horizontal = new Vec3(look.x, 0.0D, look.z);
		return horizontal.length() > 0.01D ? horizontal.normalize() : new Vec3(0.0D, 0.0D, 1.0D);
	}

	/**
	 * <b>「在细雪里」的唯一判据</b>（原版标志 + 方块扫描，两者取或）。
	 *
	 * <p>为什么不能只读 {@code entity.isInPowderSnow}：那个标志只在「身体与细雪方块重叠」时为真
	 * （{@code PowderSnowBlock#entityInside} 走 {@code InsideBlockEffectType.FREEZE}）。人站在雪面上
	 * （脚底正好在方块顶面、包围盒只擦边）时它是 <b>false</b>，而滑行代码恰恰在这个状态下不停写速度 /
	 * 置 {@code hurtMarked}，于是「用 isInPowderSnow 当旁路条件」会自锁：永远不触发。
	 *
	 * <p>本判据按<b>包围盒</b>扫 {@link Blocks#POWDER_SNOW}：水平取包围盒覆盖的格、竖直取
	 * {@code floor(脚底) − 1 … floor(头顶)}（脚底那格、脚下一格、脚上一格 + 身体高度都在内）。
	 * 所以「脚底正踩在细雪方块顶面」也算在细雪里。只认 {@code minecraft:powder_snow} 方块，
	 * 普通雪块 / 雪层 / 石面一律不算 —— 滑行手感不受影响。
	 *
	 * <p>结果按实体 id 缓存一 tick（{@link #POWDER_SNOW}），同一 tick 的多个消费方读同一份。
	 */
	public static boolean isInPowderSnow(Entity entity) {
		Level level = entity.level();
		long gameTime = level.getGameTime();
		boolean clientSide = level.isClientSide();
		CachedPowder cached = POWDER_SNOW.get(entity.getId());
		if (cached != null && cached.clientSide() == clientSide && cached.gameTime() == gameTime
				&& cached.level() == level) {
			return cached.inPowderSnow();
		}
		boolean inPowderSnow = computeInPowderSnow(level, entity);
		POWDER_SNOW.put(entity.getId(), new CachedPowder(gameTime, clientSide, level, inPowderSnow));
		return inPowderSnow;
	}

	/** {@link #isInPowderSnow} 的本体：原版标志优先，否则按包围盒扫方块。 */
	private static boolean computeInPowderSnow(Level level, Entity entity) {
		if (entity.isInPowderSnow) {
			return true;   // 原版已经判成「身体在细雪内」：直接用，不再扫
		}
		AABB box = entity.getBoundingBox();
		int minX = Mth.floor(box.minX);
		int maxX = Mth.floor(box.maxX);
		int minZ = Mth.floor(box.minZ);
		int maxZ = Mth.floor(box.maxZ);
		// 脚底那格再往下多扫一格：脚底正好贴在方块顶面时 floor(脚底) 已经是上面那格了
		int minY = Mth.floor(box.minY) - 1;
		int maxY = Mth.floor(box.maxY);
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int x = minX; x <= maxX; x++) {
			for (int y = minY; y <= maxY; y++) {
				for (int z = minZ; z <= maxZ; z++) {
					if (level.getBlockState(cursor.set(x, y, z)).is(Blocks.POWDER_SNOW)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/**
	 * <b>脚底踩在雪面上</b>（雪面推进 {@link #glidePush} 与落地闷响
	 * {@code client/GlideAudioGate#isBoardedOnSnow} 共用这一条）：只认雪（{@link BlockTags#SNOW}，
	 * 冰按普通地面处理 —— 没有雪面推进 / 免摔伤 / 滑行音 / 扬雪）。
	 *
	 * <p><b>读的是扫描结果，不再每 tick 多查几次方块</b>：取 {@link #scanGround}(entity) 的
	 * {@link GroundScan#snowGap()}，脚底到<b>雪面上表面</b> ≤ {@link #SNOW_TOUCH_GAP}（0.05 格）即为真
	 * （轻微陷进雪层也算 —— 差值是负的，同样落在这条门槛里）。与扬雪 / 滑行音 / 落地对齐读<b>同一份扫描</b>
	 * （同一 tick 内只扫一次，结果在 {@link #GROUND_SCAN} 里复用），所以「脚在不在雪上」与
	 * 「离雪面多近」现在是同一个测量出来的两个阈值，不会再出现一处说踩在雪上、另一处说离地很远。
	 */
	public static boolean isOnSnow(Entity entity) {
		// 细雪不算「滑在雪面上」：贴着细雪那 0.9 格高的外形量出来的「雪面距离」不能当踩雪，
		// 否则穿板站在细雪里还会吃到雪面推进 / 落地判定（原版在细雪里是陷进去、被减速）。
		if (isInPowderSnow(entity)) {
			return false;
		}
		return scanGround(entity).snowGap() <= SNOW_TOUCH_GAP;
	}

	/**
	 * <b>落地用的雪面判定（比 {@link #isOnSnow} 宽）</b>：雪层只有 0.125 格高，落点很容易跨在
	 * 雪层与它下面的石头上 —— 所以把脚底所在格、上一格、下两格都看一遍，任一是雪就算砸在雪面上。
	 * <b>只认雪</b>：冰面按普通地面处理（没有雪面推进 / 免摔伤 / 滑行音 / 扬雪）。
	 */
	public static boolean isSnowLanding(Level level, BlockPos standing) {
		return isSnowAt(level, standing)
				|| isSnowAt(level, standing.above())
				|| isSnowAt(level, standing.below())
				|| isSnowAt(level, standing.below(2));
	}

	private static boolean isSnowAt(Level level, BlockPos pos) {
		return level.getBlockState(pos).is(BlockTags.SNOW);
	}

	/**
	 * <b>「离地多近」的唯一测量</b>：一次扫描返回三个值（{@link GroundScan}），
	 * <b>落地对齐 / 滑行音 / 扬雪三个消费方共用这一次扫描</b>，不再各跑一套（射线 / 射线 + 兜底 / 方块扫描）。
	 *
	 * <p>口径：中心列 + {@link #SCAN_RADIUS} 圈 3×3 邻列，每列从脚底那一格往下扫 {@link #SCAN_DEPTH} 格
	 * （{@code SCAN_DEPTH + 1} 行 —— 脚底那一行也算），
	 * 每格取 {@code getShape(...).max(Direction.Axis.Y)} 当上表面，距离 = {@code 脚底 y − 上表面}。
	 * <b>只用方块形状、不用碰撞箱</b>（薄雪层没有可打的碰撞面，射线会穿过去；
	 * 碰撞盒也不等于「上表面」）。顶面高过脚底超过 {@link #EMBED_TOLERANCE} 的格子不算地面
	 * （头顶 / 身边的方块不是「脚下」）。取<b>最高的</b>候选 ⇒ 同一个 {@code gap} 既是「最近」也是「最高」。
	 *
	 * <p><b>每 tick 只扫一次</b>：结果连同 {@code gameTime} / 端 / level 记进 {@link #GROUND_SCAN}，
	 * 同一 tick 里再来问直接返回缓存（见那张表的注释）。三个数值绑定的是<b>扫描那一刻</b>的脚底 y ——
	 * 同一 tick 内实体还会再挪一点，但三个消费方拿到同一个数正是要的效果（口径一致，
	 * 不会出现「扬雪说贴着、对齐说离地」）。
	 *
	 * <p>服务端与客户端都能调（{@code Level#getBlockState} / {@code BlockState#getShape} 两边都有）——
	 * 对齐两端各跑一遍，滑行音与扬雪只在客户端。
	 */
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

	/**
	 * {@link #scanGround} 的<b>允许陈旧</b>版本：缓存条目离当前 tick 不超过 {@code maxAgeTicks}
	 * 就直接返回它（不重扫）。
	 *
	 * <p><b>只给扬雪用</b>（{@code client/SnowSpray} 改成了每 2 tick 扫一次：偶数 tick 正常扫，
	 * 奇数 tick 读上一 tick 的结果）。粒子密度 / 数量 / 寿命一点没改 —— 降的只是<b>扫描频率</b>，
	 * 不是发射频率：1 tick 的陈旧在画面上看不出来（脚底与雪面 1 tick 挪不出视野）。
	 *
	 * <p><b>对齐 / 滑行音不许走这条</b>：它们的判据（能不能改速度方向、还有没有切雪声）必须当 tick 成立，
	 * 所以那两个继续调 {@link #scanGround}（同 tick 有缓存就命中，没有就真扫）。
	 *
	 * <p>命中条件与 {@link #scanGround} 相同（同一个 {@code Level}、同一端），只是 {@code gameTime}
	 * 放宽成 {@code [当前 − maxAgeTicks, 当前]}；没有可用缓存时<b>照常扫一次</b>并把结果写进缓存
	 * （返回的永远是一个值，不会因为「太旧」而漏掉雪面）。
	 */
	public static GroundScan scanGroundStale(Entity entity, int maxAgeTicks) {
		Level level = entity.level();
		long gameTime = level.getGameTime();
		boolean clientSide = level.isClientSide();
		CachedScan cached = GROUND_SCAN.get(entity.getId());
		if (cached != null && cached.clientSide() == clientSide && cached.level() == level) {
			long age = gameTime - cached.gameTime();
			if (age >= 0L && age <= maxAgeTicks) {
				return cached.scan();   // 陈旧但可接受（扬雪专用）
			}
		}
		return scanGround(entity);   // 没有可用缓存：照常扫一次（同时写回当前 tick 的缓存）
	}

	/** {@link #scanGround} 的本体：扫一圈列（中心 + 3×3）、每列往下 {@link #SCAN_DEPTH} 格。 */
	private static GroundScan computeGroundScan(Level level, Entity entity) {
		double feet = entity.position().y;
		BlockPos base = entity.blockPosition();
		// 三个整数坐标先取出来：base 可能是实体复用的内部实例，不留引用到循环里
		int bx = base.getX();
		int by = base.getY();
		int bz = base.getZ();
		double terrainGap = Double.MAX_VALUE;
		double snowGap = Double.MAX_VALUE;
		double snowSurfaceY = Double.NaN;
		// 一个可变坐标扫完整个 tick（避免每格 new 一个 BlockPos）；每次 set 完立刻读，不交给任何会留存它的地方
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
						continue;   // 顶面高过脚底太多（头顶的雪 / 身边的方块）：不是「脚下的地面」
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

	/**
	 * <b>这一 tick 能不能改水平速度方向</b>（两块板共用的<b>唯一</b>贴地判定）：
	 * 单板的 {@link SnowboardControl#isSpeedAlignable} 与双板的 {@link AlpineSkiControl#shouldAlignOnGround}
	 * 都直接委托这里，<b>不要另写第二份</b>。
	 *
	 * <p>判据（按顺序）：
	 * <ol>
	 *   <li>{@code entity.isInPowderSnow} → <b>不能</b>（细雪里按原版：陷进去、被减速，不做任何贴地对齐）；</li>
	 *   <li>{@code entity.onGround()} → <b>能</b>（正常贴地滑行）；</li>
	 *   <li>否则：{@link GroundScan#terrainGap()}（{@link #scanGround} 量出来的<b>任意地表</b>距离，
	 *       中心列 + 3×3 邻列里最高的那个顶面）≤ {@link SnowboardControl#NEAR_GROUND_RANGE}（现 1.5 格）
	 *       <b>且</b> {@code entity.getDeltaMovement().y ≤ 0}（下落或平飞）→ <b>能</b>；</li>
	 *   <li>其余 → <b>不能</b>。</li>
	 * </ol>
	 *
	 * <p>第 2 条的 {@link SnowboardControl#NEAR_GROUND_RANGE}（现 1.5 格）容差兜的是<b>坡面 {@code onGround} 抖动</b>
	 * （滑下坡时实体 tick 先位移再落地，
	 * 斜面上下坠那一 tick 就没踩着方块）；{@code vy ≤ 0} 把起跳 / 上升段挡在外面 —— 两板同一口径。
	 *
	 * <p><b>不认材质</b>：量的是{@linkplain GroundScan#terrainGap() 任意非空气方块}的上表面，
	 * 雪线以下的石坡 / 泥土坡一样能回正（只认雪会把它们全判成空中）。
	 * 与滑行音 / 扬雪的区别只在<b>阈值</b>与<b>要不要只认雪</b>，测量本身是同一份数据。
	 */
	public static boolean isNearGroundForSpeed(Entity entity) {
		// 细雪：整段让位给原版 —— 细雪里没有「贴地滑行」，那层雪面不是地面。
		// 这里一票否决，单板 alignCarveHeading / applyCarve 与双板 canAlignOnGround 全部跟着失效
		// （它们只认这一个判据，不另写第二份），连 NEAR_GROUND_RANGE 那条 1.5 格容差也一并绕开。
		if (isInPowderSnow(entity)) {
			return false;
		}
		if (entity.onGround()) {
			return true;
		}
		return entity.getDeltaMovement().y <= 0.0D
				&& scanGround(entity).terrainGap() <= SnowboardControl.NEAR_GROUND_RANGE;
	}

	/**
	 * <b>这个玩家是不是还在「刹到 0 后的保持段」里</b>（{@link #BRAKE_HOLD} 还有剩余 tick）。
	 *
	 * <p>{@link GlideSteering#desiredDirection} 用它：保持段里<b>不拨方向</b>（水平速度被锁 0，
	 * 拨了也没用，反而会在保持段结束那一 tick 把速度直接甩到反方向）。刹车本身由
	 * {@link AlpineSkiControl#isBrakingInput} 判，两者取并集就是「这一 tick 不要 steer」。
	 */
	public static boolean isHoldingBrake(int id) {
		return BRAKE_HOLD.get(id) != null;
	}

	/**
	 * <b>「这一 tick 顶着墙」的唯一判据</b>：两块板所有「顶墙那一 tick 别干活」的判断都走这里，
	 * 不要再各自读 {@code entity.horizontalCollision}。
	 *
	 * <p><b>为什么顶墙 tick 要区别对待</b>：{@code Entity#move} 对碰撞方向做<b>逐轴裁剪</b> ——
	 * 这一 tick 刚掰过去（或刚跟着身体转过去）的那点转角会在同一个 tick 的 {@code move()} 里被整个削掉，
	 * 位移一点没变，却把「板轴 / 身体前方 vs 实际位移」的夹角白白拉开一次（法线垂直于板轴时最坏 90°：
	 * 沿轴分量被清掉、只剩垂直分量）。更糟的是它还会打断 {@link #HIT_TICKS} 的连续撞墙计数
	 * （方向被掰歪后下一 tick 不再撞同一条法线），{@code MOMENTUM_HIT_TICKS_BEFORE_DECAY} 3 tick 的门槛
	 * 永远攒不满，顶墙该收的减速一项也收不到。所以：<b>回正、carve 的速度旋转在顶墙 tick 都跳过</b>，
	 * 离开墙那一 tick 再按正常步长收。
	 *
	 * <p>反过来，撞墙 tick 该<b>补速</b>（{@code SnowboardControl.guardCarveSpeed}）：补速是沿裁剪后剩下的
	 * 方向等比缩放，不会把人往墙里推；撞墙 tick 的补速封顶也读这同一个谓词。
	 */
	public static boolean isAgainstWall(Entity entity) {
		return entity.horizontalCollision;
	}

	/**
	 * <b>把水平速度方向朝目标角掰一步</b>（两块板共用的<b>唯一</b>旋转核心）：
	 * 残差用 {@link Mth#wrapDegrees} 取最短角差、夹到 ±{@code maxStepDegrees}、再<b>绕 Y 旋转</b>水平分量
	 * （大小与 {@code y} 都不动），写回 {@code setDeltaMovement} 并置 {@code hurtMarked = true}
	 * （服务端不置会被客户端的移动预测抹掉；客户端不置则服务端不知道速度变了）。
	 *
	 * <p><b>它只做数学，不管「该不该掰」</b>：贴地 / {@code vy} / 按 S / 失控 / 顶墙这些判据留在各自板那边
	 * （单板 {@code SnowboardControl#alignCarveHeading}，双板 {@code AlpineSkiControl#canAlignOnGround}），
	 * 目标角与步长也各算各的 —— 单板的目标是<b>板轴</b>、步长 {@code min(45, max(5.0, |本 tick 身体转角|))}；
	 * 双板的目标是<b>身体轴线取近侧</b>、步长 {@code min(45, max(5.0, |本 tick 身体转角|))}。这里只保证三件事逐位一致：旋转公式、死区、写回方式。
	 *
	 * <p><b>死区</b>（{@link #ALIGN_DEAD_ZONE_DEGREES} 0.05°）：角差在死区内就当已经对上 ——
	 * 不写、不发包（既防抖，也防每 tick 多发一份同步包）。<b>两块板共用这一个死区</b>：双板以前没有死区，
	 * 合并后多了一条 0.05° 的门槛，效果是「基本对齐时不再每 tick 写一次速度」，实测不可见。
	 *
	 * <p><b>角度口径</b>：{@code targetDegrees} 用 {@code toDegrees(atan2(z, x))} 那套（单板的板轴就是按它算的）；
	 * 双板的 {@code BODY_YAW} 是 {@code atan2(−x, z)} 口径，两者差恒定 90°，由调用方加 90° 换算过来 ——
	 * 旋转本身两边公式相同（yaw 增大 ＝ 向右转 ＝ {@code x·cos − z·sin / z·cos + x·sin}）。
	 *
	 * @param targetDegrees 目标方向角（度，{@code atan2(z, x)} 口径）
	 * @param maxStepDegrees 本 tick 最多转多少度（正数；调用方的上限，两块板都是 45°）
	 * @return 这一 tick 有没有真的改过速度（死区 / 没速度 / 步长为 0 时为 {@code false}）
	 */
	public static boolean rotateHorizontalToward(Entity entity, float targetDegrees, float maxStepDegrees) {
		Vec3 motion = entity.getDeltaMovement();
		if (motion.x * motion.x + motion.z * motion.z < 1.0E-6D) {
			return false;   // 没有水平速度：没有方向可掰（与旧的 rotateVelocity 同一条门槛）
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

	private static void forgetPhysics(int id) {
		LAST_Y.remove(id);
		// 上一次扫描（含 gameTime / level）也一起丢：脱板 / 断线 / 换世界之后，旧结果既没用也可能对不上新 level
		GROUND_SCAN.remove(id);
		// 细雪检测同理：换维度 / 换世界之后不能拿旧结果
		POWDER_SNOW.remove(id);
		DESCEND_ACCUM.remove(id);
		MOMENTUM.remove(id);
		HIT_TICKS.remove(id);
		// 刹车后的保持段也算物理增量：脱板 / 断线之后不能再锁着「停一下」
		BRAKE_HOLD.remove(id);
		// 落地调整（奖励 / 惩罚账本）也要一起丢：脱板 / 断线之后不能再拿着上一段的速度
		LANDING_ADJUST.remove(id);
		LANDING_ADJUST_STEP.remove(id);
	}

	/**
	 * 这个 id 的一切（物理动量 ＋「进入穿板前的属性原值」）都丢掉：<b>断线</b>时调。
	 *
	 * <p>为什么属性原值也要丢：id 会被新玩家复用，陈旧的原值会在「新玩家脱板」那一 tick 被写回属性，
	 * 把一个莫名其妙的数种到他身上（真正的原值早就跟着旧实体消失了）。
	 */
	private static void forgetPlayer(int id) {
		forgetPhysics(id);
		PRE_STEP_HEIGHT.remove(id);
		POWDER_STEP_HEIGHT.remove(id);
		PRE_GRAVITY.remove(id);
		APPLIED_GRAVITY.remove(id);
	}
}
