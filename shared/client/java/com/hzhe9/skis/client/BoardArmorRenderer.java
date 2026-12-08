package com.hzhe9.skis.client;

import com.hzhe9.skis.registry.ModItems;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

public class BoardArmorRenderer {
	private final Model boardModel;
	private final ResourceLocation baseTexture;
	private final String textureBase;

	public BoardArmorRenderer(Model boardModel, ResourceLocation baseTexture, String textureBase) {
		this.boardModel = boardModel;
		this.baseTexture = baseTexture;
		this.textureBase = textureBase;
	}

	public void render(PoseStack poseStack, MultiBufferSource buffers, ItemStack stack,
			LivingEntity entity, EquipmentSlot slot, int light) {
		if (slot != EquipmentSlot.FEET) {
			return;
		}
		if (this.boardModel instanceof AlpineSkiModel alpine) {
			alpine.applyStance(entity);
		}
		this.boardModel.renderToBuffer(poseStack,
				buffers.getBuffer(RenderType.entityCutout(textureFor(stack))),
				light, OverlayTexture.NO_OVERLAY, 1.0F, 1.0F, 1.0F, 1.0F);
	}

	public Model model() {
		return this.boardModel;
	}

	public ResourceLocation textureFor(ItemStack stack) {
		if (!stack.hasTag() || !stack.getTag().contains("CustomModelData")) {
			return this.baseTexture;
		}
		int index = stack.getTag().getInt("CustomModelData");
		if (index <= 0 || index >= ModItems.VARIANTS.length) {
			return this.baseTexture;
		}
		return new ResourceLocation("skis",
				"textures/entity/" + this.textureBase + "_" + ModItems.VARIANTS[index] + ".png");
	}
}
