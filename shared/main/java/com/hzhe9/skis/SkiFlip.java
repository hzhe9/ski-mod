package com.hzhe9.skis;

import com.hzhe9.skis.util.IdMap;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

public final class SkiFlip {
	public static final String CHANNEL_PATH = "flip_landing";

	private static final IdMap<Long> LAST_SETTLED_TICK = new IdMap<>();

	public record Payload(float angleDegrees) implements CustomPacketPayload {
		public static final CustomPacketPayload.Type<Payload> TYPE =
				new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(Constants.MOD_ID, CHANNEL_PATH));

		public static final StreamCodec<RegistryFriendlyByteBuf, Payload> STREAM_CODEC =
				CustomPacketPayload.codec(
						(payload, buf) -> buf.writeFloat(payload.angleDegrees()),
						buf -> new Payload(buf.readFloat()));

		@Override
		public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	private SkiFlip() {
	}

	public static void handle(ServerPlayer player, float angle) {
		if (!Float.isFinite(angle) || angle < 0.0F || angle > (float) SkiAir.MAX_NET_ANGLE_DEGREES) {
			return;
		}
		SkiAir.Tuning tuning = SkiAir.tuning(player);
		if (tuning == null) {
			return;
		}
		if (!player.onGround()) {
			return;
		}
		long now = player.level().getGameTime();
		Long last = LAST_SETTLED_TICK.get(player.getId());
		if (last != null) {
			long elapsed = now - last;
			if (elapsed >= 0L && elapsed < tuning.crashStunTicks()) {
				return;
			}
		}
		LAST_SETTLED_TICK.put(player.getId(), now);
		SkiAir.applyLanding(player, angle, tuning);
	}

	public static void onDisconnect(ServerPlayer player) {
		LAST_SETTLED_TICK.remove(player.getId());
	}
}
