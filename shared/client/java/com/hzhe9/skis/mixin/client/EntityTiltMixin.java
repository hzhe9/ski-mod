package com.hzhe9.skis.mixin.client;

import com.hzhe9.skis.SkiAir;
import com.hzhe9.skis.SkisMod;
import com.hzhe9.skis.SnowboardControl;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 单板：按 W / S 时整个人连同脚上的板一起前倾 / 后仰。
 *
 * <p>1.20.1 没有 render state：{@code setupRotations} 直接拿到实体本身，座椅 / 骑乘等语义由原版先处理好，
 * TAIL 时 poseStack 已定位到实体（原点＝脚底）且护甲层还没画 —— 板也在这里一起转。
 *
 * <p>绕局部 X 轴（玩家左右轴）＝前后倾；局部 +z 指向玩家背后，所以负角 = 前倾（W）。
 */
@Mixin(LivingEntityRenderer.class)
public abstract class EntityTiltMixin {
	@Inject(method = "setupRotations", at = @At("TAIL"))
	private void skis$boardTilt(LivingEntity entity, PoseStack poseStack, float ageInTicks,
			float rotationYaw, float partialTick, CallbackInfo ci) {
		if (!(entity instanceof Player player)) {
			return;
		}
		ItemStack feet = player.getItemBySlot(EquipmentSlot.FEET);
		if (!SkisMod.isSkiFeet(feet)) {
			return;
		}
		if (feet.getItem() == SkisMod.SNOWBOARD) {
			// 单板 W / S 的前后倾（双板没有这一项）
			float tilt = SnowboardControl.tiltValue(player.getId(), true);
			if (tilt != 0.0F) {
				poseStack.mulPose(Axis.XP.rotationDegrees(-tilt * SnowboardControl.tiltDegrees()));
			}
		}
		// 后空翻：整个人 + 板一起，绕腰部高度向后翻
		float flip = SkiAir.angleDegrees(player.getId(), partialTick);
		if (flip == 0.0F) {
			return;
		}
		poseStack.translate(0.0D, SkiAir.FLIP_PIVOT_HEIGHT, 0.0D);
		poseStack.mulPose(Axis.XP.rotationDegrees(flip));
		poseStack.translate(0.0D, -SkiAir.FLIP_PIVOT_HEIGHT, 0.0D);
	}
}
