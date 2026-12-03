package com.hzhe9.skis.forge;

import com.hzhe9.skis.item.SkiBootItem;

import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.Item;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

import java.lang.reflect.Method;
import java.util.function.Consumer;

/**
 * Forge 侧的脚部装备：除了挂「脚部外观」钩子，行为（护甲值、移动速度修饰符、耐久）与
 * {@code ModItems.createModernSki()} 完全一致。
 *
 * <p>外观钩子 {@code Item#initializeClient}（Forge 在 {@code Item} 构造里、物理客户端才会调）
 * 的实现体在 {@code forge/src/client} 那个 sourceSet 里（它要用 {@code SkisClient.boardSpecs()} 与
 * 烘焙好的模型层）。main sourceSet 看不到 client 的产物（client 反过来依赖 main，直接用会成环），
 * 所以这里只做一次反射解析，取到 {@code SkisForgeClient.extensionsFor(Item)} 就缓存住。
 * 服务端永远不会走到这里（{@code Item.initClient} 判 {@code Dist.CLIENT}）。
 */
public class ForgeSkiBootItem extends SkiBootItem {
	private static Method extensionsFactory;

	public ForgeSkiBootItem(ArmorMaterial material, Properties properties) {
		super(material, properties);
	}

	@Override
	public void initializeClient(Consumer<IClientItemExtensions> consumer) {
		try {
			Method factory = extensionsFactory;
			if (factory == null) {
				factory = Class.forName("com.hzhe9.skis.forge.client.SkisForgeClient")
						.getMethod("extensionsFor", Item.class);
				extensionsFactory = factory;
			}
			consumer.accept((IClientItemExtensions) factory.invoke(null, this));
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("skis: 取不到 Forge 客户端物品扩展", e);
		}
	}
}
