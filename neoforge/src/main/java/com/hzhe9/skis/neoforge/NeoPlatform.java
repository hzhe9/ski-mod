package com.hzhe9.skis.neoforge;

import com.hzhe9.skis.platform.SkiPlatform;

import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;

public final class NeoPlatform implements SkiPlatform {
	@Override
	public boolean isModLoaded(String modId) {
		ModList list = ModList.get();
		return list != null && list.isLoaded(modId);
	}

	@Override
	public boolean isPhysicalClient() {
		return FMLEnvironment.getDist().isClient();
	}
}
