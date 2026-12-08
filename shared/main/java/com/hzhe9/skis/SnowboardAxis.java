package com.hzhe9.skis;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

public final class SnowboardAxis {
	public static final String CHANNEL_PATH = "board_axis";

	public record Payload(float bodyYaw) implements CustomPacketPayload {
		public static final CustomPacketPayload.Type<Payload> TYPE =
				new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(Constants.MOD_ID, CHANNEL_PATH));

		public static final StreamCodec<RegistryFriendlyByteBuf, Payload> CODEC =
				CustomPacketPayload.codec(
						(payload, buf) -> buf.writeFloat(payload.bodyYaw()),
						buf -> new Payload(buf.readFloat()));

		@Override
		public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	private SnowboardAxis() {
	}

	public static void handle(ServerPlayer player, float yaw) {
		if (!Float.isFinite(yaw)) {
			return;
		}
		if (!SkisMod.isSkiMotionActive(player) || !SnowboardControl.isSnowboard(player)) {
			return;
		}
		SnowboardControl.acceptClientAxis(player.getId(), yaw, player.level().getGameTime());
	}
}
