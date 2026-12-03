package com.hzhe9.skis.forge;

import com.hzhe9.skis.Constants;
import com.hzhe9.skis.SkisMod;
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

/**
 * Forge 1.20.1 入口：物品注册、创造页。
 *
 * <p>与 {@code SkisFabric} 一一对应：物品实例、创造页内容在构造里登记，
 * 差异只在「Forge 用 {@link DeferredRegister} 而不是直接写注册表」、「1.20.1 的 Forge
 * 没有裸 {@code ResourceLocation} 通道，得用 {@code SimpleChannel} 包一层」（见 {@link SkisNetwork}）、
 * 「服务端事件用 {@code ForgeEventBus}」（见 {@link ForgeEvents}）。
 */
@Mod(Constants.MOD_ID)
public final class SkisForge {
	public static final DeferredRegister<Item> ITEMS =
			DeferredRegister.create(ForgeRegistries.ITEMS, Constants.MOD_ID);
	public static final DeferredRegister<CreativeModeTab> TABS =
			DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Constants.MOD_ID);

	/**
	 * 两块板用 Forge 侧的子类而不是 {@link ModItems#createModernSki()}：
	 * 脚部外观必须走 {@code Item#initializeClient}（Forge 1.20.1 没有 Fabric 的 {@code ArmorRenderer}），
	 * 那个钩子只能覆写本类的方法。材质 / 属性 / 数值与工厂逐字一致。
	 */
	public static final RegistryObject<Item> MODERN_SKI = ITEMS.register("modern_ski",
			() -> new ForgeSkiBootItem(ArmorMaterials.LEATHER,
					new Item.Properties().stacksTo(1).durability(390)));
	public static final RegistryObject<Item> SNOWBOARD = ITEMS.register("snowboard",
			() -> new ForgeSkiBootItem(ArmorMaterials.LEATHER,
					new Item.Properties().stacksTo(1).durability(390)));
	public static final RegistryObject<Item> SKI_POLE = ITEMS.register("ski_pole",
			() -> ModItems.createSkiPole());

	/** 创造页「滑雪装备」（id 与 Fabric 侧一致：{@code skis:ski}）。 */
	public static final RegistryObject<CreativeModeTab> SKI_TAB = TABS.register("ski",
			() -> CreativeModeTab.builder()
					.title(Component.translatable("itemGroup.skis"))
					.icon(() -> new ItemStack(ModItems.MODERN_SKI))
					.displayItems((params, entries) -> {
						for (String variant : ModItems.VARIANTS) {
							entries.accept(ModItems.variantStack(ModItems.MODERN_SKI, "modern_ski", variant));
							entries.accept(ModItems.variantStack(ModItems.SNOWBOARD, "snowboard", variant));
						}
						entries.accept(new ItemStack(ModItems.SKI_POLE));
					})
					.build());

	public SkisForge() {
		IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
		ITEMS.register(modBus);
		TABS.register(modBus);
		modBus.addListener(this::commonSetup);

		// 一条 Raw 通道（skis:raw），内部按 ResourceLocation 分发到三个共享 receiver
		SkisNetwork.register();
		ForgeEvents.register();
	}

	/** 注册完成后把实例交回共享代码（{@link ModItems#bind} 会写 {@code SkisMod} 的字段）。 */
	private void commonSetup(FMLCommonSetupEvent event) {
		event.enqueueWork(() -> {
			ModItems.bind(MODERN_SKI.get(), SNOWBOARD.get(), SKI_POLE.get());
			SkisMod.logLoaded();
		});
	}
}
