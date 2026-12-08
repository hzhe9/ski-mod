package com.hzhe9.skis;

import com.hzhe9.skis.registry.ModCreativeTabs;
import com.hzhe9.skis.registry.ModItems;
import com.hzhe9.skis.util.IdMap;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class SkisMod {
	public static final String MOD_ID = Constants.MOD_ID;
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	public static Item MODERN_SKI;
	public static Item SNOWBOARD;
	public static Item SKI_POLE;

	public static void bindItems(Item modernSki, Item snowboard, Item skiPole) {
		MODERN_SKI = modernSki;
		SNOWBOARD = snowboard;
		SKI_POLE = skiPole;
	}

	public static void logLoaded() {
		LOGGER.info("[skis] 现代滑雪板 / 滑雪单板（脚部装备）/ 滑雪杖（手持实体）已加载（右键冲刺变体）");
	}

	public static boolean isSkiFeet(ItemStack stack) {
		return ModItems.isSkiFeet(stack);
	}

	public static boolean isSkiMotionActive(Player player) {
		return player != null
				&& isSkiFeet(player.getItemBySlot(EquipmentSlot.FEET))
				&& !player.getAbilities().flying
				&& !player.isSpectator();
	}

	private static final int NO_RIDING_NOTICE_INTERVAL_TICKS = 20;

	private static final IdMap<Integer> NO_RIDING_NOTICE_TICK = new IdMap<>();

	public static void notifyNoRiding(ServerPlayer player) {
		int tick = player.tickCount;
		Integer last = NO_RIDING_NOTICE_TICK.get(player.getId());
		if (last != null && tick - last >= 0 && tick - last < NO_RIDING_NOTICE_INTERVAL_TICKS) {
			return;
		}
		NO_RIDING_NOTICE_TICK.put(player.getId(), tick);
		player.sendOverlayMessage(Component.translatable("message.skis.no_riding"));
	}
}
