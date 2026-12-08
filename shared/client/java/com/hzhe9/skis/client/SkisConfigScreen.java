package com.hzhe9.skis.client;

import com.hzhe9.skis.config.SkisConfig;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

public class SkisConfigScreen extends Screen {
	private static final int ROW_WIDTH = 220;
	private static final int ROW_HEIGHT = 20;
	private static final int ROW_SPACING = 26;
	private static final int BLOCK_HEIGHT = ROW_SPACING * 3 + ROW_HEIGHT;

	private final Screen parent;

	public SkisConfigScreen(Screen parent) {
		super(CommonComponents.EMPTY);
		this.parent = parent;
	}

	public static Screen create(Screen parent) {
		return new SkisConfigScreen(parent);
	}

	@Override
	protected void init() {
		int centerX = this.width / 2;
		int x = centerX - ROW_WIDTH / 2;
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

	private static CycleButton<Boolean> toggle(int x, int y, Component label, boolean initial,
			java.util.function.Consumer<Boolean> setter) {
		return CycleButton.booleanBuilder(
						Component.translatable("skis.config.on"),
						Component.translatable("skis.config.off"),
						initial)
				.create(x, y, ROW_WIDTH, ROW_HEIGHT, label, (button, value) -> setter.accept(value));
	}

	@SuppressWarnings("removal")
	@Override
	public void onClose() {
		this.minecraft.setScreenAndShow(this.parent);
	}
}
