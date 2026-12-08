package com.hzhe9.skis.registry;

import com.hzhe9.skis.Constants;
import com.hzhe9.skis.SkisMod;
import com.hzhe9.skis.item.SkiPoleItem;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.item.equipment.Equippable;

public final class ModItems {
	public static final ResourceKey<Item> MODERN_SKI_KEY = itemKey("modern_ski");
	public static final ResourceKey<Item> SKI_POLE_KEY = itemKey("ski_pole");
	public static final ResourceKey<Item> SNOWBOARD_KEY = itemKey("snowboard");

	public static final ResourceKey<EquipmentAsset> SKI_EQUIPMENT_ASSET =
			ResourceKey.create(EquipmentAssets.ROOT_ID, Identifier.fromNamespaceAndPath(Constants.MOD_ID, "modern_ski"));

	private static final Identifier SKI_ARMOR_MODIFIER_ID =
			Identifier.fromNamespaceAndPath(Constants.MOD_ID, "ski_armor");
	private static final Identifier SKI_SPEED_MODIFIER_ID =
			Identifier.fromNamespaceAndPath(Constants.MOD_ID, "ski_speed");

	public static final String[] VARIANTS = {"wood", "graphite", "topo", "brushed", "neon", "leopard"};

	public static Item MODERN_SKI;
	public static Item SNOWBOARD;
	public static Item SKI_POLE;

	private ModItems() {
	}

	public static Item createModernSki() {
		return new Item(new Item.Properties()
				.stacksTo(1)
				.setId(MODERN_SKI_KEY)
				.durability(390)
				.component(DataComponents.EQUIPPABLE, Equippable.builder(EquipmentSlot.FEET)
						.setEquipSound(SoundEvents.ARMOR_EQUIP_LEATHER)
						.setAsset(SKI_EQUIPMENT_ASSET)
						.build())
				.component(DataComponents.ATTRIBUTE_MODIFIERS, skiAttributes()));
	}

	public static Item createSnowboard() {
		return new Item(new Item.Properties()
				.stacksTo(1)
				.setId(SNOWBOARD_KEY)
				.durability(390)
				.component(DataComponents.EQUIPPABLE, Equippable.builder(EquipmentSlot.FEET)
						.setEquipSound(SoundEvents.ARMOR_EQUIP_LEATHER)
						.setAsset(SKI_EQUIPMENT_ASSET)
						.build())
				.component(DataComponents.ATTRIBUTE_MODIFIERS, skiAttributes()));
	}

	public static Item createSkiPole() {
		return new SkiPoleItem(new Item.Properties().stacksTo(1).setId(SKI_POLE_KEY));
	}

	public static void bind(Item modernSki, Item snowboard, Item skiPole) {
		MODERN_SKI = modernSki;
		SNOWBOARD = snowboard;
		SKI_POLE = skiPole;
		SkisMod.bindItems(modernSki, snowboard, skiPole);
	}

	private static ItemAttributeModifiers skiAttributes() {
		return ItemAttributeModifiers.builder()
				.add(Attributes.ARMOR, new AttributeModifier(SKI_ARMOR_MODIFIER_ID, 2.0D,
						AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.FEET)
				.add(Attributes.MOVEMENT_SPEED, new AttributeModifier(SKI_SPEED_MODIFIER_ID, 0.010D,
						AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.FEET)
				.build();
	}

	static ItemStack variantStack(Item item, String base, String variant) {
		ItemStack stack = new ItemStack(item);
		if (!"wood".equals(variant)) {
			stack.set(DataComponents.ITEM_MODEL,
					Identifier.fromNamespaceAndPath(Constants.MOD_ID, "item/" + base + "_" + variant));
		}
		stack.set(DataComponents.CUSTOM_NAME, Component.translatable("item.skis." + base + "." + variant)
				.withStyle(style -> style.withItalic(false)));
		return stack;
	}

	public static boolean isSkiFeet(ItemStack stack) {
		return stack.getItem() == MODERN_SKI || stack.getItem() == SNOWBOARD;
	}

	private static ResourceKey<Item> itemKey(String path) {
		return ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(Constants.MOD_ID, path));
	}
}
