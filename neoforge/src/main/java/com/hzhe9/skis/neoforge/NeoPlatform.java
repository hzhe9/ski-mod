package com.hzhe9.skis.neoforge;

import com.hzhe9.skis.platform.SkiPlatform;

import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.fml.loading.FMLPaths;

/** NeoForge 侧的 {@link SkiPlatform}：回答「装了哪个模组」与「当前是不是物理客户端」。 */
public final class NeoPlatform implements SkiPlatform {
	@Override
	public boolean isModLoaded(String modId) {
		ModList list = ModList.get();
		// mixin 配置插件（SkisVividMoveMixinPlugin）在 Mixin 解析配置阶段就会被问到，
		// 那时 FML 的 ModList 还没建好（ModList.get() == null）——当成「没装」，等目标类真正要应用时再问一次。
		return list != null && list.isLoaded(modId);
	}

	@Override
	public boolean isPhysicalClient() {
		return FMLEnvironment.getDist().isClient();
	}

	@Override
	public java.nio.file.Path configDir() {
		return FMLPaths.CONFIGDIR.get();
	}
}
