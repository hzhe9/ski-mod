package com.hzhe9.skis.client;

import com.hzhe9.skis.config.SkisConfig;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/**
 * <b>设置页（手写原版控件，不引 Cloth Config）</b>：三个开关 + 完成按钮。
 *
 * <p>写法与加载器无关，放在 {@code shared/client}：
 * <ul>
 *   <li>Forge —— 客户端初始化时用 {@code ModLoadingContext#registerExtensionPoint} 挂
 *       {@code ConfigScreenHandler.ConfigScreenFactory}，模组列表（Mods）里 skis 的「Config」按钮直接打开本页，
 *       <b>不需要 ModMenu</b>；</li>
 *   <li>Fabric —— Mod Menu 的配置工厂（{@code fabric/src/client/.../SkisModMenuIntegration}）把这一页交给
 *       Mod Menu 的「配置」按钮；玩家没装 Mod Menu 时那个入口类根本不会被加载，本页只是没人打开而已。</li>
 * </ul>
 *
 * <p><b>三个开关</b>（文案全走翻译键，代码里不内联文案）：
 * {@code skis.config.view_follows_steering}（默认开）、{@code skis.config.flip_reward}（默认开）、
 * {@code skis.config.flip_penalty}（默认开）；每个开关的 {@code on / off} 用
 * {@code skis.config.on} / {@code skis.config.off}。改动<b>立刻写进 {@code config/skis.json}</b>，
 * 三个开关都是「下次判定时读」，所以关掉设置页就即时生效，不用重启。
 *
 * <p><b>没有标题</b>：打开者本身已经写着模组名，页内再挂一行是重复的一句。控件块按
 * 「三行开关 + 完成按钮」的总高度垂直居中。
 *
 * <p>用 {@code CycleButton}（原版「开 / 关」那种两态按钮），不自己画字 —— 跨版本最稳。
 * 1.20.1 的 {@code Screen} 没有 {@code setScreenAndShow}，关闭时走 {@code Minecraft#setScreen(parent)}。
 */
public class SkisConfigScreen extends Screen {
	/** 一行控件的宽度与高度（与原版按钮同尺寸）。 */
	private static final int ROW_WIDTH = 220;
	private static final int ROW_HEIGHT = 20;
	/** 行距（含 6 像素间隙）。 */
	private static final int ROW_SPACING = 26;
	/** 控件块总高：三行开关（各占一个 {@link #ROW_SPACING}）＋ 完成按钮那一行 → 垂直居中用。 */
	private static final int BLOCK_HEIGHT = ROW_SPACING * 3 + ROW_HEIGHT;

	/** 从哪一页打开的（Mod Menu / 模组列表）：关掉时回到那一页，而不是直接回游戏。 */
	private final Screen parent;

	public SkisConfigScreen(Screen parent) {
		// 没有标题：{@code Screen} 的 title 只被原版的无障碍 / 默认渲染用，这里给空组件。
		super(CommonComponents.EMPTY);
		this.parent = parent;
	}

	/** 供 ModMenu 工厂 / {@code ConfigScreenFactory} 之类的方法引用用（{@code SkisConfigScreen::new} 也行）。 */
	public static Screen create(Screen parent) {
		return new SkisConfigScreen(parent);
	}

	@Override
	protected void init() {
		int centerX = this.width / 2;
		int x = centerX - ROW_WIDTH / 2;
		// 没有标题行，三行开关 + 完成按钮整块按总高度垂直居中
		int y = (this.height - BLOCK_HEIGHT) / 2;

		this.addRenderableWidget(toggle(x, y,
				Component.translatable("skis.config.view_follows_steering"),
				SkisConfig.viewFollowsSteering(), SkisConfig::setViewFollowsSteering));
		y += ROW_SPACING;

		this.addRenderableWidget(toggle(x, y,
				Component.translatable("skis.config.flip_reward"),
				SkisConfig.flipReward(), SkisConfig::setFlipReward));
		y += ROW_SPACING;

		this.addRenderableWidget(toggle(x, y,
				Component.translatable("skis.config.flip_penalty"),
				SkisConfig.flipPenalty(), SkisConfig::setFlipPenalty));
		y += ROW_SPACING;

		this.addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> this.onClose())
				.bounds(x, y, ROW_WIDTH, ROW_HEIGHT)
				.build());
	}

	/** 一个两态开关：左边是名字，按下在开 / 关之间切，切换时立刻写盘。 */
	private static CycleButton<Boolean> toggle(int x, int y, Component label, boolean initial,
			java.util.function.Consumer<Boolean> setter) {
		// 1.20.1 的 booleanBuilder 只有 (开, 关) 两个参数：初始值走 withInitialValue，
		// 回调走 create 的 OnValueChange（26.2 那边是 booleanBuilder(on, off, initial)）。
		return CycleButton.booleanBuilder(
						Component.translatable("skis.config.on"),
						Component.translatable("skis.config.off"))
				.withInitialValue(initial)
				.create(x, y, ROW_WIDTH, ROW_HEIGHT, label, (button, value) -> setter.accept(value));
	}

	/** 关掉设置页：回到打开它的那一页（没有父页面时就是回游戏）。 */
	@Override
	public void onClose() {
		this.minecraft.setScreen(this.parent);
	}
}
