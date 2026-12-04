package com.hzhe9.skis.mixin;

import com.hzhe9.skis.SkisMod;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.PowderSnowBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * <b>穿板玩家「站在细雪面上」而不是陷进去</b>：给原版判据
 * {@link PowderSnowBlock#canEntityWalkOnPowderSnow(Entity)} 补一条「脚上是本模组的板」。
 *
 * <p><b>为什么只改这一个方法就够</b>：1.20.1 的细雪是不是「实心地面」完全由它决定 ——
 * {@code PowderSnowBlock#getCollisionShape} 反正只做两件事：
 * <ul>
 *   <li>判据为真 → 返回 {@code Shapes.block()}（整块实心）；</li>
 *   <li>判据为假 → 返回细雪那 0.9 格高的 {@code FALLING_COLLISION_SHAPE}，玩家一路沉到方块底部
 *       （{@code entityInside} 再把水平 / 竖直速度乘 0.9 / 0.25，就是「陷进去 + 减速」）。</li>
 * </ul>
 * 原版判据自己只看两样：{@code EntityTypeTags.POWDER_SNOW_WALKABLE_MOBS}（兔子 / 狐狸 / 末影螨…）
 * 与「脚上是 {@code Items.LEATHER_BOOTS}」。所以这里做的是<b>同一件事</b>：把「穿板」也算进
 * 「能在细雪上走」的那一类，碰撞形状随之整块实心，人自然站在雪面上，滑行物理照常跑
 * （上一轮那套「细雪里把所有写速度的地方整段跳过」的旁路已整体撤销，见 54dadde）。
 *
 * <p><b>为什么是 static 注入</b>：1.20.1 里这个方法是 {@code public static}（javap 核对：
 * {@code public static boolean canEntityWalkOnPowderSnow(net.minecraft.world.entity.Entity)}），
 * 所以 handler 也必须 {@code static}，取消返回值用 {@code CallbackInfoReturnable<Boolean>}。
 *
 * <p><b>为什么判「脚上是不是本模组的板」而不是判穿板玩家的其它状态</b>：这个判据会被
 * 服务端 / 客户端两边的碰撞计算各调一次（{@code CollisionGetter#getBlockCollisions}），两端都得
 * 得到同一个答案；脚上的物品是两端都有的事实，而「是不是在滑行」（创造飞行 / 旁观）只有玩家状态里
 * 才有，且飞行时人也不会站在细雪上。这里仍走 {@link SkisMod#isSkiFeet} 这一个既有入口
 * （双板 / 单板都算），不新开第二份物品判定。
 */
@Mixin(PowderSnowBlock.class)
public abstract class PowderSnowBlockMixin {

	/**
	 * 穿板玩家（任意一块板）踩在细雪上时直接返回 {@code true}。
	 *
	 * <p>只对 {@link LivingEntity} 生效 —— 物品槽这个概念只有生物有；其它实体（掉落物 / 船…）
	 * 原样交回原版判据。
	 */
	@Inject(method = "canEntityWalkOnPowderSnow", at = @At("HEAD"), cancellable = true)
	private static void skis$walkOnPowderSnowWithBoard(Entity entity, CallbackInfoReturnable<Boolean> cir) {
		if (entity instanceof LivingEntity living
				&& SkisMod.isSkiFeet(living.getItemBySlot(EquipmentSlot.FEET))) {
			cir.setReturnValue(true);
		}
	}
}
