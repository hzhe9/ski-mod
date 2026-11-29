package com.hzhe9.skis.platform;

import java.util.ServiceLoader;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * {@link SkiPlatform} 的入口 + 客户端发包通道。
 *
 * <p>ServiceLoader 找到哪个加载器的实现就用哪个；找不到时退化成一个「问什么都说没有」的空实现 ——
 * 让依赖它的代码（兼容探测、发包门槛）安静地不生效，而不是把整套滑行逻辑炸掉。
 *
 * <p><b>发包</b>：主源码集不能引用加载器的客户端类，所以客户端入口启动时调
 * {@link #setClientLink} 装一个 {@link ClientLink} 进来；没装（专用服务端）时发包是空操作、
 * {@code canSend} 恒为 {@code false}。
 */
public final class SkiPlatforms {
	/** 客户端发包通道（各加载器客户端入口安装）。 */
	public interface ClientLink {
		/** 发一个包给服务端。 */
		void send(CustomPacketPayload payload);

		/** 服务端是否登记了这条通道（对方没装模组时为 false）。 */
		boolean canSend(CustomPacketPayload.Type<?> type);
	}

	private static volatile SkiPlatform impl;
	private static volatile ClientLink clientLink;

	private SkiPlatforms() {
	}

	/** 装载器实现若想在入口里显式登记，可以调这个（ServiceLoader 已是主路径，非必需）。 */
	public static void install(SkiPlatform platform) {
		impl = platform;
	}

	/** 客户端入口调一次：装上发包通道。 */
	public static void setClientLink(ClientLink link) {
		clientLink = link;
	}

	public static SkiPlatform get() {
		SkiPlatform current = impl;
		return current != null ? current : load();
	}

	/** 发一个包给服务端（服务端 / 未装通道时什么都不做）。 */
	public static void sendToServer(CustomPacketPayload payload) {
		ClientLink link = clientLink;
		if (link != null) {
			link.send(payload);
		}
	}

	/** 服务端是否登记了这条通道（没装通道时为 false）。 */
	public static boolean canSend(CustomPacketPayload.Type<?> type) {
		ClientLink link = clientLink;
		return link != null && link.canSend(type);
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

	/** 没接上任何加载器时的兜底：不改行为。 */
	private static final class Noop implements SkiPlatform {
		@Override
		public boolean isModLoaded(String modId) {
			return false;
		}

		@Override
		public boolean isPhysicalClient() {
			return false;   // 没接上加载器：当成服务端（客户端 mixin 整份跳过）
		}

		@Override
		public java.nio.file.Path configDir() {
			return java.nio.file.Path.of("config");   // 兜底：相对工作目录（正常永远走不到）
		}
	}
}
