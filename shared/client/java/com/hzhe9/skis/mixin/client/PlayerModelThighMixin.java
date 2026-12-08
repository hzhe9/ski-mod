package com.hzhe9.skis.mixin.client;

import com.hzhe9.skis.client.SkiStance;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.model.player.PlayerModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerModel.class)
public abstract class PlayerModelThighMixin {

	private static final float BOOT_TOP_Y = 6.0F;
	private static final float THIGH_HEIGHT = 6.0F;
	private static final float PANTS_GROW = 0.25F;

	@Inject(method = "createMesh", at = @At("RETURN"))
	private static void skis$addThigh(CubeDeformation deformation, boolean slim,
			CallbackInfoReturnable<MeshDefinition> cir) {
		PartDefinition root = cir.getReturnValue().getRoot();
		addThigh(root.getChild("left_leg"), 16, 48, 0, 48);
		addThigh(root.getChild("right_leg"), 0, 16, 0, 32);
	}

	private static void addThigh(PartDefinition leg, int skinU, int skinV, int pantsU, int pantsV) {
		CubeListBuilder cubes = CubeListBuilder.create()
				.texOffs(skinU, skinV)
				.addBox(-2.0F, -THIGH_HEIGHT, -2.0F, 4.0F, THIGH_HEIGHT, 4.0F)
				.texOffs(pantsU, pantsV)
				.addBox(-2.0F, -THIGH_HEIGHT, -2.0F, 4.0F, THIGH_HEIGHT, 4.0F, new CubeDeformation(PANTS_GROW));
		leg.addOrReplaceChild(SkiStance.THIGH_PART, cubes, PartPose.offset(0.0F, BOOT_TOP_Y, 0.0F));
	}
}
