package com.hzhe9.skis.fabric;

import com.hzhe9.skis.platform.SkiPlatform;

import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;

/** Fabric 侧的 {@link SkiPlatform}：回答「装了哪个模组」与「当前是不是物理客户端」、给出 config 目录。 */
public final class FabricPlatform implements SkiPlatform {
	@Override
	public boolean isModLoaded(String modId) {
		return FabricLoader.getInstance().isModLoaded(modId);
	}

	@Override
	public boolean isPhysicalClient() {
		return FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT;
	}

	/** {@code config/skis.json} 落在 Fabric 的 config 目录下（{@code .minecraft/config}）。 */
	@Override
	public java.nio.file.Path configDir() {
		return FabricLoader.getInstance().getConfigDir();
	}
}
