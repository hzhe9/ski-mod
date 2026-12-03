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

/**
 * 1.20.1 的 Forge 没有「裸 {@link ResourceLocation} 通道」这一层（{@code ServerPlayNetworking}
 * 是 Fabric API 的东西），只有 {@link SimpleChannel} + 一条注册过的 {@code ResourceLocation}。
 *
 * <p>所以这里包一层：所有包都是 {@link RawPayload}（真实通道名 + 载荷字节），服务端 handler
 * 按通道名分发回三个共享 receiver，语义与 {@code SkisFabric} 的三个
 * {@code ServerPlayNetworking.registerGlobalReceiver} 逐字一致：
 * <ul>
 *   <li>{@code skis:flip_landing} → float 角度 → {@link SkiFlip#handle}；</li>
 *   <li>{@code skis:input} → 无符号字节位掩码 → {@link PlayerInput#set}；</li>
 *   <li>{@code skis:board_axis} → float 朝向 → {@link SnowboardAxis#handle}。</li>
 * </ul>
 * 收包一律 {@link NetworkEvent.Context#enqueueWork} 回主线程再动世界状态（等于 Fabric 侧
 * {@code server.execute(...)} 的语义）。
 */
public final class SkisNetwork {
	/** 传输通道名（不是业务通道名；业务通道名在载荷里）。 */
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

	/** 客户端入口用：把一份缓冲按业务通道名发上去。 */
	public static void sendToServer(ResourceLocation channel, FriendlyByteBuf buf) {
		byte[] data = new byte[buf.readableBytes()];
		buf.readBytes(data);
		CHANNEL.sendToServer(new RawPayload(channel, data));
	}

	/** 包体：业务通道名 + 原样字节。 */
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

	/** 主线程上按业务通道名分发（字段读法与 Fabric 侧逐字一致）。 */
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
