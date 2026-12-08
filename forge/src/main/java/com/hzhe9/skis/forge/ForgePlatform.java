package com.hzhe9.skis.forge;

import com.hzhe9.skis.platform.SkiPlatform;

import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLPaths;

public final class ForgePlatform implements SkiPlatform {
	@Override
	public boolean isModLoaded(String modId) {
		return ModList.get().isLoaded(modId);
	}

	@Override
	public boolean isPhysicalClient() {
		return FMLEnvironment.dist.isClient();
	}

	@Override
	public java.nio.file.Path configDir() {
		return FMLPaths.CONFIGDIR.get();
	}
}
