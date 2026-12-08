package com.hzhe9.skis.platform;

import java.util.ServiceLoader;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public final class SkiPlatforms {
	public interface ClientLink {
		void send(CustomPacketPayload payload);

		boolean canSend(CustomPacketPayload.Type<?> type);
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

	public static void sendToServer(CustomPacketPayload payload) {
		ClientLink link = clientLink;
		if (link != null) {
			link.send(payload);
		}
	}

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

	private static final class Noop implements SkiPlatform {
		@Override
		public boolean isModLoaded(String modId) {
			return false;
		}

		@Override
		public boolean isPhysicalClient() {
			return false;
		}

		@Override
		public java.nio.file.Path configDir() {
			return java.nio.file.Path.of("config");
		}
	}
}
