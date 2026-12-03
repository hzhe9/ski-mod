package com.hzhe9.skis.forge;

import com.hzhe9.skis.platform.SkiPlatform;

import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLEnvironment;

/** Forge 侧的 {@link SkiPlatform}：{@code ModList} 回答「装没装」，{@code FMLEnvironment.dist} 回答「是不是客户端」。 */
public final class ForgePlatform implements SkiPlatform {
	@Override
	public boolean isModLoaded(String modId) {
		return ModList.get().isLoaded(modId);
	}

	@Override
	public boolean isPhysicalClient() {
		return FMLEnvironment.dist.isClient();
	}
}
