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

/**
 * <b>物品定义</b>（1.20.1）：双板 {@code modern_ski}、单板 {@code snowboard}、滑雪杖 {@code ski_pole}。
 *
 * <p>1.20.1 没有 1.20.5 之后的组件系统：款式差异用 {@code CustomModelData} + {@code setHoverName}，
 * 脚部护甲走 {@link ArmorItem}（见 {@link SkiBootItem}）。
 * 注册仍由加载器入口做（Fabric 直接写注册表），注册完调 {@link #bind} 交回共享代码。
 */
public final class ModItems {
	public static final ResourceKey<Item> MODERN_SKI_KEY = itemKey("modern_ski");
	public static final ResourceKey<Item> SKI_POLE_KEY = itemKey("ski_pole");
	public static final ResourceKey<Item> SNOWBOARD_KEY = itemKey("snowboard");

	/** 6 种外观款式（顺序即 CustomModelData 的 0..5）。 */
	public static final String[] VARIANTS = {"wood", "graphite", "topo", "brushed", "neon", "leopard"};

	public static Item MODERN_SKI;
	public static Item SNOWBOARD;
	public static Item SKI_POLE;

	private ModItems() {
	}

	/** 双板（脚部装备）。 */
	public static Item createModernSki() {
		return new SkiBootItem(ArmorMaterials.LEATHER, new Item.Properties()
				.stacksTo(1)
				.durability(390));
	}

	/** 滑雪单板：同样装在脚部，物理与双板一致，只是外观与站姿不同。 */
	public static Item createSnowboard() {
		return new SkiBootItem(ArmorMaterials.LEATHER, new Item.Properties()
				.stacksTo(1)
				.durability(390));
	}

	/** 滑雪杖（拿在手里的实体长杖，右键撑地冲刺）。 */
	public static Item createSkiPole() {
		return new SkiPoleItem(new Item.Properties().stacksTo(1));
	}

	public static void bind(Item modernSki, Item snowboard, Item skiPole) {
		MODERN_SKI = modernSki;
		SNOWBOARD = snowboard;
		SKI_POLE = skiPole;
		SkisMod.bindItems(modernSki, snowboard, skiPole);
	}

	/** 造一个指定款式的成品（创造栏用；合成表里由配方 NBT 实现同样效果）。 */
	public static ItemStack variantStack(Item item, String base, String variant) {
		ItemStack stack = new ItemStack(item);
		int index = java.util.Arrays.asList(VARIANTS).indexOf(variant);
		if (index > 0) {
			stack.getOrCreateTag().putInt("CustomModelData", index);
		}
		// 自定义名在原版 tooltip 里一律被套上 ITALIC（{@code ItemStack#getTooltipLines} 把名字 append 到
		// 一个空组件上再 {@code withStyle(ChatFormatting.ITALIC)}），所以样式要写在名字<b>自己</b>身上：
		// {@code withItalic(false)} 是显式的 italic=FALSE，子组件的显式样式优先于父组件继承下来的 ITALIC，
		// 于是显示成正常字重（{@code ChatFormatting.RESET} 也等效，但会把颜色一起定成白色，这里只关斜体）。
		stack.setHoverName(Component.translatable("item.skis." + base + "." + variant)
				.withStyle(style -> style.withItalic(false)));
		return stack;
	}

	/** 脚上的滑雪装备：双板或单板。 */
	public static boolean isSkiFeet(ItemStack stack) {
		return stack.getItem() == MODERN_SKI || stack.getItem() == SNOWBOARD;
	}

	private static ResourceKey<Item> itemKey(String path) {
		return ResourceKey.create(Registries.ITEM, new ResourceLocation(Constants.MOD_ID, path));
	}
}
