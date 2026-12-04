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
 * <p><b>为什么钉在 {@code ItemStack#getHoverName()} 而不是 {@code getStyledHoverName()}</b>：
 * 26.2 里「斜体」有<b>两条各自成文的渲染路径</b>，两者唯一的共同上游就是这个方法（{@code javap -c}
 * 回读 {@code minecraft-merged.jar}）：
 *
 * <pre>{@code
 * // ItemStack.getHoverName()：原样返回，不加任何样式
 * Component n = getCustomName(); if (n != null) return n; return getItemName();
 *
 * // ① 背包 tooltip：ItemStack.getStyledHoverName()
 * MutableComponent c = Component.empty().append(getHoverName()).withStyle(getRarity().color());
 * if (has(DataComponents.CUSTOM_NAME)) c.withStyle(ChatFormatting.ITALIC);   // 返回值被丢弃
 * return c;
 *
 * // ② 热栏浮名（滚轮选中时物品名浮在快捷栏上方）：Hud.extractSelectedItemName(GuiGraphicsExtractor)
 * MutableComponent c = Component.empty().append(lastToolHighlight.getHoverName()).withStyle(getRarity().color());
 * if (lastToolHighlight.has(DataComponents.CUSTOM_NAME)) c.withStyle(ChatFormatting.ITALIC);
 * // …量宽度，textWithBackdrop 画出来
 * }</pre>
 *
 * <p>② 是 {@code Hud} 里<b>自己重写的一份</b> ITALIC 逻辑，<b>不</b>经过 {@code getStyledHoverName}
 * —— 上一版只拦 {@code getStyledHoverName} 的 RETURN，背包正常、热栏照旧斜体，原因就在这里。
 *
 * <p>改在共同上游 {@code getHoverName} 的 RETURN 处，按 {@link ItemStack} 身份
 * （{@link SkisMod#isSkiFeet}，只认本模组的双板 / 单板）把返回组件的最外层样式强制
 * {@code withItalic(false)}：两条路径都把这个组件当子组件 append 到它们自己的 ITALIC 根下面，
 * 而子组件的<b>显式</b> {@code italic=false} 会盖掉父层的 {@code true}（{@code Style} 继承是「显式值优先」），
 * 所以两面一起不斜体，不需要在 {@code Hud} 上再挂第二个 mixin。
 *
 * <p>顺带盖住旧做法（在 {@code custom_name} 里写 {@code italic=false}）的漏网场景：凡是从
 * {@code getHoverName} 出来的名字（旧存档物品、别的模组重建的 stack、数据包）都会被清掉斜体。
 *
 * <p><b>只改显示</b>：不动 {@code CUSTOM_NAME} 组件本身（存档内容、配方产出、创造栏、掉落物完全一致），
 * 也不改注册 id / 资源文件名；只在客户端加载（{@code skis.client.mixins.json}，物理服务端由
 * {@code SkisClientSideMixinPlugin} 整份关掉）。物品的其它逻辑都不读这个方法。
 */
@Mixin(ItemStack.class)
public abstract class SkiHoverNameMixin {
	@Inject(method = "getHoverName", at = @At("RETURN"), cancellable = true)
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
