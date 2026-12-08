package com.hzhe9.skis.client;

import java.lang.reflect.Method;

public final class ShoulderSurfingCompat {
	private static final String API_CLASS_NAME = "com.github.exopandora.shouldersurfing.api.client.IShoulderSurfing";

	private static boolean probed;
	private static Object instance;
	/** {@code IShoulderSurfing#isShoulderSurfing()}。 */
	private static Method isShoulderSurfingMethod;
	private static boolean broken;

	private ShoulderSurfingCompat() {
	}

	public static boolean isActive() {
		if (!probed) {
			probe();
		}
		if (isShoulderSurfingMethod == null || instance == null || broken) {
			return false;
		}
		try {
			return Boolean.TRUE.equals(isShoulderSurfingMethod.invoke(instance));
		} catch (Throwable t) {
			broken = true;
			return false;
		}
	}

	private static synchronized void probe() {
		if (probed) {
			return;
		}
		probed = true;
		try {
			Class<?> api = Class.forName(API_CLASS_NAME);
			Method getInstance = api.getMethod("getInstance");
			Method isShoulderSurfing = api.getMethod("isShoulderSurfing");
			Object singleton = getInstance.invoke(null);
			if (singleton == null) {
				return;
			}
			instance = singleton;
			isShoulderSurfingMethod = isShoulderSurfing;
		} catch (Throwable t) {
			instance = null;
			isShoulderSurfingMethod = null;
		}
	}
}
