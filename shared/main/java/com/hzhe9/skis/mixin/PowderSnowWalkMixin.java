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
 * <b>穿本模组滑雪板 / 单板踩细雪「不陷下去」—— 和皮革靴走同一条原版通道。</b>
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
}
