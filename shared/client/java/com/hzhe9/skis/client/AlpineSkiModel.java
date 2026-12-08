package com.hzhe9.skis.client;

import com.hzhe9.skis.AlpineSkiControl;
import com.hzhe9.skis.SkisMod;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

public class AlpineSkiModel extends BoardModel {
	public static final ModelLayerLocation LAYER =
			new ModelLayerLocation(new ResourceLocation(SkisMod.MOD_ID, "ski_board"), "main");
	public static final ResourceLocation TEXTURE =
			new ResourceLocation(SkisMod.MOD_ID, "textures/entity/ski_board.png");

	private static final float HIP_Y = 12.0F;

	private final ModelPart skiRight;
	private final ModelPart skiLeft;

	public AlpineSkiModel(ModelPart root) {
		super(root);
		this.skiRight = root.getChild("ski_right");
		this.skiLeft = root.getChild("ski_left");
	}

	public static LayerDefinition createLayerDefinition() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		addSki(root, "right", -SkiStance.legOffsetX());
		addSki(root, "left", SkiStance.legOffsetX());
		return layer(mesh);
	}

	public void applyStance(LivingEntity entity) {
		boolean stance = !entity.isVisuallySwimming() && !entity.isFallFlying() && !entity.isPassenger();
		if (!stance || entity.isCrouching()) {
			setLegTilt(0.0F, 0.0F);
			return;
		}
		setLegTilt(
				AlpineSkiControl.legTiltRadians(entity.getId(), true),
				AlpineSkiControl.legTiltRadians(entity.getId(), false));
	}

	public void setLegTilt(float rightRadians, float leftRadians) {
		this.skiRight.zRot = rightRadians;
		this.skiLeft.zRot = leftRadians;
	}

	private static void addSki(PartDefinition root, String side, float x) {
		PartDefinition ski = root.addOrReplaceChild("ski_" + side, CubeListBuilder.create(),
				PartPose.offset(x, HIP_Y, 0.0F));
		ski.addOrReplaceChild("boot_" + side,
				CubeListBuilder.create().texOffs(0, 0).addBox(-2.0F, 18.0F - HIP_Y, -2.0F, 4.0F, 6.0F, 4.0F),
				PartPose.offset(0.0F, 0.0F, 0.05F));
		ski.addOrReplaceChild("board_" + side,
				CubeListBuilder.create().texOffs(20, 0)
						.addBox(-1.5F, BOARD_TOP - HIP_Y, -12.0F, 3.0F, 1.0F, 24.0F),
				PartPose.ZERO);
		ski.addOrReplaceChild("tip_" + side,
				CubeListBuilder.create().texOffs(20, 26)
						.addBox(-1.5F, 22.3F - HIP_Y, -14.0F, 3.0F, 1.0F, 2.0F),
				PartPose.ZERO);
	}
}
