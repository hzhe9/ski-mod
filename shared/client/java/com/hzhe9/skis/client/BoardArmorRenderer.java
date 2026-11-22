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

/**
 * 脚部装备的自定义外观（1.20.1）。
 *
 * <p>6 种款式共用同一套模型，贴图按物品栈的 {@code CustomModelData} 切换（1.20.1 没有组件系统，
 * 也没有 {@code item_model} 组件）：0 = 基础木纹，1..5 对应 {@link ModItems#VARIANTS} 里的其余款式。
 */
public class BoardArmorRenderer {
	private final Model boardModel;
	/** 基础款贴图（wood）。 */
	private final ResourceLocation baseTexture;
	/** 脚上贴图前缀："ski_board" / "snowboard"。 */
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
			alpine.applyStance(entity);   // 1.20.1 没有 setupAnim：渲染前把腿的侧倒角写上
		}
		this.boardModel.renderToBuffer(poseStack,
				buffers.getBuffer(RenderType.entityCutout(textureFor(stack))),
				light, OverlayTexture.NO_OVERLAY, 1.0F, 1.0F, 1.0F, 1.0F);
	}

	/** 这套模型（NeoForge 侧要把它交给护甲层渲染）。 */
	public Model model() {
		return this.boardModel;
	}

	/** 按款式组件选贴图：没有 CustomModelData / 越界 → 基础款贴图。 */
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
