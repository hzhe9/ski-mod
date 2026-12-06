package com.hzhe9.skis.mixin;

import com.hzhe9.skis.SkisMod;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.PowderSnowBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * <b>穿本模组滑雪板 / 单板踩细雪「不陷下去」—— 和皮革靴走同一条原版通道；另外补一条
 * 「一格高的细雪能滑上去」。</b>
 *
 * <p>原版 {@code PowderSnowBlock#getCollisionShape} 的判定链条（{@code javap -c} 回读
 * {@code minecraft-merged.jar}）：
 *
 * <pre>{@code
 * ctx.isPlacement() || !(ctx instanceof EntityCollisionContext) || entity == null  → Shapes.empty()
 * entity.fallDistance > 2.5                                                     → FALLING_COLLISION_SHAPE（摔下来会陷）
 * entity instanceof FallingBlockEntity                                          → Shapes.block()
 * !canEntityWalkOnPowderSnow(entity)                                            → Shapes.empty()   ← 掏空
 * !ctx.isAbove(Shapes.block(), pos, false) || ctx.isDescending()                 → Shapes.empty()
 * 否则                                                                          → Block.getCollisionShape(...) = Shapes.block()
 * }</pre>
 *
 * <p>而 {@code canEntityWalkOnPowderSnow(Entity)} 只对两种情况返回 true：
 * {@code EntityTypeTags.POWDER_SNOW_WALKABLE_MOBS}（兔子 / 狐狸 / 末影螨等）
 * 或脚上 {@code Items.LEATHER_BOOTS}（身份比较 {@code stack.is(Items.LEATHER_BOOTS)}）。
 *
 * <p>所以「像皮革靴一样站在雪面上」<b>不需要</b>自己写碰撞 / 抬升 / 速度旁路：只要让这个方法对
 * 「脚上是本模组板」的实体返回 true，上面那条链条剩下的部分（{@code isAbove} / {@code isDescending} /
 * 摔落 > 2.5 格仍然陷）全按原版走。{@code getCollisionShape} 在服务端与客户端各算一次，
 * 两端都读同一个静态方法，所以这处改在<b>通用</b> mixin（{@code skis.mixins.json}），不是 client mixin。
 *
 * <p>只在 HEAD 追加一条「是穿板的 living entity」就返回 true，其余情况原样放行（{@code require = 1}
 * 由 mixin json 的 {@code defaultRequire} 保证：目标方法改名 / 消失时启动就报错，不会静默失效）。
 *
 * <p>不改注册 id、不改资源、不动存档：纯碰撞判定。
 *
 * <h2>第二个注入：{@code skis$stepUpOntoPowderSnow}（RETURN）—— 一格高的细雪当普通地面</h2>
 *
 * <p><b>要解决的问题</b>：上面那条 HEAD 注入让穿板玩家「站得住」雪面，但只解决「已经在雪面上」。
 * 迎面碰到<b>比脚底高一格</b>的细雪时，原版 {@code isAbove(Shapes.block(), pos, false)} 为假
 * （玩家身体没有跨在方块格上方），于是 {@code getCollisionShape} 仍返回 {@code Shapes.empty()} ——
 * 那格雪<b>没有碰撞面</b>，原版 step-up 根本看不见它，人就直直撞进去、既不抬升也不减速。
 * 皮革靴 / 兔子也是同一个现象（原版就不支持走上细雪台阶）。
 *
 * <p><b>为什么用 RETURN 补形状，而不是把整个 {@code getCollisionShape} 重写一遍</b>：原版那三条分支
 * （{@code fallDistance > 2.5} 给 {@code FALLING_COLLISION_SHAPE}、{@code isAbove} 判「身体在格子上方」、
 * {@code isDescending} 判「按住 shift 下沉」）都是必须原样保留的语义 —— 摔下来要能陷进雪里缓冲、
 * 按住 shift 要能沉下去。RETURN 注入只在<b>原版已经给出空形状</b>（{@code shape.isEmpty()}）时补一刀，
 * 实心 / 摔落形状一律 {@code return} 不动，所以原版那三条分支一个字都没被改写，
 * 未来 Mojang 改这条链也不会被我们挡住（只是补丁可能不再命中，{@code defaultRequire} 会报出来）。
 *
 * <p><b>为什么必须有「身体水平投影与本格不相交」这一条</b>：如果玩家已经<b>陷在雪里</b>（脚在方块内部、
 * 或正站在雪面上），这时补成实心形状，下一 tick 原版碰撞解算会把人<b>往上顶出来</b> ——
 * 表现为站着站着突然弹一下、或者从雪里被挤到雪面上。所以只有「身体水平范围与这一格完全错开」
 * （即人还在格子外面、正朝它滑过去）才补；一旦压进格子里就交回原版，靠 HEAD 那条
 * （{@code canEntityWalkOnPowderSnow} 为 true）拿到正常实心形状。
 *
 * <p><b>为什么走原版 step-up 而不是自己写抬升</b>：补出实心形状之后，{@code Entity#move} 的
 * 碰撞解算会自然发现「前方这一格比脚底高 ≤ {@code maxUpStep}」，按原版那条
 * {@code collectCandidateStepUpHeights} / 台阶抬升逻辑把人抬上去 —— 抬升高度、抬升时的速度损失、
 * 客户端预测与服务端的同步全部沿用原版。自己写 {@code setPos} 抬升会与客户端预测打架
 * （26.2 位置是客户端权威、1.20.1 是移动预测），还会绕过原版对「头顶有方块时不许抬」的检查。
 * 穿板时 {@code maxUpStep} 已被 {@code SkiGlide} 写成 1.0 格（26.2 走属性 {@code Attributes.STEP_HEIGHT}、
 * 1.20.1 走 {@code setMaxUpStep}），所以正好够一格高的细雪。
 *
 * <p>补形状还有三道闸门，都是为了「别把原版该陷的情形也补上」：
 * <ul>
 *   <li>{@code entity.fallDistance > 2.5} → 不补（摔下来照旧陷进雪里缓冲）；</li>
 *   <li>{@code entityContext.isDescending()} → 不补（按住 shift 下沉照旧）；</li>
 *   <li>顶面不在「脚底往上一格」以内（{@code gap <= 0} 或 {@code gap > maxUpStep}）→ 不补
 *       （雪底下的方块、头顶的雪都不管）。</li>
 * </ul>
 */
@Mixin(PowderSnowBlock.class)
public abstract class PowderSnowWalkMixin {
	@Inject(method = "canEntityWalkOnPowderSnow", at = @At("HEAD"), cancellable = true)
	private static void skis$boardWalksOnPowderSnow(Entity entity, CallbackInfoReturnable<Boolean> cir) {
		if (!(entity instanceof LivingEntity living)) {
			return;   // 非生物（船 / 掉落物 / 漏斗矿车…）：原版
		}
		if (!SkisMod.isSkiFeet(living.getItemBySlot(EquipmentSlot.FEET))) {
			return;   // 脚上不是本模组的板：原版（皮革靴 / 行走生物标签照旧生效）
		}
		cir.setReturnValue(true);   // 穿板 = 与皮革靴同路：站得住雪面、getCollisionShape 给 Shapes.block()
	}

	/**
	 * <b>穿板时可滑上「一格高」的细雪</b>：原版判成空形状的情形补成实心，交给原版 step-up 抬升。
	 *
	 * <p>{@code getCollisionShape} 是实例方法（不是静态），所以这里也不写 {@code static}。
	 * 只在 {@code @At("RETURN")} 上补，且原形状非空时立刻返回 —— 见类 javadoc 的三条理由。
	 */
	@Inject(
			method = "getCollisionShape(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
			at = @At("RETURN"), cancellable = true)
	private void skis$stepUpOntoPowderSnow(BlockState state, BlockGetter level, BlockPos pos,
			CollisionContext context, CallbackInfoReturnable<VoxelShape> cir) {
		VoxelShape shape = cir.getReturnValue();
		if (shape == null || !shape.isEmpty()) {
			return;   // 原版已经给了实心（站在雪面上）或摔落形状（fallDistance > 2.5）：一律不动
		}
		if (!(context instanceof EntityCollisionContext entityContext)) {
			return;
		}
		Entity entity = entityContext.getEntity();
		if (!(entity instanceof LivingEntity living)) {
			return;
		}
		if (!SkisMod.isSkiFeet(living.getItemBySlot(EquipmentSlot.FEET))) {
			return;   // 没穿本模组的板：原版行为（陷进去 / 皮革靴照旧）
		}
		if (entity.fallDistance > 2.5D) {
			return;   // 摔下来照旧陷进雪里缓冲
		}
		if (entityContext.isDescending()) {
			return;   // 按住 shift 下沉照旧
		}
		double gap = (pos.getY() + 1.0D) - entity.getY();
		if (gap <= 0.0D || gap > entity.maxUpStep() + 1.0E-4D) {
			return;   // 顶面不在「脚底往上一格」以内：不补（雪底下的方块、头顶的雪都不管）
		}
		AABB box = entity.getBoundingBox();
		double eps = 1.0E-4D;
		if (box.maxX > pos.getX() + eps && box.minX < pos.getX() + 1.0D - eps
				&& box.maxZ > pos.getZ() + eps && box.minZ < pos.getZ() + 1.0D - eps) {
			return;   // 身体水平投影已经压在方块格里（站在雪面上 / 陷在雪里）：不补，避免被顶出来
		}
		cir.setReturnValue(Shapes.block());
	}
}
