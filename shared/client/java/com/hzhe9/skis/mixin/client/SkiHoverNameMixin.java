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
 * <p>26.2 的 {@code ItemStack#getStyledHoverName()} 是工具提示标题的<b>唯一来源</b>（{@code getTooltipLines}
 * 第一行直接 {@code add(getStyledHoverName())}）。它的结构是：
 *
 * <pre>{@code
 * MutableComponent c = Component.empty().append(getHoverName()).withStyle(getRarity().color());
 * if (has(DataComponents.CUSTOM_NAME)) c.withStyle(ChatFormatting.ITALIC);   // 返回值被丢弃
 * return c;
 * }</pre>
 *
 * <p>也就是说：<b>没有显式 italic 的子组件会继承这层 ITALIC</b>。上一轮在 {@code custom_name} 里写
 * {@code italic=false} 只在「那个组件带着这层样式」时才有效 —— 任何一条把名字重建 / 重新序列化时丢掉样式的
 * 路径（旧存档里的物品、别的模组改写的 stack、数据包）都会让名字重新变斜体。这里在 RETURN 处按
 * {@link ItemStack} 身份（{@link SkisMod#isSkiFeet}，只认本模组的双板 / 单板）把<b>最外层</b>样式
 * 强制 {@code withItalic(false)} —— 子组件仍是 null 的会继承 false，显式 false 的原样保留，
 * 所以不论名字从哪条路径来都不会斜体。
 *
 * <p><b>只改显示</b>：不动 {@code CUSTOM_NAME} 组件本身（存档内容、配方产出、创造栏、掉落物完全一致），
 * 也不改注册 id / 资源文件名；只在客户端加载（{@code skis.client.mixins.json}，物理服务端由
 * {@code SkisClientSideMixinPlugin} 整份关掉）。物品的其它逻辑都不读这个方法。
 */
@Mixin(ItemStack.class)
public abstract class SkiHoverNameMixin {
	@Inject(method = "getStyledHoverName", at = @At("RETURN"), cancellable = true)
	private void skis$noItalicBoardName(CallbackInfoReturnable<Component> cir) {
		ItemStack self = (ItemStack) (Object) this;
		if (!SkisMod.isSkiFeet(self)) {
			return;   // 不是本模组的板（含雪杖）：保持原版
		}
		Component styled = cir.getReturnValue();
		if (styled == null) {
			return;
		}
		cir.setReturnValue(styled.copy().withStyle(style -> style.withItalic(false)));
	}
}
