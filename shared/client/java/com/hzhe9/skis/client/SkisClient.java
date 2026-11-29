package com.hzhe9.skis.client;

import com.hzhe9.skis.SkisMod;
import com.hzhe9.skis.SkiAir;
import com.hzhe9.skis.SkiFlip;
import com.hzhe9.skis.SnowboardAxis;
import com.hzhe9.skis.SkiGlide;

import com.hzhe9.skis.AlpineSkiControl;
import com.hzhe9.skis.SnowboardControl;
import com.hzhe9.skis.config.SkisConfig;
import com.hzhe9.skis.SwingHooks;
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
	/**
	 * 上一次 tick 见到的 {@link ClientLevel}（换世界 / 换维度 / 断线重连都会换实例）。
	 *
	 * <p>这就是「换世界清理点」的触发方式：这里没有可靠的单次事件覆盖维度切换
	 * （{@code ClientPlayConnectionEvents.JOIN} 只在连上服务器时发），所以每 tick 比一次实例，
	 * 变了就把所有「按 entity id 记」的客户端状态整表丢掉（见 {@link #resetWorldState()}）。
	 */
	private static ClientLevel trackedLevel;

	/**
	 * 客户端入口里调一次：装与加载器无关的两样东西（摆臂钩子、First Person Model 兼容）。
	 * 事件接线（tick / 连服 / 模型层 / 脚部外观）在各加载器的客户端模块里。
	 */
	public static void initClient() {
		// 物品那边右键时通过这个钩子让客户端播放一次摆臂
		SwingHooks.setListener(player -> SkiState.triggerSwing(player.getId()));

		// First Person Model（若装了）：空翻期间关掉它的第一人称身体 ——
		// 它把玩家实体按「世界坐标」搬一个 offset，而我们绕腰翻，翻到 ≈90° 时身体会被搬进镜头。
		// 反射探测、对方不在时零影响（见 FirstPersonModelCompat 的 javadoc）。
		FirstPersonModelCompat.install();
	}

	/**
	 * 连上服务器 / 单机开世界：最早的确定时点，先把上一份世界的残留丢掉
	 * （那一刻 client.level 可能还是 null，所以同一个方法还挂在每 tick 的 level 实例比对上）。
	 */
	public static void onClientJoin(Minecraft client) {
		trackedLevel = client.level;
		resetWorldState();
	}

	/**
	 * 两块板的「外观装配单」：物品 → 模型层 / 基础贴图 / 模型工厂 / 物品模型前缀 / 脚上贴图前缀。
	 *
	 * <p>装配本身（模型层登记、脚部外观渲染器注册）是加载器相关的：Fabric 用
	 * {@code ModelLayerRegistry} + {@code ArmorRenderer}，NeoForge 用
	 * {@code EntityRenderersEvent.RegisterLayerDefinitions} + {@code IClientItemExtensions}。
	 * 这里只给数据，省得两边各写一份「哪块板用哪个模型、哪张贴图」。
	 */
	public record BoardSpec(Item item, ModelLayerLocation layer, Identifier texture,
			java.util.function.Supplier<LayerDefinition> layerDefinition,
			Function<ModelPart, BoardModel> modelFactory, String itemModelPrefix, String textureBase) {
	}

	/** 两块板的装配单（双板 AlpineSkiModel、单板 SnowboardModel，各自一套层与贴图）。 */
	public static java.util.List<BoardSpec> boardSpecs() {
		return java.util.List.of(
				new BoardSpec(SkisMod.MODERN_SKI, AlpineSkiModel.LAYER, AlpineSkiModel.TEXTURE,
						AlpineSkiModel::createLayerDefinition, AlpineSkiModel::new, "item/modern_ski", "ski_board"),
				new BoardSpec(SkisMod.SNOWBOARD, SnowboardModel.LAYER, SnowboardModel.TEXTURE,
						SnowboardModel::createLayerDefinition, SnowboardModel::new, "item/snowboard", "snowboard"));
	}

	/**
	 * <b>临时调试表</b>（前缀 {@code skis-align-debug}，定位完随日志一起删）：本 tick <b>开头</b>
	 * （{@code START_CLIENT_TICK}，玩家实体 travel 之前）记下的本机玩家 {@code velAngle}。
	 *
	 * <p>用来回答「END_CLIENT_TICK 掰完的角度，到下一 tick 开头是否被改回去」：
	 * 与 {@link #PREV_END_VEL} 一起看，两者不等说明客户端刚掰的方向被服务端
	 * {@code ClientboundSetEntityMotionPacket} 整份覆盖了。
	 */
	private static final java.util.Map<Integer, Float> START_VEL = new java.util.HashMap<>();

	/** <b>临时调试表</b>：上一 tick <b>结束</b>（{@code debugAlign} 打日志那一刻）的 {@code velAngle}。 */
	private static final java.util.Map<Integer, Float> PREV_END_VEL = new java.util.HashMap<>();

	/**
	 * <b>临时调试用</b>（{@code START_CLIENT_TICK}，定位完随日志一起删）：本 tick 开头、玩家实体
	 * {@code travel} 之前，把本机玩家的 {@code velAngle}（与日志同一口径 {@code atan2(-x, z)}）记进
	 * {@link #START_VEL} —— 拿到的是「上一 tick 掰完之后留下、本 tick 还没被任何一种写入碰过」的方向。
	 *
	 * <p>只记本机玩家；记 {@code START_VEL} 这一份不判滑行 / 板种（判据全在 {@link #debugAlign} 里）。
	 * 同一次调用里还要跑双板回正（判据与理由见方法体里的注释）。
	 */
	public static void clientTickStart(Minecraft client) {
		LocalPlayer self = client.player;
		if (self == null) {
			return;
		}
		Vec3 motion = self.getDeltaMovement();
		START_VEL.put(self.getId(),
				(float) Math.toDegrees(Math.atan2(-motion.x, motion.z)));
		// 双板：速度方向朝身体轴线限幅回正 —— 只对本机玩家跑（位置是**客户端权威**，本机速度才是
		// 真正用于位移的那个；服务端那份写入要算出误差才发 SetEntityMotion，客户端撞墙
		// 把方向裁歪时服务端没有误差、不发包，所以这里必须自己再掰一次（同一份实现）。
		// 非本机玩家的速度由服务端同步，本机不改；顶墙那一 tick 对方自己会跳过。
		//
		// <b>必须排在本 tick 的 travel / sendPosition 之前</b>：这两步都在实体 tick 里
		// （{@code LocalPlayer#tick} → {@code aiStep} → travel，位置就在同一个 tick 上报给服务端）。
		// 若放到 {@code END_CLIENT_TICK} 才掰，本 tick 位移已经做完、位置也已经上报 —— 掰出来的那几度
		// 既不进入位移、也报不到服务端，下一 tick 一开头就被服务端按实际位移反推的
		// {@code ClientboundSetEntityMotionPacket} 整份盖回去，残差永远收不敛。
		//
		// 频率不翻倍：仍是「每端每实体每 tick 一次」—— 客户端只对本机玩家跑，服务端那条在
		// {@code SkiGlide} 的双板分支里跑自己那一份（两端各一份，互不叠加）。
		if (SkisMod.isSkiMotionActive(self) && !SnowboardControl.isSnowboard(self)) {
			AlpineSkiControl.alignVelocity(self, self.input == null ? null : self.input.keyPresses);
		}
	}

	/**
	 * 每 tick 的客户端驱动：换世界清理 → 粒子 / 声音 → 每个玩家的运动 → 本机姿态。 */
	public static void clientTick(Minecraft client) {
		// 换世界 / 换维度 / 重连：先把上一份世界里的 id 状态整表丢掉（见 resetWorldState）
		if (client.level != trackedLevel) {
			trackedLevel = client.level;
			resetWorldState();
		}
		SkiState.tick();
		// 视角限位（单板 / 双板同一套）的客户端状态：脱板 / 退出世界 / 换人时清掉，
		// 重新穿板时按当时的视角重新起算（SkiViewSmoothing 内部还会按板块种类再判一次）。
		LocalPlayer self = client.player;
		if (client.level == null || self == null || !SkisMod.isSkiMotionActive(self)) {
			SkiViewSmoothing.reset();
		}
		if (client.level == null) {
			return;
		}
		// 滑行时从板两侧溅起的雪粒子（纯客户端观感）+ 切雪声（间隔与音量随速度）
		SnowSpray.tick(client);
		GlideSounds.tick(client);
		tickMotion(client, self);
		// 单板：记录 W / S 的俯仰姿态（+1 前倾 / -1 后倾），模型那边读它来摆身体
		tickAttitude(self);
		// 双板：转向时「上身侧倾」的平滑系数（模型那边按实体 id 读；下半身一点不动）
		tickAlpineLean(self);
		// 临时调试（定位「平地落地后回正延迟」）：只对本机、只对双板、只在滑行状态下，残差 > 0.5° 才打一行
		debugAlign(self);
	}

	/**
	 * 每个玩家这一 tick 的运动结算（远端玩家只写朝向、不写速度）。
	 */
	private static void tickMotion(Minecraft client, LocalPlayer self) {
		// 双板：A / D 转**身体**（AlpineSkiControl.BODY_YAW）**并带着视角一起转**（SkiViewSmoothing.noteBodyInputTurn
		// → 按帧写 yaw，同速同向）；W 时身体再朝视角追 4.8°/tick（这一份视角不跟）。
		// 视角本身仍由鼠标管、**不限位**（与单板同一套，client/SkiViewSmoothing 的单一 headOffset 状态；原 client/SkiSteering 已删）。
		for (Player player : client.level.players()) {
			tickPlayerMotion(player, self);
		}
	}

	/** 一个玩家：状态清理 → 本机空翻 / 落地 → 朝向（身体 + 头）。 */
	private static void tickPlayerMotion(Player player, LocalPlayer self) {
		if (!SkisMod.isSkiMotionActive(player)) {
			// 没穿板 / 创造飞行 / 旁观：这一 tick 一条运动逻辑都不跑（速度方向、身体朝向、空翻 / 落地状态机），
			// 本 tick 的残留状态整份清掉 —— 飞行期间不写速度、也不留半个状态机；
			// 落地 / 退出飞行后下一 tick 判据自然为真，各表从零重新起算。
			// 传 true ＝ 只清客户端那一端的表：单机里服务端与客户端共用 entity id，
			// 客户端清表不能把服务端的失控 / 起跳冷却一起抹掉（见 SkiAir#forgetClient）。
			SnowboardControl.forget(player.getId(), true);
			AlpineSkiControl.forgetBody(player.getId(), true);
			// 头模型的「扭头」平滑值：脱板 / 不滑行时清掉，下次穿板按当时的视角重新起算
			HeadTurnSmoothing.forget(player.getId());
			return;
		}
		// 起跳力度 / 后空翻 / 落地：空翻角度与「有没有按住空格」只有本机知道（服务端读不到这个输入），
		// 所以状态机只对本机玩家跑；落地那一 tick 把最终角度发给服务端（同一份判定在那边结算 + 降速）。
		// 26.2 里 self.input 与 keyPresses 都不会为 null（ClientInput 构造把 keyPresses 初始化成
		// Input.EMPTY，LocalPlayer 构造总是 new ClientInput(...)）—— 所以这里只判「是不是本机」。
		Input keys = player == self ? self.input.keyPresses : null;
		if (player == self) {
			boolean holdingJump = keys != null && keys.jump();
			SkiAir.tickClient(player, SkiAir.tuning(player), holdingJump,
					(angle, clean) -> SkiPlatforms.sendToServer(new SkiFlip.Payload((float) angle)));
			// 起跳**不在这里**：END_CLIENT_TICK 时玩家已经 tick / 位移完，冲量要晚一 tick 才生效，
			// 而服务端的 SetEntityMotion 包常在下一 tick 开始前把 deltaMovement 整份覆盖掉（穿板按空格"没反应"）。
			// 起跳挪到实体 tick 内、travel 之前：client mixin LocalPlayerJumpMixin（LocalPlayer#aiStep 的 HEAD）。
			// 这里只留空翻角度 / 落地判定 / 落地发包这一套。
		}
		tickBodyAndHead(player, self, keys);
	}

	/** 两块板各自的朝向规则 + 写回身体朝向 + 越肩视角下的头。 */
	private static void tickBodyAndHead(Player player, LocalPlayer self, Input keys) {
		boolean board = SnowboardControl.isSnowboard(player);
		float yaw;
		if (board) {
			// ——— 单板：carve（前倾 + 横移 → 身体朝向持续转），与服务端同一套规则 ———
			// 客户端这一端一律传 true：写 / 读客户端那张表（服务端写它自己那张，见 SnowboardControl#table）。
			SnowboardControl.ensureLocked(player.getId(), player.getYRot(), true);
			SnowboardControl.applyCarve(player, keys, player.getDeltaMovement().horizontalDistance());
			// 速度方向朝板轴限幅回正 —— 只对本机玩家跑：位置是**客户端权威**，本机速度才是
			// 真正用于位移的那个；服务端那份写入要算出误差才发 SetEntityMotion，客户端撞墙
			// 把方向裁歪时服务端没有误差、不发包，所以这里必须自己再掰一次（同一份实现）。
			// 非本机玩家的速度由服务端同步，本机不改。
			if (player == self) {
				SnowboardControl.alignCarveHeading(player, keys);
			}
			yaw = SnowboardControl.bodyYaw(player.getId(), player.getYRot(), true);
			// 板轴只有本机一份权威：把这个锁定值发给服务端（板轴包，覆盖式）。
			// 不发的话两端各积分各的，会以 2–4°/tick 分叉成一个永不自愈的固定夹角（见 SnowboardAxis 的 javadoc）。
			if (player == self) {
				sendBoardAxis(self, yaw);
			}
		} else {
			// ——— 双板：A / D 转身体 5.0°/tick，W 再朝视角方向补 4.8°/tick ———
			// A / D 转出来的这一份视角也跟着转（同速同向）：这里把 turnBody 实际写入量记给
			// client/SkiViewSmoothing，由它按帧把视角一起转（mouse 给的相对偏角原样保留）。
			// 视角本身仍由鼠标管（第三人称不限位、第一人称 ±120°）。
			// 「W 追视角」那一份不记 —— 视角若跟着它转，身体永远追不上视角、会越转越快。
			AlpineSkiControl.ensureLocked(player.getId(), player.getYRot(), true);
			float bodyBefore = AlpineSkiControl.bodyYaw(player.getId(), player.getYRot(), true);
			AlpineSkiControl.turnBody(player.getId(), player.getYRot(), SnowboardControl.sideSign(keys), true);
			// 「视角跟随转向」开关（config/skis.json，默认开）：关掉时**不**把这一份转角记给视角 ——
			// 身体照转（A / D 的转向手感不变），视角留在世界坐标里不动、只听鼠标；
			// 第三人称不限位、第一人称 ±120° 的限位逻辑与这个开关无关，照旧生效。
			if (player == self && SkisConfig.viewFollowsSteering()) {
				SkiViewSmoothing.noteBodyInputTurn(Mth.wrapDegrees(
						AlpineSkiControl.bodyYaw(player.getId(), player.getYRot(), true) - bodyBefore));
			}
			// <b>W 与 A / D 同时按：两个都生效</b> —— W 照旧前进（前后分量一点都不清），只是这一 tick
			// <b>不追视角</b>。追视角是 4.8°/tick，比 A / D 的 4.0°/tick 还大：两个一起写同一张
			// BODY_YAW 时，视角偏角换个符号就把 A / D 抵消掉、甚至反着转（「按着 W 时 D 不起作用」）。
			// 闸门只有这一条口径（服务端 SkiGlide 同一处照抄，说明见 AlpineSkiControl#turnTowardView）。
			// 越肩视角下也跳过：相机一自由，按住 W 身体就会追着相机转（越肩那边自己会转视角）。
			if (keys != null && keys.forward()
					&& SnowboardControl.sideSign(keys) == 0.0D
					&& !ShoulderSurfingCompat.isActive()) {
				AlpineSkiControl.turnTowardView(player.getId(), player.getYRot(), player.getYRot(), true);
			}
			// yaw 必须在 turnTowardView 之后取（也就是在 turnBody 之后 —— 回正要读本 tick 的 BODY_YAW）
			yaw = AlpineSkiControl.bodyYaw(player.getId(), player.getYRot(), true);
		}
		// 把身体写成锁定的朝向 —— 转视角只转头，不写这一句会被原版拉着跟视角转。
		// <b>只写本机玩家</b>：远端玩家的 yBodyRot 由服务端同步，客户端每 tick 的写入基本是白做；
		// 双板那句「连 yBodyRotO 一起对齐」还会抹掉远端的转动插值（单板分支刻意保留插值）。
		if (player == self) {
			player.yBodyRot = yaw;
			if (!board) {
				// 双板：连 yBodyRotO 一起对齐。每 tick 4.0° 的步长也不小，留它在上一帧会让模型比按键慢一拍、转身发飘。
				player.yBodyRotO = yaw;
			}
			// 单板：yBodyRotO 故意不覆盖 —— baseTick 每 tick 把它记成「上一 tick 的 yBodyRot」，
			// 留着它第三人称里身体的转动才是插值过去的（覆盖掉就会每 tick 跳 2°）。
		}
		// ——— 越肩视角：头朝滑行方向那一侧 ———
		// 相机自由后「视角」不再代表朝向，头改跟身体走：双板 = 正前方（身体朝向 + 0），
		// 单板 = 身体朝向 + 头偏角 —— 方向随滑行方向左右（SnowboardControl.headSide = -boardSide：
		// 往左滑脸正对左、往右滑脸正对右），幅度固定 90°（SNOWBOARD_HEAD_DEGREES，不再随 W / S 变）；
		// 换边那 180° 由 SnowboardControl.tickHead 平滑扫过 0°（不瞬跳）。
		// 越肩下双板头仍 = 身体朝向（现状），不跟视角（相机自由，视角没有意义）。
		// 只写本地玩家（别人的头不该被本机的越肩状态改造）；
		// yHeadRotO 不写成等于当前值 —— 原版 tickHeadTurn 每 tick 会把它记成上一 tick 的头朝向，
		// 留着插值头才是平滑转过去的，覆盖成同值会硬跳。
		if (player == self) {
			if (board) {
				// 偏角状态每 tick 都推进（不在越肩时也保持热态：开关越肩不会突然从 0° 扫过来）
				SnowboardControl.tickHead(player, keys);
			}
			if (ShoulderSurfingCompat.isActive()) {
				player.setYHeadRot(yaw + (board ? SnowboardControl.headOffset(player.getId(), true) : 0.0F));
			} else if (!player.isPassenger() && !player.isSleeping()) {
				// ——— 原版第三人称：<b>头模型</b>硬夹在 ±120°，视角（yRot / 相机）不限位、继续自由转 ———
				// <b>两块板同一套</b>（双板与单板共用 {@code HEAD_MODEL_LIMIT_DEGREES}，第一人称视角也读它）。
				// yHeadRot 是「头模型」的唯一来源（LivingEntityRenderer#extractRenderState 把它经
				// wrapDegrees(yHeadRot − yBodyRot) 塞进 render state 的 yRot → HumanoidModel 的 head.yRot）。
				// 不写这一句时原版 tickHeadTurn 每 tick 把 yHeadRot 抄成 yRot：视角转多少头就转多少（无限位）。
				//
				// <b>每 tick 现算，不读任何跨 tick 的累加偏角</b>：入参 = 当前视 yaw − 锁定身体朝向（+ 折叠 + 夹 90
				// 都在 headModelOffset 里）。上一版读 SkiViewSmoothing 的「连续累加偏角」，转几圈后那个量已经是
				// 495 / 585…，夹出来恒为上限、且自己不会回到真实夹角 —— 头模型就永久冻在背后（用户实测的回归）。
				// 视 yaw 与身体朝向都是这一 tick 的瞬时值，所以从 ±120 以外转回来时头当 tick 就继续跟视角。
				//
				// <b>唯一的例外是「翻侧」</b>：视角扫过正背后时头模型的目标从 +90 翻到 −90，旧写法一 tick 之内
				// 横穿 180°（看上去是头一下从左甩到右）。交给 HeadTurnSmoothing：没翻侧时它逐字返回
				// headModelOffset(...)（1:1、没有滞后），需要翻侧时按 15°/tick 从后脑绕过去（180° ≈ 12 tick）。
				// 它返回的可能是 270 这种超圈值（= −90），所以渲染前 wrapDegrees。
				// 骑乘 / 睡觉时整段不写，把这几个语义留给原版（睡眠的 yHeadRot 由原版管）。
				player.setYHeadRot(yaw + Mth.wrapDegrees(
						HeadTurnSmoothing.tick(player.getId(), yaw, player.getYRot(), board)));
			}
		}
	}

	/**
	 * 板轴同步的<b>发送门槛</b>（度）：与上一次发出去的值差这么多才再发一份。
	 *
	 * <p>取 {@code 0.05} 与 {@code SnowboardControl.ALIGN_DEAD_ZONE_DEGREES} 同量级 —— 比死区更小的轴变化
	 * 本来就进不了回正（那边差 0.05° 以内直接返回），发上去也没有消费者。压刃转向时每 tick 转角 ≥ 2.0°，
	 * 所以这一条**不省任何带宽**（照样每 tick 一份），它省的是「板轴几乎不动」的那些 tick。
	 */
	private static final float AXIS_SYNC_MIN_STEP_DEGREES = 0.05F;

	/**
	 * 板轴同步的<b>保活间隔</b>（tick）：就算本机的轴一点没变，也每隔这么久重发一次。
	 *
	 * <p>为什么要保活：真值只由这一端维护，而服务端那张表可能<b>单方面</b>被清掉 / 重锁（骑乘时
	 * {@code SkiGlide} 会 {@code forget} 服务端那份、换维度时服务端不清而客户端清）。只按「变化」发的话，
	 * 这种一端重置的偏差会一直留着 —— 1 秒一次的重发能在用户察觉之前把它拉平，代价是 1 包/秒。
	 */
	private static final int AXIS_SYNC_KEEPALIVE_TICKS = 20;

	/** 上一次发出去的板轴（度）与发它的时刻（{@code tickCount}）；{@code axisSent = false} ＝ 本段还没发过。 */
	private static float lastSentAxisDegrees;
	private static int lastAxisSentTick;
	private static boolean axisSent;

	/**
	 * 把本机锁定的板轴发给服务端（{@link SnowboardAxis.Payload}，C2S）。
	 *
	 * <p>发送策略（为什么不是「每 tick 无条件发」）：<b>轴有变化（≥ {@link #AXIS_SYNC_MIN_STEP_DEGREES}）才发，
	 * 外加每 {@link #AXIS_SYNC_KEEPALIVE_TICKS} tick 一次保活</b>。压刃转向时每 tick 都变（≥ 4.0°/tick），
	 * 等价于每 tick 一份 —— 也就是转向时 20 包/秒（约 440 B/s，见 SnowboardAxis 的包体：1 字节包头长度 +
	 * 1 字节包 id + 16 字节通道名 + 4 字节 float），比原版玩家移动包（同一 tick 里本来就有一份 position 包）
	 * 还小，完全可以接受；不转向时降到 1 包/秒。
	 */
	private static void sendBoardAxis(LocalPlayer self, float yaw) {
		if (!SkiPlatforms.canSend(SnowboardAxis.Payload.TYPE)) {
			// 服务端没登记这条通道（对方没装模组 / 通道注册包还没到）：不发，下一 tick 再试。
			// 也正因为「穿得上本模组的单板」本身就要求两端都装了模组，这一条是纯兜底。
			return;
		}
		boolean changed = !axisSent
				|| Math.abs(Mth.wrapDegrees(yaw - lastSentAxisDegrees)) >= AXIS_SYNC_MIN_STEP_DEGREES;
		boolean keepalive = !axisSent || self.tickCount - lastAxisSentTick >= AXIS_SYNC_KEEPALIVE_TICKS
				|| self.tickCount < lastAxisSentTick;   // tickCount 归零（换实体 / 重生）时立刻重发一次
		if (!changed && !keepalive) {
			return;
		}
		SkiPlatforms.sendToServer(new SnowboardAxis.Payload(yaw));
		axisSent = true;
		lastSentAxisDegrees = yaw;
		lastAxisSentTick = self.tickCount;
	}

	/** 单板：记录 W / S 的俯仰姿态（+1 前倾 / -1 后倾），模型那边读它来摆身体。 */
	private static void tickAttitude(LocalPlayer self) {
		if (self != null) {
			if (!SkisMod.isSkiMotionActive(self) || !SnowboardControl.isSnowboard(self)) {
				// 没穿板 / 创造飞行：姿态回中立（飞行时按 W 不该让模型前倾）
				SnowboardControl.setTiltTarget(self.getId(), 0, true);
				SnowboardControl.tickTilt(self.getId(), true);
			} else {
				Input keys = self.input.keyPresses;
				// W 与 S 同按（快速切换时的一帧残留）判中立，免得“单按 S 却跳成前倾”
				boolean forward = keys != null && keys.forward();
				boolean backward = keys != null && keys.backward();
				int tilt = forward == backward ? 0 : (forward ? 1 : -1);
				SnowboardControl.setTiltTarget(self.getId(), tilt, true);
				SnowboardControl.tickTilt(self.getId(), true);
				// 注意：这里不「每 tick 硬夹」视角。视角限位只有一处权威状态
				// （client/SkiViewSmoothing 的 headOffset），按帧写、按帧判断，不会有两处基准互相拉回。
			}
		}
	}

	/**
	 * <b>双板：推进「转向侧倾」的平滑系数</b>（只推本机玩家）。
	 *
	 * <p>判据只有一条 —— <b>本 tick 身体实际转了多少</b>：这里读的是 {@code tickMotion} 已经改完的
	 * 身体朝向（{@link AlpineSkiControl#bodyYaw} 客户端那份，A / D 与 W 追视角都写它），交给
	 * {@link AlpineSkiControl#tickTurnLean(int, float)} 与上一 tick 的 yaw 作差、过死区
	 * {@code TURN_LEAN_MIN_STEP_DEGREES} 0.25° 就取方向、再按 {@code TURN_LEAN_LERP} 平滑。
	 * <b>不看按键、也不要求贴地</b>（用户口径：不用判定是否在地面上，只要在转就倾）；
	 * 视角带动 / 按 W 追视角让模型转起来时同样会倾。
	 *
	 * <p>调用点在 {@code registerTickHandler} 里<b>排在 {@code tickMotion} 之后</b> —— 顺序要紧：
	 * 先转完身体、再拿转完的 yaw 算这一 tick 的增量（放在前面就会永远慢一 tick）。
	 *
	 * <p><b>为什么只推本机</b>：双板的 {@code BODY_YAW} 客户端那份只为本机维护（远端玩家的朝向由服务端同步），
	 * 也没有 S2C 包，所以远端玩家在你屏幕上永远不会侧倾（与摆臂动画 {@code SkiState} 同一条已知限制）。
	 */
	private static void tickAlpineLean(LocalPlayer self) {
		if (self == null) {
			return;
		}
		if (!SkisMod.isSkiMotionActive(self) || SnowboardControl.isSnowboard(self)) {
			// 没穿板 / 创造飞行 / 旁观 / 换成了单板：系数立刻归零（单板一条都不读这个系数）
			AlpineSkiControl.clearTurnLean(self.getId());
			return;
		}
		// 传本 tick 已经转完的身体朝向（tickMotion 先跑）：增量由 tickTurnLean 自己与上一 tick 比
		AlpineSkiControl.tickTurnLean(self.getId(),
				AlpineSkiControl.bodyYaw(self.getId(), self.getYRot(), true));
	}


	/**
	 * <b>临时调试日志（前缀 {@code skis-align-debug}，定位完随代码一起删）</b>：每 tick 一行，专门查
	 * 「平地起跳、空中转身、落地后速度方向不跟模型，滑一段才开始跟」这一条。
	 *
	 * <p><b>只对本机玩家、只对双板、只在 {@link SkisMod#isSkiMotionActive} 为真时跑</b>；
	 * <b>只在 {@code |residual| > 0.5°} 时打</b>（{@code residual} ＝ 身体朝向 − 速度方向角），
	 * 所以一次几秒的复现大约几十行。字段顺序 / 位数固定（逗号分隔）：
	 * {@code onGround, terrainGap(2), snowGap(2), stunned, horizontalCollision, backward,
	 * speed(3), bodyYaw(1), velAngle(1), residual(1), side, vy(3), y(2), startVel(1),
	 * prevEndVel(1), gate}。
	 *
	 * <p>追加的五个（{@code vy / y / startVel / prevEndVel / gate}）：{@code vy} ＝ {@code motion.y}、
	 * {@code y} ＝ {@code self.getY()}；{@code startVel} 是本 tick <b>开头</b>（{@code START_CLIENT_TICK}，
	 * travel 之前）记下的 {@code velAngle}、{@code prevEndVel} 是上一 tick <b>结束</b>（本方法打日志那一刻）
	 * 的 {@code velAngle}（没有就都打 0）—— 两者不等即说明「END 掰完的方向到下一 tick 开头被改回去了」
	 * （怀疑是服务端 {@code ClientboundSetEntityMotionPacket} 整份覆盖）；
	 * {@code gate} ＝ {@link AlpineSkiControl#debugAlignGate} 的原因码（0 会跑 / 1 stunned / 2 不近地 /
	 * 3 按着 S / 4 速度太小 / 5 顶墙），用来确认客户端那一路 align 到底有没有跑。
	 *
	 * <p>读数来源：{@code terrainGap} / {@code snowGap} 读 {@link SkiGlide#scanGround}（与落地对齐 /
	 * 滑行音 / 扬雪同一份扫描）；{@code bodyYaw} 读客户端那张 {@code BODY_YAW}；
	 * {@code velAngle} ＝ {@code atan2(-x, z)} 度（与 {@code BODY_YAW} 同一口径）；
	 * {@code side} ＝ {@code ALIGN_SIDE} 当前锁存的符号（{@code +1} 前 / {@code -1} 后 / {@code 0} 没锁过）。
	 * <b>不含玩家名、不含坐标</b>（只有物理量）。
	 *
	 * <p>另外两条<b>不打</b>的闸门：① 水平速度 &lt; 1e-4（站着不动时「速度方向」没有意义，
	 * {@code velAngle} 会退回 0，跟身体朝向的差就成了纯噪声、会把日志刷满）；② 非双板 / 非本机 / 没滑行。
	 */
	private static void debugAlign(LocalPlayer self) {
		if (self == null || !SkisMod.isSkiMotionActive(self) || SnowboardControl.isSnowboard(self)) {
			return;
		}
		Vec3 motion = self.getDeltaMovement();
		float speed = (float) motion.horizontalDistance();
		if (speed < 1.0E-4F) {
			return;   // 没在动：速度方向没有意义（见 javadoc 的闸门 ①）
		}
		float bodyYaw = AlpineSkiControl.bodyYaw(self.getId(), self.getYRot(), true);
		float velAngle = (float) Math.toDegrees(Math.atan2(-motion.x, motion.z));
		// 上一 tick END 的值先读出来，再用本 tick END 的值覆盖（下一 tick 读到的就是它）
		float prevEndVel = PREV_END_VEL.getOrDefault(self.getId(), 0.0F);
		PREV_END_VEL.put(self.getId(), velAngle);
		float residual = Mth.wrapDegrees(bodyYaw - velAngle);
		if (Math.abs(residual) <= 0.5F) {
			return;   // 已经对齐：不打（限频就靠这一条）
		}
		SkiGlide.GroundScan scan = SkiGlide.scanGround(self);
		Input keys = self.input.keyPresses;
		SkisMod.LOGGER.info("[skis-align-debug] {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}",
				self.onGround() ? 1 : 0,
				String.format(java.util.Locale.ROOT, "%.2f", scan.terrainGap()),
				String.format(java.util.Locale.ROOT, "%.2f", scan.snowGap()),
				SkiAir.isStunned(self.getId()) ? 1 : 0,
				self.horizontalCollision ? 1 : 0,
				keys != null && keys.backward() ? 1 : 0,
				String.format(java.util.Locale.ROOT, "%.3f", speed),
				String.format(java.util.Locale.ROOT, "%.1f", bodyYaw),
				String.format(java.util.Locale.ROOT, "%.1f", velAngle),
				String.format(java.util.Locale.ROOT, "%.1f", residual),
				(int) AlpineSkiControl.lockedAlignSide(self.getId(), true),
				String.format(java.util.Locale.ROOT, "%.3f", motion.y),
				String.format(java.util.Locale.ROOT, "%.2f", self.getY()),
				String.format(java.util.Locale.ROOT, "%.1f", START_VEL.getOrDefault(self.getId(), 0.0F)),
				String.format(java.util.Locale.ROOT, "%.1f", prevEndVel),
				AlpineSkiControl.debugAlignGate(self, keys));
	}

	/**
	 * <b>换世界 / 重连 / 换维度的唯一清理点</b>：把所有「按 entity id 记」的客户端状态整表丢掉。
	 *
	 * <p>为什么必须有：换维度 / 重进世界时玩家的 entity id 会变，旧 id 的记录再也回不来；
	 * 更要命的是<b>读数还在、写入没了</b>的窗口 —— 比如 {@code SnowSpray} 的「上一 tick 速度 + 上一 tick
	 * 贴地」跨维度活下来，到了新维度第一 tick 就是「上一 tick 很快、这一 tick 骤降」，凭空炸一团雪。
	 * 这些表都只在实体被 tick 到、且<b>在滑</b>时才维护，所以「状态整体作废」只能在这里显式做。
	 *
	 * <p>清的六份：雪粒子四张表、摆臂倒计时、两块板的朝向 / 姿态 / 压刃、空中状态（客户端那张）、
	 * 视角限位的插值基准。
	 */
	private static void resetWorldState() {
		SnowSpray.forgetAll();
		SkiState.clear();
		SnowboardControl.forgetAll(true);
		AlpineSkiControl.forgetBodyAll(true);
		SkiAir.forgetAllClient();
		SkiViewSmoothing.reset();
		// 头模型「扭头」的平滑值也是按实体 id 记的：旧世界的 id 再也回不来
		HeadTurnSmoothing.forgetAll();
		// 板轴同步的「上一份发出去的值」也作废：新世界里本机那份轴会重新锁，必须整份重发一次
		axisSent = false;
		// 临时调试表（[skis-align-debug]）：旧世界的 id 再也回不来，整份丢掉
		START_VEL.clear();
		PREV_END_VEL.clear();
	}
}
