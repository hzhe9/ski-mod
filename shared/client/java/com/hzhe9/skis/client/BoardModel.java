package com.hzhe9.skis.client;

import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.RenderType;

/**
 * 两块板模型（双板 {@link AlpineSkiModel}、单板 {@link SnowboardModel}）共用的骨架。
 *
 * <p>1.20.1 没有 render state（那是 1.21.2 之后才有的），模型直接按 {@link LivingEntity} 摆姿势。
 */
abstract class BoardModel extends Model {
	/** 板身与翘头在模型空间里的 y 值（板顶面高度；鞋底在 24）。 */
	static final float BOARD_TOP = 23.0F;

	/** 模型根节点（1.20.1 的 {@link Model} 不保存它，由子类自己拿住）。 */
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

	/** 加一只雪鞋：{@code -2 … 2} 见方、{@code y 18 … 24}（正好顶到鞋底），贴图 {@code texOffs(0, 0)}。 */
	static void addBoot(PartDefinition parent, String name, float x) {
		parent.addOrReplaceChild(name,
				CubeListBuilder.create().texOffs(0, 0).addBox(-2.0F, 18.0F, -2.0F, 4.0F, 6.0F, 4.0F),
				PartPose.offset(x, 0.0F, 0.05F));
	}

	/** 收尾：按两块板共用的贴图布局（128 × 32 像素）建图层定义。 */
	static LayerDefinition layer(MeshDefinition mesh) {
		return LayerDefinition.create(mesh, 128, 32);
	}
}
