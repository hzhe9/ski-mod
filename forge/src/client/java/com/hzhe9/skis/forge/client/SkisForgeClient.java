package com.hzhe9.skis.forge.client;

import com.hzhe9.skis.Constants;
import com.hzhe9.skis.client.BoardArmorRenderer;
import com.hzhe9.skis.client.SkisClient;
import com.hzhe9.skis.client.SkisConfigScreen;
import com.hzhe9.skis.forge.SkisNetwork;
import com.hzhe9.skis.platform.SkiPlatforms;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class SkisForgeClient {
	private static final Map<Item, BoardArmorModel> MODELS = new ConcurrentHashMap<>();

	private SkisForgeClient() {
	}

	private static void registerConfigScreen() {
		ModList.get().getModContainerById(Constants.MOD_ID).ifPresent(container ->
				container.registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
						() -> new ConfigScreenHandler.ConfigScreenFactory(
								(mc, parent) -> new SkisConfigScreen(parent))));
	}

	public static IClientItemExtensions extensionsFor(Item item) {
		return new IClientItemExtensions() {
			@Override
			public Model getGenericArmorModel(LivingEntity entity, ItemStack stack, EquipmentSlot slot,
					HumanoidModel<?> original) {
				if (slot != EquipmentSlot.FEET) {
					return null;
				}
				BoardArmorModel model = MODELS.computeIfAbsent(item, BoardArmorModel::new);
				model.prepare(entity, stack);
				return model;
			}
		};
	}

	@Mod.EventBusSubscriber(modid = Constants.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
	public static final class ModBus {
		@SubscribeEvent
		public static void clientSetup(FMLClientSetupEvent event) {
			registerConfigScreen();
			event.enqueueWork(() -> {
				SkiPlatforms.setClientLink(new SkiPlatforms.ClientLink() {
					@Override
					public void send(ResourceLocation channel, FriendlyByteBuf buf) {
						if (Minecraft.getInstance().getConnection() == null) {
							return;
						}
						SkisNetwork.sendToServer(channel, buf);
					}

					@Override
					public boolean canSend(ResourceLocation channel) {
						return Minecraft.getInstance().getConnection() != null;
					}
				});

				SkisClient.initClient();
			});
		}

		@SubscribeEvent
		public static void registerLayers(EntityRenderersEvent.RegisterLayerDefinitions event) {
			for (SkisClient.BoardSpec spec : SkisClient.boardSpecs()) {
				event.registerLayerDefinition(spec.layer(), spec.layerDefinition());
			}
		}
	}

	@Mod.EventBusSubscriber(modid = Constants.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
	public static final class ForgeBus {
		@SubscribeEvent
		public static void clientTick(TickEvent.ClientTickEvent event) {
			if (event.phase == TickEvent.Phase.END) {
				SkisClient.clientTick(Minecraft.getInstance());
			}
		}

		@SubscribeEvent
		public static void loggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
			SkisClient.onClientJoin(Minecraft.getInstance());
		}
	}

	private static final class BoardArmorModel extends Model {
		private final SkisClient.BoardSpec spec;
		private BoardArmorRenderer renderer;
		private LivingEntity entity;
		private ItemStack stack = ItemStack.EMPTY;

		private BoardArmorModel(Item item) {
			super(RenderType::entityCutoutNoCull);
			this.spec = findSpec(item);
		}

		private static SkisClient.BoardSpec findSpec(Item item) {
			for (SkisClient.BoardSpec candidate : SkisClient.boardSpecs()) {
				if (candidate.item() == item) {
					return candidate;
				}
			}
			throw new IllegalStateException("没有对应的板模型: " + item);
		}

		private void prepare(LivingEntity entity, ItemStack stack) {
			this.entity = entity;
			this.stack = stack;
		}

		@Override
		public void renderToBuffer(PoseStack poseStack, VertexConsumer buffer, int packedLight, int packedOverlay,
				float red, float green, float blue, float alpha) {
			if (this.renderer == null) {
				this.renderer = new BoardArmorRenderer(
						this.spec.modelFactory().apply(Minecraft.getInstance().getEntityModels().bakeLayer(this.spec.layer())),
						this.spec.texture(), this.spec.textureBase());
			}
			this.renderer.render(poseStack, Minecraft.getInstance().renderBuffers().bufferSource(),
					this.stack, this.entity, EquipmentSlot.FEET, packedLight);
		}
	}
}
