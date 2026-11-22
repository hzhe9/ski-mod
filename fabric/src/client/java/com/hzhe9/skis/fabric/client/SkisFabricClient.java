package com.hzhe9.skis.fabric.client;

import com.hzhe9.skis.client.BoardArmorRenderer;
import com.hzhe9.skis.client.SkisClient;
import com.hzhe9.skis.platform.SkiPlatforms;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.ArmorRenderer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * Fabric 客户端入口（1.20.1）：tick / 连服、模型层、脚部外观、发包通道。
 *
 * <p>1.20.1 的 {@code ArmorRenderer} 是「矩阵 + 顶点缓冲」的即时渲染，
 * 与 26.2 的提交队列完全不同，所以脚部外观在这里适配一层。
 */
public class SkisFabricClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		SkiPlatforms.setClientLink(new SkiPlatforms.ClientLink() {
			@Override
			public void send(ResourceLocation channel, FriendlyByteBuf buf) {
				ClientPlayNetworking.send(channel, buf);
			}

			@Override
			public boolean canSend(ResourceLocation channel) {
				return ClientPlayNetworking.canSend(channel);
			}
		});

		SkisClient.initClient();

		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> SkisClient.onClientJoin(client));
		ClientTickEvents.END_CLIENT_TICK.register(SkisClient::clientTick);

		for (SkisClient.BoardSpec spec : SkisClient.boardSpecs()) {
			EntityModelLayerRegistry.registerModelLayer(spec.layer(), spec.layerDefinition()::get);
			ArmorRenderer.register(new BoardArmorAdapter(spec), spec.item());
		}
	}

	/** 把共享的 {@link BoardArmorRenderer} 适配成 1.20.1 的 {@code ArmorRenderer}（模型按需烘焙并缓存）。 */
	private static final class BoardArmorAdapter implements ArmorRenderer {
		private final SkisClient.BoardSpec spec;
		private BoardArmorRenderer renderer;

		private BoardArmorAdapter(SkisClient.BoardSpec spec) {
			this.spec = spec;
		}

		@Override
		public void render(PoseStack matrices, MultiBufferSource vertexConsumers, ItemStack stack,
				LivingEntity entity, EquipmentSlot slot, int light, HumanoidModel<LivingEntity> contextModel) {
			if (slot != EquipmentSlot.FEET) {
				return;
			}
			if (this.renderer == null) {
				this.renderer = new BoardArmorRenderer(
						this.spec.modelFactory().apply(Minecraft.getInstance().getEntityModels().bakeLayer(this.spec.layer())),
						this.spec.texture(), this.spec.textureBase());
			}
			this.renderer.render(matrices, vertexConsumers, stack, entity, slot, light);
		}
	}
}
