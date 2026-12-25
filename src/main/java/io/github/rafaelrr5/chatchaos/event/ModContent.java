package io.github.rafaelrr5.chatchaos.event;

import io.github.rafaelrr5.chatchaos.ChatChaos;
import io.github.rafaelrr5.chatchaos.event.ChaosEvents.ChaosEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;

/** Monsters and items of the other installed mods, for the modded_mob and modded_item events. */
public final class ModContent {
	private static final double MAX_HEALTH = 40, MAX_DAMAGE = 10, MAX_WIDTH = 2.5;
	private static final TagKey<EntityType<?>> BOSSES =
			TagKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath("c", "bosses"));

	private ModContent() {}

	static void addEvents(MinecraftServer server, List<String> blocklist, Map<String, ChaosEvent> out) {
		List<EntityType<?>> mobs = mobs(blocklist);
		List<ItemStack> items = items(server, blocklist);
		if (!mobs.isEmpty()) {
			out.put("modded_mob", new ChaosEvent("modded_mob", false, true, null, (p, r) -> {
				EntityType<?> type = mobs.get(r.nextInt(mobs.size()));
				if (!ChaosEvents.ring(p, type, 1, 5.0, r)) return false;
				announce(p, type.getDescription());
				return true;
			}));
		}
		if (!items.isEmpty()) {
			out.put("modded_item", new ChaosEvent("modded_item", false, false, null, (p, r) -> {
				ItemStack stack = items.get(r.nextInt(items.size())).copy();
				announce(p, stack.getHoverName());
				return ChaosEvents.give(p, stack);
			}));
		}
		ChatChaos.LOGGER.info("Chat Chaos: {} monsters and {} items from other mods can appear", mobs.size(), items.size());
	}

	/** Which mob or item it was, above the hotbar; the player has the mod, so their game translates the name. */
	private static void announce(ServerPlayer p, net.minecraft.network.chat.Component name) {
		p.displayClientMessage(name, true);
	}

	private static boolean usable(Identifier id, List<String> blocklist) {
		return !id.getNamespace().equals("minecraft") && !blocklist.contains(id.getNamespace()) && !blocklist.contains(id.toString());
	}

	/** Monsters other mods add, without bosses and others that would end the run at once. */
	public static List<EntityType<?>> mobs(List<String> blocklist) {
		List<EntityType<?>> out = new ArrayList<>();
		for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
			if (!usable(BuiltInRegistries.ENTITY_TYPE.getKey(type), blocklist)) continue;
			if (type.getCategory() != MobCategory.MONSTER || !type.canSummon() || type.getWidth() > MAX_WIDTH) continue;
			if (type.builtInRegistryHolder().is(BOSSES) || !DefaultAttributes.hasSupplier(type)) continue;
			@SuppressWarnings("unchecked") // only living entities have a supplier
			AttributeSupplier stats = DefaultAttributes.getSupplier((EntityType<? extends LivingEntity>) type);
			if (value(stats, Attributes.MAX_HEALTH) > MAX_HEALTH || value(stats, Attributes.ATTACK_DAMAGE) > MAX_DAMAGE) continue;
			out.add(type);
		}
		return out;
	}

	private static double value(AttributeSupplier stats, Holder<Attribute> attribute) {
		return stats.hasAttribute(attribute) ? stats.getBaseValue(attribute) : 0;
	}

	/** Items other mods add that have a recipe, which leaves out creative-only and unfinished ones. */
	public static List<ItemStack> items(MinecraftServer server, List<String> blocklist) {
		Map<Item, ItemStack> out = new LinkedHashMap<>();
		var context = SlotDisplayContext.fromLevel(server.overworld());
		for (RecipeHolder<?> recipe : server.getRecipeManager().getRecipes()) {
			try {
				for (var display : recipe.value().display()) {
					ItemStack result = display.result().resolveForFirstStack(context);
					if (result.isEmpty() || !usable(BuiltInRegistries.ITEM.getKey(result.getItem()), blocklist)) continue;
					out.putIfAbsent(result.getItem(), result.copyWithCount(1));
				}
			} catch (RuntimeException e) {
				// Another mod's recipe type that can't say what it makes: skip that recipe, keep the rest.
				ChatChaos.LOGGER.debug("Chat Chaos: recipe {} skipped", recipe.id(), e);
			}
		}
		return List.copyOf(out.values());
	}
}
