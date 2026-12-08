package com.hzhe9.skis.platform;

import java.util.ServiceLoader;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

public final class SkiPlatforms {
	public interface ClientLink {
		void send(ResourceLocation channel, FriendlyByteBuf buf);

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
