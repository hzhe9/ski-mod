package com.hzhe9.skis.mixin;

import com.hzhe9.skis.SkisMod;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * <b>穿板时不许开始鞘翅滑翔</b>。
 *
 * <p>1.20.1 没有 {@code Player#canGlide()}（那是后来的版本），门槛方法在这里叫
 * {@code tryToStartFallFlying()}：返回 false 就进不了滑翔状态。
 *
 * <p>已知差异：已经在飞、再穿板这一种情况拦不住（1.20.1 每 tick 的 {@code updateFallFlying}
 * 看的是胸甲能不能飞，脚上的板它不看）。要拦得再补一个 {@code updateFallFlying} 的注入。
 */
@Mixin(Player.class)
public abstract class PlayerGlideMixin {
	@Inject(method = "tryToStartFallFlying()Z", at = @At("HEAD"), cancellable = true)
	private void skis$noGlideWhenBoarded(CallbackInfoReturnable<Boolean> cir) {
		Player self = (Player) (Object) this;
		if (SkisMod.isSkiFeet(self.getItemBySlot(EquipmentSlot.FEET))) {
			cir.setReturnValue(false);
		}
	}
}
