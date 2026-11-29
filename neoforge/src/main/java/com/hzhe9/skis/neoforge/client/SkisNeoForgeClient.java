package com.hzhe9.skis.neoforge.client;

import com.hzhe9.skis.SkisMod;
import com.hzhe9.skis.client.BoardArmorRenderer;
import com.hzhe9.skis.client.SkisClient;
import com.hzhe9.skis.client.SkisConfigScreen;
import com.hzhe9.skis.platform.SkiPlatforms;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.resources.model.EquipmentClientInfo;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

/**
 * NeoForge 客户端接线：模型层、脚部外观（{@code IClientItemExtensions}）、tick、连服、发包通道。
 *
 * <p>整类标了 {@code Dist.CLIENT}，专用服务端不会加载它 —— 共享代码里不出现任何客户端专用类型，
 * 这里才可以放心引用 {@code Minecraft} / {@code ClientPacketDistributor}。
 */
@EventBusSubscriber(modid = SkisMod.MOD_ID, value = Dist.CLIENT)
public final class SkisNeoForgeClient {
	private SkisNeoForgeClient() {
	}

	/** 客户端启动：装发包通道，再做与加载器无关的初始化。 */
	@SubscribeEvent
	public static void onClientSetup(FMLClientSetupEvent event) {
		SkiPlatforms.setClientLink(new SkiPlatforms.ClientLink() {
			@Override
			public void send(CustomPacketPayload payload) {
				ClientPacketDistributor.sendToServer(payload);
			}

			@Override
			public boolean canSend(CustomPacketPayload.Type<?> type) {
				// 本模组两端都装才会出现「穿着板」这一状态；通道是 playToServer 登记的，连通即视为可发。
				return Minecraft.getInstance().getConnection() != null;
			}
		});

		SkisClient.initClient();

		// 模组列表里的「配置」按钮 → 共享设置页（NeoForge 的扩展点，不引 Cloth Config）。
		// 只在这里注册（本类标了 Dist.CLIENT，专用服务端不会加载它）。
		ModList.get().getModContainerById(SkisMod.MOD_ID).ifPresent(container ->
				container.registerExtensionPoint(IConfigScreenFactory.class,
						(IConfigScreenFactory) (mod, parent) -> new SkisConfigScreen(parent)));
	}

	/** 两块板的模型层。 */
	@SubscribeEvent
	public static void onRegisterLayers(EntityRenderersEvent.RegisterLayerDefinitions event) {
		for (SkisClient.BoardSpec spec : SkisClient.boardSpecs()) {
			event.registerLayerDefinition(spec.layer(), spec.layerDefinition());
		}
	}

	/** 脚部外观：护甲层用我们的板模型 + 按款式选贴图。 */
	@SubscribeEvent
	public static void onRegisterClientExtensions(RegisterClientExtensionsEvent event) {
		for (SkisClient.BoardSpec spec : SkisClient.boardSpecs()) {
			event.registerItem(new BoardArmorExtensions(spec), spec.item());
		}
	}

	@SubscribeEvent
	public static void onClientTickStart(ClientTickEvent.Pre event) {
		Minecraft client = Minecraft.getInstance();
		if (client.level != null) {
			SkisClient.clientTickStart(client);   // 临时调试：本 tick 开头的 velAngle
		}
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		Minecraft client = Minecraft.getInstance();
		if (client.level != null) {
			SkisClient.clientTick(client);
		}
	}

	@SubscribeEvent
	public static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
		SkisClient.onClientJoin(Minecraft.getInstance());
	}

	/**
	 * 脚部外观扩展：渲染层要模型时给 {@link BoardArmorRenderer} 那份，问贴图时按物品栈的款式组件选。
	 *
	 * <p>模型按需烘焙并缓存：{@code bakeLayer} 每帧都做太贵，而这两块板的模型一辈子只烘一次。
	 */
	private static final class BoardArmorExtensions implements IClientItemExtensions {
		private final SkisClient.BoardSpec spec;
		private BoardArmorRenderer renderer;

		private BoardArmorExtensions(SkisClient.BoardSpec spec) {
			this.spec = spec;
		}

		private BoardArmorRenderer renderer() {
			if (this.renderer == null) {
				this.renderer = new BoardArmorRenderer(
						this.spec.modelFactory().apply(
								Minecraft.getInstance().getEntityModels().bakeLayer(this.spec.layer())),
						this.spec.texture(), this.spec.itemModelPrefix(), this.spec.textureBase());
			}
			return this.renderer;
		}

		@Override
		public Model getHumanoidArmorModel(ItemStack itemStack, EquipmentClientInfo.LayerType layerType, Model original) {
			if (layerType != EquipmentClientInfo.LayerType.HUMANOID) {
				return original;   // 只替换人形护甲层（腿甲 / 靴子那一层）
			}
			return this.renderer().model() instanceof Model<?> model ? model : original;
		}

		@Override
		public Identifier getArmorTexture(ItemStack stack, EquipmentClientInfo.LayerType type,
				EquipmentClientInfo.Layer layer, Identifier _default) {
			return this.renderer().textureFor(stack);
		}
	}
}
