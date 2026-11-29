package com.hzhe9.skis.fabric;

import com.hzhe9.skis.platform.SkiPlatform;

import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;

/** Fabric 侧的 {@link SkiPlatform}：回答「装了哪个模组」与「当前是不是物理客户端」。 */
public final class FabricPlatform implements SkiPlatform {
	@Override
	public boolean isModLoaded(String modId) {
		return FabricLoader.getInstance().isModLoaded(modId);
	}

	@Override
	public boolean isPhysicalClient() {
		return FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT;
	}

	@Override
	public java.nio.file.Path configDir() {
		return FabricLoader.getInstance().getConfigDir();
	}
}
