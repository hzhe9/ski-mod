package com.hzhe9.skis.client;

import com.hzhe9.skis.SkiAir;
import com.hzhe9.skis.SkisMod;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.List;

import com.hzhe9.skis.platform.SkiPlatforms;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

public final class FirstPersonModelCompat {
	private static final String MOD_ID = "firstperson";

	private static final String API_CLASS_NAME = "dev.tr7zw.firstperson.api.FirstPersonAPI";

	private static final String HANDLER_CLASS_NAME = "dev.tr7zw.firstperson.api.ActivationHandler";

	private static final String PREVENT_METHOD_NAME = "preventFirstperson";

	private static boolean installed;
	private static final String HANDLER_NAME = "skis:flip-body-gate";

	private FirstPersonModelCompat() {
	}

	public static void install() {
		if (installed) {
			return;
		}
		installed = true;
		try {
			if (!SkiPlatforms.get().isModLoaded(MOD_ID)) {
				return;
			}
			Class<?> api = Class.forName(API_CLASS_NAME);
			Class<?> handlerInterface = Class.forName(HANDLER_CLASS_NAME);
			Method getHandlers = api.getMethod("getActivationHandlers");
			Object raw = getHandlers.invoke(null);
			if (!(raw instanceof List<?> handlers)) {
				throw new IllegalStateException("getActivationHandlers() 没返回 List");
			}
			Object proxy = newHandler(handlerInterface);
			@SuppressWarnings("unchecked")
			List<Object> mutable = (List<Object>) handlers;
			mutable.add(proxy);
			SkisMod.LOGGER.info("[skis] 已接 First Person Model：空翻期间不画第一人称身体");
		} catch (Throwable t) {
			SkisMod.LOGGER.warn("[skis] First Person Model 兼容未启用（空翻中可能有身体被搬进镜头）：{}", t.toString());
		}
	}

	private static Object newHandler(Class<?> handlerInterface) {
		InvocationHandler invocation = (self, method, args) -> {
			if (PREVENT_METHOD_NAME.equals(method.getName())) {
				return isFlippingLocalPlayer();
			}
			if ("toString".equals(method.getName()) && (args == null || args.length == 0)) {
				return HANDLER_NAME;
			}
			if ("hashCode".equals(method.getName()) && (args == null || args.length == 0)) {
				return System.identityHashCode(self);
			}
			if ("equals".equals(method.getName()) && args != null && args.length == 1) {
				return self == args[0];
			}
			return null;
		};
		return Proxy.newProxyInstance(handlerInterface.getClassLoader(),
				new Class<?>[] { handlerInterface }, invocation);
	}

	private static boolean isFlippingLocalPlayer() {
		LocalPlayer player = Minecraft.getInstance().player;
		return player != null && SkiAir.isFlipping(player.getId());
	}
}
