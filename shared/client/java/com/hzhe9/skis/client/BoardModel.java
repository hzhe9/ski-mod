package com.hzhe9.skis.client;

import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.RenderType;

abstract class BoardModel extends Model {
	static final float BOARD_TOP = 23.0F;

	final ModelPart root;

	BoardModel(ModelPart root) {
		super(RenderType::entityCutout);
		this.root = root;
	}

	@Override
	public void renderToBuffer(com.mojang.blaze3d.vertex.PoseStack poseStack,
			com.mojang.blaze3d.vertex.VertexConsumer buffer,
			int packedLight, int packedOverlay, float red, float green, float blue, float alpha) {
		this.root.render(poseStack, buffer, packedLight, packedOverlay, red, green, blue, alpha);
	}

	static void addBoot(PartDefinition parent, String name, float x) {
		parent.addOrReplaceChild(name,
				CubeListBuilder.create().texOffs(0, 0).addBox(-2.0F, 18.0F, -2.0F, 4.0F, 6.0F, 4.0F),
				PartPose.offset(x, 0.0F, 0.05F));
	}

	static LayerDefinition layer(MeshDefinition mesh) {
		return LayerDefinition.create(mesh, 128, 32);
	}
}
