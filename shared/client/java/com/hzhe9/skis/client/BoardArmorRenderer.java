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

/**
 * 脚部装备的自定义外观：双板用 {@link AlpineSkiModel}、单板用 {@link SnowboardModel}。
 *
 * <p>这里只做「画一次」这件事本身（{@link BoardModel} + 按款式选贴图）；怎么挂到加载器上（Fabric 的
 * {@code ArmorRenderer}、NeoForge 的 {@code IClientItemExtensions}）由各自的模块决定。
 *
 * <p><b>6 种款式共用同一套模型，贴图按物品栈的 {@code minecraft:item_model} 组件切换</b>：
 * <pre>
 *   skis:item/modern_ski           -> textures/entity/ski_board.png            （基础款 wood）
 *   skis:item/modern_ski_graphite  -> textures/entity/ski_board_graphite.png   （其余 5 款同理）
 * </pre>
 * 没有组件（旧存档的板、创造栏直接取的默认物品）时回落到基础款贴图。
 */
public class BoardArmorRenderer {
	private final Model<HumanoidRenderState> boardModel;
	/** 基础款贴图（wood）。 */
	private final Identifier baseTexture;
	/** 物品模型 id 前缀，用来取款式后缀："item/modern_ski" / "item/snowboard"。 */
	private final String itemModelPrefix;
	/** 脚上贴图前缀："ski_board" / "snowboard"。 */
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
		// 双板的「外侧腿侧倒」不在这里写：submitModel 只是排队，setupAnim 由刷队列时按 state 调，
		// 角在 AlpineSkiModel#setupAnim 里落到 ski_<side> 组上（见那边的注释）。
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

	/** 这套模型（NeoForge 侧要把它交给护甲层渲染）。 */
	public Model<HumanoidRenderState> model() {
		return this.boardModel;
	}

	/** 按款式组件选贴图：后缀为空 / 没组件 / 不是本模组的模型 → 基础款贴图。 */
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
