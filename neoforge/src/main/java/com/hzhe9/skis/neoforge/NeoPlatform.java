package com.hzhe9.skis.neoforge;

import com.hzhe9.skis.platform.SkiPlatform;

import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;

/** NeoForge 侧的 {@link SkiPlatform}：回答「装了哪个模组」与「当前是不是物理客户端」。 */
public final class NeoPlatform implements SkiPlatform {
	@Override
	public boolean isModLoaded(String modId) {
		return ModList.get().isLoaded(modId);
	}

	@Override
	public boolean isPhysicalClient() {
		return FMLEnvironment.getDist().isClient();
	}
}
