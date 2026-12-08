package com.hzhe9.skis.item;

import com.hzhe9.skis.SkiBoost;
import com.hzhe9.skis.SkisMod;
import com.hzhe9.skis.SwingHooks;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

public class SkiPoleItem extends Item {
	private static final int COOLDOWN_TICKS = 10;

	public SkiPoleItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);

		if (!SkisMod.isSkiFeet(player.getItemBySlot(EquipmentSlot.FEET))) {
			return InteractionResultHolder.pass(stack);
		}

		if (player.getCooldowns().isOnCooldown(stack.getItem())) {
			return InteractionResultHolder.fail(player.getItemInHand(hand));
		}

		if (level.isClientSide()) {
			SwingHooks.triggerSwing(player);
		} else {
			SkiBoost.burst(player);
			player.getCooldowns().addCooldown(stack.getItem(), COOLDOWN_TICKS);
			level.playSound(null, player.getX(), player.getY(), player.getZ(),
					SoundEvents.SNOW_BREAK, SoundSource.PLAYERS, 0.7F, 1.6F);
			}

		return InteractionResultHolder.success(player.getItemInHand(hand));
	}
}
