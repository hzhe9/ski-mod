package com.hzhe9.skis.forge;

import com.hzhe9.skis.Constants;
import com.hzhe9.skis.PlayerInput;
import com.hzhe9.skis.SkiFlip;
import com.hzhe9.skis.SnowboardAxis;
import com.hzhe9.skis.util.SkiKeys;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.function.Supplier;

public final class SkisNetwork {
	public static final ResourceLocation TRANSPORT = new ResourceLocation(Constants.MOD_ID, "raw");

	private static final String PROTOCOL = "1";
	private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
			TRANSPORT,
			() -> PROTOCOL,
			PROTOCOL::equals,
			PROTOCOL::equals);

	private SkisNetwork() {
	}

	public static void register() {
		CHANNEL.registerMessage(0, RawPayload.class, RawPayload::encode, RawPayload::decode, SkisNetwork::handle);
	}

	public static void sendToServer(ResourceLocation channel, FriendlyByteBuf buf) {
		byte[] data = new byte[buf.readableBytes()];
		buf.readBytes(data);
		CHANNEL.sendToServer(new RawPayload(channel, data));
	}

	public record RawPayload(ResourceLocation channel, byte[] data) {
		public static void encode(RawPayload msg, FriendlyByteBuf buf) {
			buf.writeResourceLocation(msg.channel);
			buf.writeByteArray(msg.data);
		}

		public static RawPayload decode(FriendlyByteBuf buf) {
			return new RawPayload(buf.readResourceLocation(), buf.readByteArray());
		}
	}

	private static void handle(RawPayload msg, Supplier<NetworkEvent.Context> ctxSupplier) {
		NetworkEvent.Context ctx = ctxSupplier.get();
		ServerPlayer sender = ctx.getSender();
		ctx.enqueueWork(() -> {
			if (sender == null) {
				return;
			}
			dispatch(sender, msg.channel, msg.data);
		});
		ctx.setPacketHandled(true);
	}

	private static void dispatch(ServerPlayer player, ResourceLocation channel, byte[] data) {
		FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(data));
		if (SkiFlip.CHANNEL.equals(channel)) {
			float angle = buf.readFloat();
			SkiFlip.handle(player, angle);
		} else if (PlayerInput.CHANNEL.equals(channel)) {
			int bits = buf.readUnsignedByte();
			PlayerInput.set(player.getId(), SkiKeys.fromBits(bits));
		} else if (SnowboardAxis.CHANNEL.equals(channel)) {
			float yaw = buf.readFloat();
			SnowboardAxis.handle(player, yaw);
		}
	}
}
