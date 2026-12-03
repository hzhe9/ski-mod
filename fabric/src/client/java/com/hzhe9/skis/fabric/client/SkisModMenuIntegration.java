package com.hzhe9.skis.fabric.client;

import com.hzhe9.skis.client.SkisConfigScreen;

import net.minecraft.client.gui.screens.Screen;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/**
 * <b>Mod Menu 的配置界面工厂</b>（Fabric 独立 entrypoint，{@code "modmenu"} 那个键）。
 *
 * <p>Mod Menu 只在装了它的时候才会读这个 entrypoint 并实例化本类 —— 玩家没装 Mod Menu 时
 * <b>这个类根本不会被加载</b>，{@code com.terraformersmc} 那几个类型也就不需要存在，所以不会崩。
 * 依赖是 {@code modCompileOnly}（只在编译期要它的接口，运行期由 Mod Menu 自己提供）。
 *
 * <p>返回的就是共享设置页 {@link SkisConfigScreen}（原版控件手写，和加载器无关）。
 * Forge 侧没有 Mod Menu，走的是 {@code ConfigScreenHandler.ConfigScreenFactory} 扩展点
 * （「Mods」列表里的 Config 按钮）。
 */
public final class SkisModMenuIntegration implements ModMenuApi {
	@Override
	public ConfigScreenFactory<Screen> getModConfigScreenFactory() {
		return SkisConfigScreen::new;
	}
}
