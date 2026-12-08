package com.hzhe9.skis.forge;

import com.hzhe9.skis.item.SkiBootItem;

import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.Item;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

import java.lang.reflect.Method;
import java.util.function.Consumer;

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
