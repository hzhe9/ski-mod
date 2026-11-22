package com.hzhe9.skis.mixin.client.compat;

import com.hzhe9.skis.platform.SkiPlatforms;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * <b>客户端 mixin 配置的开关</b>：物理服务端上把整份 {@code skis.client.mixins.json} 关掉。
 *
 * <p>为什么必须有：本模组的 jar 一份同发两端，客户端 mixin 的目标（{@code LocalPlayer}、{@code Camera}、
 * {@code GameRenderer}…）在专用服务端里根本不存在。Mixin 的 {@code "client"} 列表在开发环境里
 * 不一定被判成客户端侧（side 可能是 UNKNOWN），照样去解析目标类 —— 服务端启动时就会撞上
 * {@code Attempted to load class ... which is not present on the dedicated server}。
 * 在这里先答「不是客户端」，Mixin 就不会去碰那些目标。
 */
public class SkisClientSideMixinPlugin implements IMixinConfigPlugin {
	@Override
	public void onLoad(String mixinPackage) {
	}

	@Override
	public String getRefMapperConfig() {
		return null;
	}

	@Override
	public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
		return SkiPlatforms.get().isPhysicalClient();
	}

	@Override
	public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
	}

	@Override
	public List<String> getMixins() {
		return null;
	}

	@Override
	public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
	}

	@Override
	public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
	}
}
