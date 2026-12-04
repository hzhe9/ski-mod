package com.hzhe9.skis.mixin.client;

import com.hzhe9.skis.SkisMod;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * <b>只改显示：本模组滑雪板的名字不斜体。</b>
 *
 * <p><b>1.20.1 的接口差异（与 26.2 的那一份对照）</b>：26.2 注入的是
 * {@code ItemStack#getStyledHoverName}（该方法在 26.2 里是工具提示标题的唯一来源）。1.20.1
 * <b>没有这个方法</b>（{@code javap ItemStack} 只有 {@code getHoverName()} / {@code getDisplayName()} /
 * {@code getTooltipLines(Player, TooltipFlag)}），斜体是在 {@code getTooltipLines} 里套的：
 *
 * <pre>{@code
 * MutableComponent c = Component.empty().append(this.getHoverName()).withStyle(this.getRarity().color);
 * if (this.hasCustomHoverName()) c.withStyle(ChatFormatting.ITALIC);
 * list.add(c);
 * }</pre>
 *
 * <p>所以 1.20.1 的等价注入点是 <b>{@code getHoverName()}</b>：工具提示标题把它 {@code append} 成
 * <b>子组件</b>，而带<b>显式</b> {@code italic=false} 的子组件不会继承父组件后来套上的 ITALIC ——
 * 标签页里那层 {@code withStyle(ChatFormatting.ITALIC)} 照样执行，渲染出来却不斜体。
 * 这也正是 26.2 那份的意图（任何一条重建 / 重新序列化名字的路径都不该再把它变回斜体）：
 * 子组件在这里已经带上了显式 false，样式链下游再怎么套父级 ITALIC 都没用。
 *
 * <p><b>只改显示</b>：不动 {@code display.Name} 这个 NBT 组件本身（存档内容、配方产出、创造栏、
 * 掉落物完全一致），也不改注册 id / 资源文件名；只在客户端加载（{@code skis.client.mixins.json}，
 * 物理服务端由 {@code SkisClientSideMixinPlugin} 整份关掉）。物品的其它逻辑都不读这个方法。
 */
@Mixin(ItemStack.class)
public abstract class SkiHoverNameMixin {
	@Inject(method = "getHoverName", at = @At("RETURN"), cancellable = true)
	private void skis$noItalicBoardName(CallbackInfoReturnable<Component> cir) {
		ItemStack self = (ItemStack) (Object) this;
		if (!SkisMod.isSkiFeet(self)) {
			return;   // 不是本模组的板（含雪杖）：保持原版
		}
		Component hoverName = cir.getReturnValue();
		if (hoverName == null) {
			return;
		}
		cir.setReturnValue(hoverName.copy().withStyle(style -> style.withItalic(false)));
	}
}
