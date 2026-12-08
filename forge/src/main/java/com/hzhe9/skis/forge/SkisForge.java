package com.hzhe9.skis.forge;

import com.hzhe9.skis.Constants;
import com.hzhe9.skis.SkisMod;
import com.hzhe9.skis.registry.ModCreativeTabs;
import com.hzhe9.skis.registry.ModItems;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ArmorMaterials;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod(Constants.MOD_ID)
public final class SkisForge {
	public static final DeferredRegister<Item> ITEMS =
			DeferredRegister.create(ForgeRegistries.ITEMS, Constants.MOD_ID);
	public static final DeferredRegister<CreativeModeTab> TABS =
			DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Constants.MOD_ID);

	public static final RegistryObject<Item> MODERN_SKI = ITEMS.register("modern_ski",
			() -> new ForgeSkiBootItem(ArmorMaterials.LEATHER,
					new Item.Properties().stacksTo(1).durability(390)));
	public static final RegistryObject<Item> SNOWBOARD = ITEMS.register("snowboard",
			() -> new ForgeSkiBootItem(ArmorMaterials.LEATHER,
					new Item.Properties().stacksTo(1).durability(390)));
	public static final RegistryObject<Item> SKI_POLE = ITEMS.register("ski_pole",
			() -> ModItems.createSkiPole());

	public static final RegistryObject<CreativeModeTab> SKI_TAB = TABS.register("ski",
			() -> ModCreativeTabs.build(CreativeModeTab::builder));

	public SkisForge() {
		IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
		ITEMS.register(modBus);
		TABS.register(modBus);
		modBus.addListener(this::commonSetup);

		SkisNetwork.register();
		ForgeEvents.register();
	}

	private void commonSetup(FMLCommonSetupEvent event) {
		event.enqueueWork(() -> {
			ModItems.bind(MODERN_SKI.get(), SNOWBOARD.get(), SKI_POLE.get());
			SkisMod.logLoaded();
		});
	}
}
