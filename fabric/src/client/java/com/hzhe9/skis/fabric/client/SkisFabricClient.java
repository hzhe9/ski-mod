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
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

public class SkisFabricClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		SkiPlatforms.setClientLink(new SkiPlatforms.ClientLink() {
			@Override
			public void send(CustomPacketPayload payload) {
				ClientPlayNetworking.send(payload);
			}

			@Override
			public boolean canSend(CustomPacketPayload.Type<?> type) {
				return ClientPlayNetworking.canSend(type);
			}
		});

		SkisClient.initClient();

		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> SkisClient.onClientJoin(client));
				ClientTickEvents.END_CLIENT_TICK.register(SkisClient::clientTick);

		for (SkisClient.BoardSpec spec : SkisClient.boardSpecs()) {
			ModelLayerRegistry.registerModelLayer(spec.layer(), spec.layerDefinition()::get);
			ArmorRenderer.register(
					context -> new BoardArmorAdapter(new BoardArmorRenderer(
							spec.modelFactory().apply(context.bakeLayer(spec.layer())),
							spec.texture(), spec.itemModelPrefix(), spec.textureBase())),
					spec.item());
		}
	}

	private record BoardArmorAdapter(BoardArmorRenderer delegate) implements ArmorRenderer {
		@Override
		public void render(PoseStack poseStack, SubmitNodeCollector collector, ItemStack itemStack,
				HumanoidRenderState state, EquipmentSlot slot, int lightCoords,
				HumanoidModel<HumanoidRenderState> humanoidModel) {
			this.delegate.render(poseStack, collector, itemStack, state, slot, lightCoords, humanoidModel);
		}
	}
}
