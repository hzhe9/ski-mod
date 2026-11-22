package com.hzhe9.skis.platform;

import java.util.ServiceLoader;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/**
 * {@link SkiPlatform} 的入口 + 客户端发包通道。
 *
 * <p>1.20.1 没有 {@code CustomPacketPayload}/{@code StreamCodec}（那是 1.20.5 之后才有的），
 * 所以通道用「{@link ResourceLocation} + {@link FriendlyByteBuf}」这一套老接口。
 */
public final class SkiPlatforms {
	/** 客户端发包通道（各加载器客户端入口安装）。 */
	public interface ClientLink {
		/** 往指定通道写一份缓冲并发出。 */
		void send(ResourceLocation channel, FriendlyByteBuf buf);

		/** 这条通道服务端认不认（对方没装模组时为 false）。 */
		boolean canSend(ResourceLocation channel);
	}

	private static volatile SkiPlatform impl;
	private static volatile ClientLink clientLink;

	private SkiPlatforms() {
	}

	public static void install(SkiPlatform platform) {
		impl = platform;
	}

	public static void setClientLink(ClientLink link) {
		clientLink = link;
	}

	public static SkiPlatform get() {
		SkiPlatform current = impl;
		return current != null ? current : load();
	}

	/** 发一份缓冲（服务端 / 未装通道时什么都不做）。 */
	public static void sendToServer(ResourceLocation channel, FriendlyByteBuf buf) {
		ClientLink link = clientLink;
		if (link != null) {
			link.send(channel, buf);
		}
	}

	public static boolean canSend(ResourceLocation channel) {
		ClientLink link = clientLink;
		return link != null && link.canSend(channel);
	}

	private static synchronized SkiPlatform load() {
		if (impl != null) {
			return impl;
		}
		for (SkiPlatform candidate : ServiceLoader.load(SkiPlatform.class, SkiPlatforms.class.getClassLoader())) {
			impl = candidate;
			return candidate;
		}
		impl = new Noop();
		return impl;
	}

	private static final class Noop implements SkiPlatform {
		@Override
		public boolean isModLoaded(String modId) {
			return false;
		}

		@Override
		public boolean isPhysicalClient() {
			return false;
		}
	}
}
