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

@EventBusSubscriber(modid = SkisMod.MOD_ID, value = Dist.CLIENT)
public final class SkisNeoForgeClient {
	private SkisNeoForgeClient() {
	}

	@SubscribeEvent
	public static void onClientSetup(FMLClientSetupEvent event) {
		SkiPlatforms.setClientLink(new SkiPlatforms.ClientLink() {
			@Override
			public void send(CustomPacketPayload payload) {
				ClientPacketDistributor.sendToServer(payload);
			}

			@Override
			public boolean canSend(CustomPacketPayload.Type<?> type) {
				return Minecraft.getInstance().getConnection() != null;
			}
		});

		SkisClient.initClient();

		ModList.get().getModContainerById(SkisMod.MOD_ID).ifPresent(container ->
				container.registerExtensionPoint(IConfigScreenFactory.class,
						(IConfigScreenFactory) (mod, parent) -> new SkisConfigScreen(parent)));
	}

	@SubscribeEvent
	public static void onRegisterLayers(EntityRenderersEvent.RegisterLayerDefinitions event) {
		for (SkisClient.BoardSpec spec : SkisClient.boardSpecs()) {
			event.registerLayerDefinition(spec.layer(), spec.layerDefinition());
		}
	}

	@SubscribeEvent
	public static void onRegisterClientExtensions(RegisterClientExtensionsEvent event) {
		for (SkisClient.BoardSpec spec : SkisClient.boardSpecs()) {
			event.registerItem(new BoardArmorExtensions(spec), spec.item());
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
				return original;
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
