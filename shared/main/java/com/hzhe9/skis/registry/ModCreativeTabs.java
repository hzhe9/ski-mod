package com.hzhe9.skis.registry;

import java.util.function.Supplier;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;

public final class ModCreativeTabs {
	private ModCreativeTabs() {
	}

	public static CreativeModeTab build(Supplier<CreativeModeTab.Builder> builderFactory) {
		return builderFactory.get()
				.title(Component.translatable("itemGroup.skis"))
				.icon(() -> new ItemStack(ModItems.MODERN_SKI))
				.displayItems((params, output) -> {
					for (String variant : ModItems.VARIANTS) {
						output.accept(ModItems.variantStack(ModItems.MODERN_SKI, "modern_ski", variant));
						output.accept(ModItems.variantStack(ModItems.SNOWBOARD, "snowboard", variant));
					}
					output.accept(new ItemStack(ModItems.SKI_POLE));
				})
				.build();
	}
}
