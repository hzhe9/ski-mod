package com.hzhe9.skis.registry;

import java.util.function.Supplier;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;

/**
 * <b>独立创造标签页</b>「滑雪装备」（{@code itemGroup.skis}）。
 *
 * <p>模组自己一页，不往原版「工具与实用设施」里塞：内容 = 6 款双板 + 6 款单板（{@link ModItems#VARIANTS}
 * 的顺序）+ 1 根滑雪杖。每款板只差外观（{@code CustomModelData} 与 {@code display.Name}），数值相同。
 *
 * <p>标签页 id {@code skis:ski} 与 {@code lang} 里的 {@code itemGroup.skis} 是一对，改名要一起改。
 *
 * <p>这里只<b>造</b>这一页，注册交给各加载器模块（Fabric 直接 {@code Registry.register}；Forge 走
 * {@code DeferredRegister}）—— 两边的注册时机不同，注册动作不能放在共享代码里。
 *
 * <p><b>与 26.2 的差异（API）</b>：26.2 直接 {@code new CreativeModeTab.Builder(Row.TOP, 0)}；
 * 1.20.1 的 Fabric 必须走 {@code FabricItemGroup.builder()}（它额外接管「物品归组」那条注册路径），
 * 所以本方法收一个 {@code Supplier<CreativeModeTab.Builder>}：Fabric 传
 * {@code FabricItemGroup::builder}、Forge 传 {@code CreativeModeTab::builder}。
 * 页的<b>内容</b>（标题 / 图标 / 条目顺序）只有这一份，两个加载器不再各抄一遍。
 */
public final class ModCreativeTabs {
	private ModCreativeTabs() {
	}

	/**
	 * 造出「滑雪装备」这一页。
	 *
	 * @param builderFactory 加载器自己的 builder 工厂（Fabric {@code FabricItemGroup::builder}、
	 *                       Forge {@code CreativeModeTab::builder}）
	 */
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
