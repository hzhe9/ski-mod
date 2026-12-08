package com.hzhe9.skis.mixin.client;

import com.hzhe9.skis.SkisMod;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ItemStack.class)
public abstract class SkiHoverNameMixin {
	@Inject(method = "getHoverName", at = @At("RETURN"), cancellable = true)
	private void skis$noItalicBoardName(CallbackInfoReturnable<Component> cir) {
		ItemStack self = (ItemStack) (Object) this;
		if (!SkisMod.isSkiFeet(self)) {
			return;
		}
		Component hoverName = cir.getReturnValue();
		if (hoverName == null) {
			return;
		}
		cir.setReturnValue(hoverName.copy().withStyle(style -> style.withItalic(false)));
	}
}
