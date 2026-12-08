package com.hzhe9.skis.fabric.client;

import com.hzhe9.skis.client.SkisConfigScreen;

import net.minecraft.client.gui.screens.Screen;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

public final class SkisModMenuIntegration implements ModMenuApi {
	@Override
	public ConfigScreenFactory<Screen> getModConfigScreenFactory() {
		return SkisConfigScreen::new;
	}
}
