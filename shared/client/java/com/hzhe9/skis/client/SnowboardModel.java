package com.hzhe9.skis.client;

import com.hzhe9.skis.SkisMod;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.resources.Identifier;

public class SnowboardModel extends BoardModel {
	public static final ModelLayerLocation LAYER =
			new ModelLayerLocation(Identifier.fromNamespaceAndPath(SkisMod.MOD_ID, "snowboard"), "main");
	public static final Identifier TEXTURE =
			Identifier.fromNamespaceAndPath(SkisMod.MOD_ID, "textures/entity/snowboard.png");

	public SnowboardModel(ModelPart root) {
		super(root);
	}

	public static LayerDefinition createLayerDefinition() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();

		PartDefinition board = root.addOrReplaceChild("snowboard",
				CubeListBuilder.create(), PartPose.rotation(0.0F, SkiStance.BOARD_YAW_RAD, 0.0F));

		board.addOrReplaceChild("deck",
				CubeListBuilder.create().texOffs(20, 0).addBox(-2.88F, BOARD_TOP, -11.0F, 5.76F, 1.0F, 22.0F),
				PartPose.ZERO);
		board.addOrReplaceChild("tip",
				CubeListBuilder.create().texOffs(90, 0).addBox(-2.88F, 22.3F, -13.0F, 5.76F, 1.0F, 2.0F),
				PartPose.ZERO);
		board.addOrReplaceChild("tail",
				CubeListBuilder.create().texOffs(90, 4).addBox(-2.88F, 22.3F, 11.0F, 5.76F, 1.0F, 2.0F),
				PartPose.ZERO);
		addBoot(root, "boot_left", SkiStance.BOARD_LEG_SPREAD);
		addBoot(root, "boot_right", -SkiStance.BOARD_LEG_SPREAD);
		return layer(mesh);
	}
}
