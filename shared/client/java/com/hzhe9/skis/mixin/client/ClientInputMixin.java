package com.hzhe9.skis.mixin.client;

import com.hzhe9.skis.AlpineSkiControl;
import com.hzhe9.skis.SkisMod;
import com.hzhe9.skis.SnowboardControl;
import com.hzhe9.skis.client.ShoulderSurfingCompat;
import com.hzhe9.skis.client.SkisClient;
import com.hzhe9.skis.util.SkiKeys;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 滑雪板（单板 / 双板各一套）的输入改写 —— 26.2 {@code ClientInputMixin} 在 1.20.1 的对照物：
 *
 * <ul>
 *   <li><b>双板</b>：A / D <b>只用来转向</b>，左右分量直接清掉（否则按住 A 会“一边转一边横移”，
 *       看着像绕圈而不是原地转向）；<b>前后一个字都不清</b> —— W 与 A / D 同时按，两个都要生效
 *       （W 照旧前进、A / D 照旧转身体；转向与「按 W 追视角」的互斥只发生在 {@code turnTowardView}
 *       的调用点，见 {@code SkisClient} / {@code SkiGlide}）。</li>
 *   <li><b>单板 A / D</b>：沿<b>身体朝向</b>的左右平移 —— 把「左右输入」绕视角旋转 (身体朝向 − 视角) 后交回原版，
 *       原版再按视角解释它，结果就是沿身体左右走；身体朝向不会因此改变（原版侧移不改 yRot）。</li>
 *   <li><b>单板 W / S</b>：一律没反应（前后分量直接丢掉）。</li>
 * </ul>
 *
 * <p><b>1.20.1 的注入点为什么不是 {@code getMoveVector} 的 RETURN</b>（26.2 是那里，这里必须换）：
 * 1.20.1 的 {@code Input} 没有 26.2 那个 record，它是<b>可变字段</b> —— 真正的输入是两个公开 float
 * {@code leftImpulse}（左 / 右）与 {@code forwardImpulse}（前 / 后）。用 {@code javap} 核对过：
 * <ol>
 *   <li>{@code Input#tick(boolean, float)} 在 1.20.1 是<b>空方法</b>（直接 {@code return}），
 *       子类 {@code KeyboardInput#tick(boolean, float)} 才是<b>唯一</b>把按键换算成这两个字段的地方
 *       （{@code forwardImpulse = calculateImpulse(up, down)}、{@code leftImpulse = calculateImpulse(left, right)}，
 *       最后在潜行时乘 {@code sneakSpeed}）；</li>
 *   <li>{@code Input#getMoveVector()} 在 1.20.1 <b>存在</b>（返回 {@code new Vec2(leftImpulse, forwardImpulse)}），
 *       但它的读者只有 {@code LocalPlayer#updateAutoJump} 与 {@code LocalPlayer#isMoving()} 两个
 *       <b>辅助判定</b>；玩家真正的移动走 {@code LocalPlayer#serverAiStep} 里
 *       {@code xxa = input.leftImpulse; zza = input.forwardImpulse} —— <b>根本不经过 getMoveVector</b>。</li>
 * </ol>
 * 所以在 1.20.1 改 {@code getMoveVector} 的返回值<b>一点位移都不会变</b>（W / S 照样原版前后走，
 * 用户实测的「按 S 掉头」会原样保留）。因此这里改在 {@code KeyboardInput#tick} 的 RETURN
 * 直接重写两个字段 —— 这与 26.2 改 {@code getMoveVector} 返回值是<b>同一件事</b>（同一个向量、同一份算式），
 * 而 {@code getMoveVector} 由这两个字段派生，自动跟着变，两条读者路径不会分叉。
 *
 * <p>改输入而不是改速度：原版走路 / 服务端同步全走同一条路，不会和客户端移动预测互抢。
 *
 * <p>这里的 δ 用 {@code 身体朝向 − 视角}：双板的视角可以转（第三人称不限位、第一人称夹 ±120°，
 * 见 {@code client/SkiViewSmoothing}），所以 δ 不恒为 0 —— 视角怎么转，W / S 都还是沿身体前后。
 * <b>清掉横向分量不会影响 A / D 的转向</b>：转向读的是 {@code SnowboardControl.sideSign(SkiKeys)}
 * （原始 {@code up/down/left/right} 布尔，见 {@code SkisClient} / {@code SkiGlide}），不是这里重写的两个 float ——
 * 本方法只决定「位移往哪儿走」，不决定「按了哪个键」。所以 W 与 A / D 同按时前进与转向各自独立生效。
 *
 * <p><b>越肩视角下单板横移这条路在 1.20.1 上做不了（已知限制，对应 26.2 的
 * {@code LocalPlayerBoardInputMixin}）</b>：26.2 那边单板在越肩下改到
 * {@code LocalPlayer#modifyInput(Vec2)} 的 RETURN（对方模组会把本方法的返回值按「相机 yaw」再旋一次并写回，
 * 这里返回什么都不算数）。1.20.1 的 {@code LocalPlayer} <b>没有 {@code modifyInput} 方法</b>（javap 核对：
 * 整类只有 {@code aiStep()} 等原版方法，没有 {@code modifyInput}/{@code ClientInput} 那套），
 * 也没有等价的「最后一次读输入」的钩子，所以越肩开着时单板分支<b>原样交回</b>
 * （{@code ShoulderSurfingCompat.isActive()} 直接 return）：<b>越肩下的单板 A / D 横移不生效</b>，
 * 其余表现（W / S 无效、身体朝向、滑行）不变。<b>双板不受影响</b> —— 双板那段不看越肩状态，
 * 只把 A / D 清掉、W / S 旋到身体前后，越肩下照常工作。
 * 这条是 <b>API 不可照搬</b>（不是没同步）：26.2 的整个 {@code ClientInput} 输入模型在 1.20.1 不存在。
 *
 * <p><b>空格照旧（单板也能跳）</b>：本方法一个字的 {@code jumping} 都不碰；单板没有前后滑行、
 * 全靠原版移动横着走，拦掉跳跃它就再也离不了地。
 *
 * <p><b>字段为什么用强转读、不用 {@code @Shadow}</b>：两个 float 声明在父类 {@code Input} 上、
 * {@code KeyboardInput} 只是继承，{@code @Shadow} 在 1.20.1 的注解处理器里找不到目标
 * （编译期 {@code Cannot find target for @Shadow field} 警告），运行时解析也不可靠。
 * 这里直接 {@code (Input) (Object) this} —— 与 26.2 的调用都是<b>同一个</b> {@code Input} 实例。
 */
@Mixin(KeyboardInput.class)
public abstract class ClientInputMixin {
	/**
	 * {@code KeyboardInput#tick(boolean isMovingSlowly, float sneakSpeed)} 的 RETURN：
	 * 原版刚把按键换算完两个字段（潜行缩放也乘过了），这里按板块改写它们。
	 *
	 * <p>没穿板 / 创造飞行时什么都不做（见 {@link SkisMod#isSkiMotionActive}）—— 创造飞行必须走原样：
	 * 单板会把 W / S 清零、双板会把 A / D 清零，飞行时那就是「WASD 全废」。
	 */
	@Inject(method = "tick(ZF)V", at = @At("RETURN"))
	private void skis$boardMove(boolean isMovingSlowly, float sneakSpeed, CallbackInfo ci) {
		LocalPlayer player = Minecraft.getInstance().player;
		Input input = (Input) (Object) this;
		if (player == null || player.input != input) {
			return;
		}
		// 没穿板 / 创造飞行：滑板不改输入，原版 impulse 原样留着。
		if (!SkisMod.isSkiMotionActive(player)) {
			return;
		}
		// 读原版刚算完的向量（x ＝ 左右、y ＝ 前后，与 getMoveVector 同一口径）
		float moveX = input.leftImpulse;
		float moveY = input.forwardImpulse;
		if (!SnowboardControl.isSnowboard(player)) {
			// ——— 双板 ———
			// 【刹车 / 保持段：输入整份清零】否则原版 travel() 会按 S 的输入把玩家往后推，
			// 同一 tick 里就把客户端写的刹车速度碾掉（实测：in=0.2951 → 0.1023 → 0.0194，
			// 两 tick 内速度崩到底、方向翻 180°）。刹车期间的速度由
			// SkisClient#tickBrakeAfterTravel 在 travel 之后按线性斜坡写，不靠输入。
			// 保持段走完（isBrakeHolding 为假）后自然回到下面的正常逻辑。
			// 1.20.1 的等价物是「两个 impulse 都写 0」（26.2 是 setReturnValue(Vec2.ZERO)）。
			SkiKeys keys = SkisClient.keysOf(player);
			if (AlpineSkiControl.isBrakingInput(player, keys) || AlpineSkiControl.isBrakeHolding(player)) {
				input.leftImpulse = 0.0F;
				input.forwardImpulse = 0.0F;
				return;
			}
			// A / D 只转身体（AlpineSkiControl.turnBody），横向分量在这里清掉；前后分量按 δ = 身体朝向 − 视角
			// 旋到视角坐标系 —— 原版是按视角解释输入的，转完之后 W / S 就是沿身体前后走
			// （身体转过身后按 W 仍朝身体前方溜，而不是朝镜头前方）。δ = 0 时退化成 (0, move.y)。
			// F(身体) = cos δ·F(视角) − sin δ·L(视角)：所以输入写成 (−y·sin δ, y·cos δ)。
			float delta = (AlpineSkiControl.bodyYaw(player.getId(), player.getYRot(), true) - player.getYRot())
					* Mth.DEG_TO_RAD;
			input.leftImpulse = -moveY * Mth.sin(delta);
			input.forwardImpulse = moveY * Mth.cos(delta);
			return;
		}
		// ——— 单板刹车（反向侧压）：输入整份清零，与双板同一口径 ———
		// 不清零的话原版 travel 每 tick 会按「反向的侧移输入」把人往反方向推，同一 tick 就把
		// SkisClient#tickBrakeAfterTravel 写的比例衰减速度碾到底 —— 这正是「一 tick 就停」的来源
		// （双板那边同一处境在上面清零，所以双板是缓停）。清零之后速度只由那条斜坡写。
		// <b>顺序与 26.2 一致：先清零、再判越肩</b> —— 越肩视角下也要清（那条路的输入只会按身体朝向重算方向，
		// 清成 0 之后仍是 0），否则越肩开着时单板的刹车照样会被原版输入碾掉。
		if (SnowboardControl.isBrakingInput(player, SkisClient.keysOf(player), true)) {
			input.leftImpulse = 0.0F;
			input.forwardImpulse = 0.0F;
			return;
		}
		// ——— 单板：越肩视角开着就原样交回（1.20.1 没有 LocalPlayer#modifyInput，见类 javadoc 的已知限制） ———
		if (ShoulderSurfingCompat.isActive()) {
			return;
		}
		if (moveX == 0.0F) {
			// 前后（以及没按方向键）一律不动
			input.leftImpulse = 0.0F;
			input.forwardImpulse = 0.0F;
			return;
		}
		// L(身体朝向) = cos δ·L(视角) + sin δ·F(视角)，δ = 身体朝向 − 视角；
		// 所以把输入写成 (x·cos δ, x·sin δ)，原版就会把「按 A/D」解释成沿身体左右。
		float delta = (SnowboardControl.bodyYaw(player.getId(), player.getYRot(), true) - player.getYRot())
				* Mth.DEG_TO_RAD;
		input.leftImpulse = moveX * Mth.cos(delta);
		input.forwardImpulse = moveX * Mth.sin(delta);
	}
}
