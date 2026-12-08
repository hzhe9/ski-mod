package com.hzhe9.skis.registry;

import com.hzhe9.skis.Constants;
import com.hzhe9.skis.SkisMod;
import com.hzhe9.skis.item.SkiBootItem;
import com.hzhe9.skis.item.SkiPoleItem;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ArmorMaterials;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public final class ModItems {
	public static final ResourceKey<Item> MODERN_SKI_KEY = itemKey("modern_ski");
	public static final ResourceKey<Item> SKI_POLE_KEY = itemKey("ski_pole");
	public static final ResourceKey<Item> SNOWBOARD_KEY = itemKey("snowboard");

	public static final String[] VARIANTS = {"wood", "graphite", "topo", "brushed", "neon", "leopard"};

	public static Item MODERN_SKI;
	public static Item SNOWBOARD;
	public static Item SKI_POLE;

	private ModItems() {
	}

	public static Item createModernSki() {
		return new SkiBootItem(ArmorMaterials.LEATHER, new Item.Properties()
				.stacksTo(1)
				.durability(390));
	}

	public static Item createSnowboard() {
		return new SkiBootItem(ArmorMaterials.LEATHER, new Item.Properties()
				.stacksTo(1)
				.durability(390));
	}

	public static Item createSkiPole() {
		return new SkiPoleItem(new Item.Properties().stacksTo(1));
	}

	public static void bind(Item modernSki, Item snowboard, Item skiPole) {
		MODERN_SKI = modernSki;
		SNOWBOARD = snowboard;
		SKI_POLE = skiPole;
		SkisMod.bindItems(modernSki, snowboard, skiPole);
	}

	public static ItemStack variantStack(Item item, String base, String variant) {
		ItemStack stack = new ItemStack(item);
		int index = java.util.Arrays.asList(VARIANTS).indexOf(variant);
		if (index > 0) {
			stack.getOrCreateTag().putInt("CustomModelData", index);
		}
		stack.setHoverName(Component.translatable("item.skis." + base + "." + variant)
				.withStyle(style -> style.withItalic(false)));
		return stack;
	}

	public static boolean isSkiFeet(ItemStack stack) {
		return stack.getItem() == MODERN_SKI || stack.getItem() == SNOWBOARD;
	}

	private static ResourceKey<Item> itemKey(String path) {
		return ResourceKey.create(Registries.ITEM, new ResourceLocation(Constants.MOD_ID, path));
	}
}
