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

/**
 * Fabric 客户端入口：接 tick / 连服事件、登记模型层与脚部外观渲染器，并把发包通道交给共享代码。
 *
 * <p>共享代码不引用 {@code ClientPlayNetworking}（客户端专用类，进了主源码集会让专用服务端崩），
 * 所以由这里装一个 {@link SkiPlatforms.ClientLink}。
 */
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
		ClientTickEvents.START_CLIENT_TICK.register(SkisClient::clientTickStart);   // 临时调试：本 tick 开头的 velAngle
		ClientTickEvents.END_CLIENT_TICK.register(SkisClient::clientTick);

		// 脚上的板：模型层 + 脚部外观渲染器（两块板只有参数不同，装配单在共享代码里）
		for (SkisClient.BoardSpec spec : SkisClient.boardSpecs()) {
			ModelLayerRegistry.registerModelLayer(spec.layer(), spec.layerDefinition()::get);
			ArmorRenderer.register(
					context -> new BoardArmorAdapter(new BoardArmorRenderer(
							spec.modelFactory().apply(context.bakeLayer(spec.layer())),
							spec.texture(), spec.itemModelPrefix(), spec.textureBase())),
					spec.item());
		}
	}

	/** Fabric 的 {@code ArmorRenderer} 适配：把调用转给共享的 {@link BoardArmorRenderer}。 */
	private record BoardArmorAdapter(BoardArmorRenderer delegate) implements ArmorRenderer {
		@Override
		public void render(PoseStack poseStack, SubmitNodeCollector collector, ItemStack itemStack,
				HumanoidRenderState state, EquipmentSlot slot, int lightCoords,
				HumanoidModel<HumanoidRenderState> humanoidModel) {
			this.delegate.render(poseStack, collector, itemStack, state, slot, lightCoords, humanoidModel);
		}
	}
}
