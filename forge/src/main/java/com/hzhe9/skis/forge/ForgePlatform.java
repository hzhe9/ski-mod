package com.hzhe9.skis.forge;

import com.hzhe9.skis.platform.SkiPlatform;

import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLPaths;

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

	/** {@code config/skis.json} 落在 Forge 的 config 目录下（{@code FMLPaths.CONFIGDIR}）。 */
	@Override
	public java.nio.file.Path configDir() {
		return FMLPaths.CONFIGDIR.get();
	}
}
