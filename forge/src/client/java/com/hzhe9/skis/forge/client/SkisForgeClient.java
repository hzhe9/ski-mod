package com.hzhe9.skis.forge.client;

import com.hzhe9.skis.Constants;
import com.hzhe9.skis.client.BoardArmorRenderer;
import com.hzhe9.skis.client.SkisClient;
import com.hzhe9.skis.client.SkisConfigScreen;
import com.hzhe9.skis.forge.SkisNetwork;
import com.hzhe9.skis.platform.SkiPlatforms;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Forge 客户端入口（1.20.1）：发包通道 / 模型层 / 脚部外观 / tick / 连服。
 *
 * <p>与 {@code SkisFabricClient} 一一对应，只有两处因 API 不同而改写：
 * <ul>
 *   <li>发包：Fabric 的 {@code ClientPlayNetworking} → {@link SkisNetwork}（SimpleChannel）；</li>
 *   <li>脚部外观：Fabric 的 {@code ArmorRenderer} → Forge 的 {@link IClientItemExtensions#getGenericArmorModel}
 *       （详见 {@link BoardArmorModel}）。</li>
 * </ul>
 */
public final class SkisForgeClient {
	/** 物品 → 它的脚部外观模型（按需烘焙后缓存，与 Fabric 侧 {@code BoardArmorAdapter} 同一套缓存策略）。 */
	private static final Map<Item, BoardArmorModel> MODELS = new ConcurrentHashMap<>();

	private SkisForgeClient() {
	}

	/**
	 * <b>模组列表里的「Config」按钮</b>：Forge 自带的扩展点，不需要 ModMenu。
	 *
	 * <p><b>为什么不用 {@code ModLoadingContext.get()}</b>：它是个 ThreadLocal，只有「正在构造某个模组」
	 * 的那条线程上 activeContainer 才是 skis；取不到就退回 <b>minecraft</b> 那个容器 ——
	 * 在客户端 setup 里那样注册，扩展点会挂到 minecraft 上，skis 那行的按钮根本不会出现。
	 * 这里直接拿 skis 自己的 {@code ModContainer} 注册，与线程 / 时机都无关。
	 *
	 * <p>本类只在物理客户端被引用（{@code @Mod.EventBusSubscriber(value = Dist.CLIENT)}），
	 * 专用服务端不会加载它，所以这里出现的客户端类型（{@code ConfigScreenHandler}、
	 * {@code SkisConfigScreen}）在服务端不是问题。
	 */
	private static void registerConfigScreen() {
		ModList.get().getModContainerById(Constants.MOD_ID).ifPresent(container ->
				container.registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
						() -> new ConfigScreenHandler.ConfigScreenFactory(
								(mc, parent) -> new SkisConfigScreen(parent))));
	}

	/** 物品构造里调（只在物理客户端）：给它挂一个 {@link IClientItemExtensions}。 */
	public static IClientItemExtensions extensionsFor(Item item) {
		return new IClientItemExtensions() {
			@Override
			public Model getGenericArmorModel(LivingEntity entity, ItemStack stack, EquipmentSlot slot,
					HumanoidModel<?> original) {
				if (slot != EquipmentSlot.FEET) {
					return null;
				}
				BoardArmorModel model = MODELS.computeIfAbsent(item, BoardArmorModel::new);
				// 渲染在同一矩阵栈上紧接着发生，所以「这一帧画谁、哪一件」直接存在模型上
				model.prepare(entity, stack);
				return model;
			}
		};
	}

	/** 客户端 setup：装 ClientLink + 共享初始化（与 Fabric 的 onInitializeClient 顺序一致）。 */
	@Mod.EventBusSubscriber(modid = Constants.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
	public static final class ModBus {
		@SubscribeEvent
		public static void clientSetup(FMLClientSetupEvent event) {
			// 「Mods → skis → Config」按钮：扩展点要在玩家打开模组列表之前就挂上
			registerConfigScreen();
			event.enqueueWork(() -> {
				SkiPlatforms.setClientLink(new SkiPlatforms.ClientLink() {
					@Override
					public void send(ResourceLocation channel, FriendlyByteBuf buf) {
						if (Minecraft.getInstance().getConnection() == null) {
							return;   // 共享代码的 sendKeys 不判 canSend，这里必须兜住
						}
						SkisNetwork.sendToServer(channel, buf);
					}

					@Override
					public boolean canSend(ResourceLocation channel) {
						// 1.20.1 的 Forge 没有「某条自定义通道对端注册没注册」的查询；
						// 连着服务器就认为可发（对端没装时原版会丢弃未知通道的包）。
						return Minecraft.getInstance().getConnection() != null;
					}
				});

				SkisClient.initClient();
			});
		}

		@SubscribeEvent
		public static void registerLayers(EntityRenderersEvent.RegisterLayerDefinitions event) {
			for (SkisClient.BoardSpec spec : SkisClient.boardSpecs()) {
				event.registerLayerDefinition(spec.layer(), spec.layerDefinition());
			}
		}
	}

	/** 运行时事件：tick 与连服。 */
	@Mod.EventBusSubscriber(modid = Constants.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
	public static final class ForgeBus {
		@SubscribeEvent
		public static void clientTick(TickEvent.ClientTickEvent event) {
			if (event.phase == TickEvent.Phase.END) {
				SkisClient.clientTick(Minecraft.getInstance());
			}
		}

		@SubscribeEvent
		public static void loggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
			SkisClient.onClientJoin(Minecraft.getInstance());
		}
	}

	/**
	 * 一块板的脚部外观模型。
	 *
	 * <p>Forge 1.20.1 的 {@code HumanoidArmorLayer} 会先把玩家模型的姿态
	 * {@code copyPropertiesTo} 到传入的 {@code HumanoidModel}、再调
	 * {@code IClientItemExtensions.getGenericArmorModel(...)} 拿一个 {@link Model}、
	 * 最后在同一个矩阵栈上 {@code renderToBuffer}。所以这里只需要「忽略自己的骨架，
	 * 把 {@link BoardArmorRenderer} 画出来」——坐标系与 Fabric 的 {@code ArmorRenderer} 完全相同。
	 */
	private static final class BoardArmorModel extends Model {
		private final SkisClient.BoardSpec spec;
		private BoardArmorRenderer renderer;
		/** 本次渲染的对象与物品栈（由 {@link #prepare} 在渲染前一刻写入，同一帧顺序调用）。 */
		private LivingEntity entity;
		private ItemStack stack = ItemStack.EMPTY;

		private BoardArmorModel(Item item) {
			super(RenderType::entityCutoutNoCull);
			this.spec = findSpec(item);
		}

		private static SkisClient.BoardSpec findSpec(Item item) {
			for (SkisClient.BoardSpec candidate : SkisClient.boardSpecs()) {
				if (candidate.item() == item) {
					return candidate;
				}
			}
			throw new IllegalStateException("没有对应的板模型: " + item);
		}

		private void prepare(LivingEntity entity, ItemStack stack) {
			this.entity = entity;
			this.stack = stack;
		}

		@Override
		public void renderToBuffer(PoseStack poseStack, VertexConsumer buffer, int packedLight, int packedOverlay,
				float red, float green, float blue, float alpha) {
			if (this.renderer == null) {
				this.renderer = new BoardArmorRenderer(
						this.spec.modelFactory().apply(Minecraft.getInstance().getEntityModels().bakeLayer(this.spec.layer())),
						this.spec.texture(), this.spec.textureBase());
			}
			// 护甲层传进来的是 armorCutoutNoCull 的缓冲；贴图由 BoardArmorRenderer 自己选，
			// 所以拿实体渲染那一份 bufferSource 重新取 entityCutout 的缓冲。
			this.renderer.render(poseStack, Minecraft.getInstance().renderBuffers().bufferSource(),
					this.stack, this.entity, EquipmentSlot.FEET, packedLight);
		}
	}
}
