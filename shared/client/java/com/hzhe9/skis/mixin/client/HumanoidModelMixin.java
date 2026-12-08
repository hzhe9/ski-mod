package com.hzhe9.skis.mixin.client;

import com.hzhe9.skis.AlpineSkiControl;
import com.hzhe9.skis.SkiAir;
import com.hzhe9.skis.SkisMod;
import com.hzhe9.skis.client.SkiStance;
import com.hzhe9.skis.client.SkiState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HumanoidModel.class)
public abstract class HumanoidModelMixin {
	private static final float LEG_PIVOT_Y = 12.0F;
	private static final float ROW_CENTER = -0.35F;
	private static final float ROW_AMPLITUDE = 0.95F;
	private static final float ARM_TOP = ROW_CENTER - ROW_AMPLITUDE;
	private static final float ARM_REST = -0.55F;
	private static final float RAISE_FRACTION = 0.25F;
	private static final float ARM_BOTTOM = ROW_CENTER + ROW_AMPLITUDE;
	private static final float DOWN_FRACTION = 0.6F;
	private static final float ARM_OUTWARD_ROLL = 0.10F;
	private static final float FREE_ARM_XROT = 0.0F;
	private static final float FREE_ARM_ROLL = 0.28F;
	private static final float SKI_FREE_ARM_XROT = -0.25F;
	private static final float SKI_FREE_ARM_ROLL = 0.28F;

	private boolean skis$armorLegsHidden;

	@Unique
	private boolean skis$warnedMissingThigh;

	@Unique
	private boolean skis$upperBodyRolled;

	private static final float ARM_PIVOT_X = 5.0F;
	private static final float SHOULDER_Y = 2.0F;
	private static final float WAIST_Y = 12.0F;

	@Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
	private void skis$applyGlideStance(LivingEntity entity, float limbSwing, float limbSwingAmount,
			float ageInTicks, float netHeadYaw, float headPitch, CallbackInfo ci) {
		HumanoidModel<?> self = (HumanoidModel<?>) (Object) this;
		LivingEntity living = entity;

		boolean stance = SkisMod.isSkiFeet(living.getItemBySlot(EquipmentSlot.FEET))
				&& !living.isVisuallySwimming() && !living.isFallFlying() && !living.isPassenger();
		int entityId = entity.getId();
		float airBlend = entityId >= 0 ? SkiAir.airPoseBlend(entityId) : 0.0F;
		boolean board = living.getItemBySlot(EquipmentSlot.FEET).getItem() == SkisMod.SNOWBOARD;
		float lean = stance && !board && entityId >= 0 ? AlpineSkiControl.turnLean(entityId) : 0.0F;
		float turn = living.isCrouching() ? 0.0F : lean;
		boolean legTilt = stance && !board && !living.isCrouching() && entityId >= 0;
		float rightTilt = legTilt ? AlpineSkiControl.legTiltRadians(entityId, true) : 0.0F;
		float leftTilt = legTilt ? AlpineSkiControl.legTiltRadians(entityId, false) : 0.0F;
		float rightBend = legTilt ? AlpineSkiControl.legBendScale(entityId, true) : 1.0F;
		float leftBend = legTilt ? AlpineSkiControl.legBendScale(entityId, false) : 1.0F;
		skis$applyUpperBodyRoll(self, turn * rollRadians());
		skis$poseLegSplit(self, stance, airBlend, rightTilt, leftTilt, rightBend, leftBend);
		if (!stance) {
			return;
		}

		if (board) {
			placeLeg(self.rightLeg, -SkiStance.BOARD_LEG_SPREAD, 0.0F);
			placeLeg(self.leftLeg, SkiStance.BOARD_LEG_SPREAD, 0.0F);
		} else {
			placeLeg(self.rightLeg, -SkiStance.legOffsetX(), rightTilt);
			placeLeg(self.leftLeg, SkiStance.legOffsetX(), leftTilt);
		}

		if (!living.isUsingItem()) {
			float armRot = ARM_REST;
			if (entity == Minecraft.getInstance().player) {
				int left = SkiState.swingLeft(entity.getId());
				if (left > 0) {
					float progress = (SkiState.swingTicks() - left) / (float) SkiState.swingTicks();   // 0 → 1
					float downEnd = RAISE_FRACTION + (1.0F - RAISE_FRACTION) * DOWN_FRACTION;
					if (progress < RAISE_FRACTION) {
						float t = progress / RAISE_FRACTION;
						armRot = Mth.lerp(t * t * (3.0F - 2.0F * t), ARM_REST, ARM_TOP);
					} else if (progress < downEnd) {
						float t = (progress - RAISE_FRACTION) / (downEnd - RAISE_FRACTION);
						armRot = Mth.lerp(t * t, ARM_TOP, ARM_BOTTOM);
					} else {
						float t = (progress - downEnd) / (1.0F - downEnd);
						armRot = Mth.lerp(t * t * (3.0F - 2.0F * t), ARM_BOTTOM, ARM_REST);
					}
				}
			}
			if (living.getMainHandItem().getItem() == SkisMod.SKI_POLE) {
				poseArm(self.rightArm, armRot, ARM_OUTWARD_ROLL);
			} else {
				poseArm(self.rightArm, freeArmXrot(board), freeArmRoll(board));
			}
			if (living.getOffhandItem().getItem() == SkisMod.SKI_POLE) {
				poseArm(self.leftArm, armRot, -ARM_OUTWARD_ROLL);
			} else {
				poseArm(self.leftArm, freeArmXrot(board), -freeArmRoll(board));
			}
		}

		if (!living.isCrouching()) {
			self.body.xRot = Mth.lerp(airBlend, SkiStance.SQUAT_BODY_LEAN, SkiStance.SQUAT_BODY_LEAN_AIR);
			self.head.xRot = SkiStance.SQUAT_HEAD_PITCH;
		}
	}

	private void skis$poseLegSplit(HumanoidModel<?> self, boolean stance, float airBlend,
			float rightTilt, float leftTilt, float rightBend, float leftBend) {
		if (!stance) {
			self.rightLeg.zRot = 0.0F;
			self.leftLeg.zRot = 0.0F;
		}
		ModelPart thigh = thighOf(self.rightLeg);
		if (thigh != null) {
			self.rightLeg.skipDraw = stance;
			self.leftLeg.skipDraw = stance;
			poseThigh(thigh, stance, airBlend, rightBend);
			poseThigh(thighOf(self.leftLeg), stance, airBlend, leftBend);
			if (self instanceof PlayerModel playerModel) {
				playerModel.leftPants.skipDraw = stance;
				playerModel.rightPants.skipDraw = stance;
			}
			return;
		}
		if (!stance) {
			if (this.skis$armorLegsHidden) {
				self.leftLeg.visible = true;
				self.rightLeg.visible = true;
				this.skis$armorLegsHidden = false;
			}
			return;
		}
		if (self instanceof PlayerModel && !this.skis$warnedMissingThigh) {
			this.skis$warnedMissingThigh = true;
			SkisMod.LOGGER.warn("[skis] 玩家模型的腿上找不到「大腿子部件」（部件名 \"{}\"）—— 滑雪站姿会退化成"
					+ "「整条腿藏起来」。检查 PlayerModelThighMixin 是否还在 skis.client.mixins.json 里、"
					+ "以及它挂的部件名是否等于 SkiStance.THIGH_PART。", SkiStance.THIGH_PART);
		}
		self.leftLeg.visible = false;
		self.rightLeg.visible = false;
		this.skis$armorLegsHidden = true;
	}

	private static boolean isLocal(LivingEntity entity) {
		return entity == Minecraft.getInstance().player;
	}

	private static ModelPart thighOf(ModelPart leg) {
		return leg.hasChild(SkiStance.THIGH_PART) ? leg.getChild(SkiStance.THIGH_PART) : null;
	}

	private static void poseThigh(ModelPart thigh, boolean stance, float airBlend, float bendScale) {
		thigh.visible = stance;
		if (!stance) {
			thigh.xRot = 0.0F;
			thigh.zRot = 0.0F;
			return;
		}
		thigh.xRot = Mth.lerp(airBlend, SkiStance.SQUAT_LEG_TILT, SkiStance.SQUAT_LEG_TILT_AIR) * bendScale;
		thigh.zRot = 0.0F;
	}

	private static float rollRadians() {
		return AlpineSkiControl.turnRollRadians();
	}

	private void skis$applyUpperBodyRoll(HumanoidModel<?> self, float roll) {
		if (roll == 0.0F) {
			if (!this.skis$upperBodyRolled) {
				return;
			}
			self.body.x = 0.0F;
			self.body.y = 0.0F;
			self.body.zRot = 0.0F;
			self.head.x = 0.0F;
			self.head.y = 0.0F;
			self.head.zRot = 0.0F;
			self.rightArm.x = -ARM_PIVOT_X;
			self.rightArm.y = SHOULDER_Y;
			self.leftArm.x = ARM_PIVOT_X;
			self.leftArm.y = SHOULDER_Y;
			this.skis$upperBodyRolled = false;
			return;
		}
		float cos = Mth.cos(roll);
		float sin = Mth.sin(roll);
		float shiftX = WAIST_Y * sin;
		float shiftY = WAIST_Y * (1.0F - cos);
		self.body.x = shiftX;
		self.body.y = shiftY;
		self.body.zRot = roll;
		self.head.x = shiftX;
		self.head.y = shiftY;
		self.head.zRot = roll;
		float dy = SHOULDER_Y - WAIST_Y;
		self.rightArm.x = -ARM_PIVOT_X * cos - dy * sin;
		self.rightArm.y = WAIST_Y - ARM_PIVOT_X * sin + dy * cos;
		self.leftArm.x = ARM_PIVOT_X * cos - dy * sin;
		self.leftArm.y = WAIST_Y + ARM_PIVOT_X * sin + dy * cos;
		this.skis$upperBodyRolled = true;
	}

	private static float freeArmXrot(boolean board) {
		return board ? FREE_ARM_XROT : SKI_FREE_ARM_XROT;
	}

	private static float freeArmRoll(boolean board) {
		return board ? FREE_ARM_ROLL : SKI_FREE_ARM_ROLL;
	}

	private static void poseArm(ModelPart arm, float xRot, float zRot) {
		arm.xRot = xRot;
		arm.yRot = 0.0F;
		arm.zRot = zRot;
	}

	private static void placeLeg(ModelPart leg, float x, float zRot) {
		leg.x = x;
		leg.y = LEG_PIVOT_Y;
		leg.z = 0.0F;
		leg.xRot = 0.0F;
		leg.yRot = 0.0F;
		leg.zRot = zRot;
	}

}
