package com.hzhe9.skis.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.hzhe9.skis.SkisMod;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

public class BoardArmorRenderer {
	private final Model<HumanoidRenderState> boardModel;
	private final Identifier baseTexture;
	private final String itemModelPrefix;
	private final String textureBase;

	public BoardArmorRenderer(Model<HumanoidRenderState> boardModel, Identifier baseTexture,
			String itemModelPrefix, String textureBase) {
		this.boardModel = boardModel;
		this.baseTexture = baseTexture;
		this.itemModelPrefix = itemModelPrefix;
		this.textureBase = textureBase;
	}

	public void render(
			PoseStack poseStack,
			SubmitNodeCollector collector,
			ItemStack itemStack,
			HumanoidRenderState state,
			EquipmentSlot slot,
			int lightCoords,
			HumanoidModel<HumanoidRenderState> humanoidModel
	) {
		if (slot != EquipmentSlot.FEET) {
			return;
		}
		collector.order(0).submitModel(
				this.boardModel,
				state,
				poseStack,
				this.boardModel.renderType(this.textureFor(itemStack)),
				lightCoords,
				OverlayTexture.NO_OVERLAY,
				-1,
				null,
				state.outlineColor,
				null
		);
	}

	public Model<HumanoidRenderState> model() {
		return this.boardModel;
	}

	public Identifier textureFor(ItemStack stack) {
		Identifier model = stack.get(DataComponents.ITEM_MODEL);
		if (model == null
				|| !SkisMod.MOD_ID.equals(model.getNamespace())
				|| !model.getPath().startsWith(this.itemModelPrefix)) {
			return this.baseTexture;
		}
		String suffix = model.getPath().substring(this.itemModelPrefix.length());
		if (suffix.isEmpty()) {
			return this.baseTexture;
		}
		return Identifier.fromNamespaceAndPath(
				SkisMod.MOD_ID, "textures/entity/" + this.textureBase + suffix + ".png");
	}
}
