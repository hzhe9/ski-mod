package com.hzhe9.skis;

import net.minecraft.world.entity.player.Player;

public final class SwingHooks {
	public interface Listener {
		void onSwing(Player player);
	}

	private static Listener listener;

	private SwingHooks() {
	}

	public static void setListener(Listener value) {
		listener = value;
	}

	public static void triggerSwing(Player player) {
		if (listener != null) {
			listener.onSwing(player);
		}
	}
}
