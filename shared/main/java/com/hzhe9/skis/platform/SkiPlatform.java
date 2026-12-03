package com.hzhe9.skis.platform;

/**
 * <b>加载器差异的唯一出口</b>：共享代码（{@code shared/}）不出现任何 {@code net.fabricmc} /
 * {@code net.neoforged} 类型，需要问「对方模组装没装」时只调这里。
 *
 * <p>实现由各加载器模块（{@code fabric/}、{@code neoforge/}）提供，通过
 * {@code META-INF/services} 注册，{@link SkiPlatforms} 在第一次用到时懒加载。
 * 用 ServiceLoader 而不是「入口里赋值」，是因为 mixin 配置插件（{@code SkisVividMoveMixinPlugin}）
 * 在模组入口之前就可能被调用，那时没有机会赋值。
 *
 * <p><b>发包不在这里</b>：客户端发包用的是各加载器的客户端类（Fabric {@code ClientPlayNetworking}、
 * NeoForge {@code ClientPacketDistributor}），在主源码集里引用它们会让专用服务端加载失败。
 * 那条路由客户端入口调 {@link SkiPlatforms#setClientLink} 装进来，见 {@link SkiPlatforms.ClientLink}。
 */
public interface SkiPlatform {
	/** 装了指定 mod id 的模组没有（Fabric: FabricLoader，NeoForge: ModList）。 */
	boolean isModLoaded(String modId);

	/** 当前是不是「物理客户端」（专用服务端为 false；客户端 mixin 配置靠它整份跳过）。 */
	boolean isPhysicalClient();

	/**
	 * <b>加载器的 config 目录</b>（Fabric {@code FabricLoader#getConfigDir()}、Forge {@code FMLPaths.CONFIGDIR}）：
	 * 配置文件 {@code config/skis.json}（{@code com.hzhe9.skis.config.SkisConfig}）就落在这里。
	 * 共享代码不认识这两个加载器的类型，所以路径也从这个出口拿。
	 *
	 * <p>默认实现是相对路径 {@code config}（只在没有加载器实现时兜底，不该被用到 ——
	 * 两个加载器都各自覆写了它）。
	 */
	default java.nio.file.Path configDir() {
		return java.nio.file.Paths.get("config");
	}
}
