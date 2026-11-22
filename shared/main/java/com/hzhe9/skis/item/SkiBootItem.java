package com.hzhe9.skis.item;

import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;

/**
 * 脚部滑雪装备（1.20.1）：护甲走 {@link ArmorItem}，额外加一条「移动速度 +0.01」。
 *
 * <p>1.20.1 没有 {@code DataComponents.ATTRIBUTE_MODIFIERS}（1.20.5 才有），
 * 属性只能靠覆写 {@link #getDefaultAttributeModifiers(EquipmentSlot)} 这条老路。
 */
public class SkiBootItem extends ArmorItem {
	private static final java.util.UUID SKI_SPEED_MODIFIER_ID =
			java.util.UUID.nameUUIDFromBytes("skis:ski_speed".getBytes(java.nio.charset.StandardCharsets.UTF_8));
	private static final double SKI_SPEED_BONUS = 0.010D;

	public SkiBootItem(ArmorMaterial material, Properties properties) {
		super(material, ArmorItem.Type.BOOTS, properties);
	}

	@Override
	public Multimap<Attribute, AttributeModifier> getDefaultAttributeModifiers(EquipmentSlot slot) {
		ImmutableMultimap.Builder<Attribute, AttributeModifier> builder = ImmutableMultimap.builder();
		builder.putAll(super.getDefaultAttributeModifiers(slot));
		if (slot == EquipmentSlot.FEET) {
			builder.put(Attributes.MOVEMENT_SPEED,
					new AttributeModifier(SKI_SPEED_MODIFIER_ID, "ski_speed", SKI_SPEED_BONUS,
							AttributeModifier.Operation.ADDITION));
		}
		return builder.build();
	}
}
