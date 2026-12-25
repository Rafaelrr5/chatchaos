package io.github.rafaelrr5.chatchaos.event;

import io.github.rafaelrr5.chatchaos.ChatChaos;
import io.github.rafaelrr5.chatchaos.Lang;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.clock.ClockTimeMarker;
import net.minecraft.world.clock.ClockTimeMarkers;
import net.minecraft.world.level.Level;
import net.minecraft.resources.ResourceKey;
import java.util.Set;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Everything chat can make happen. Each event acts on one player and returns false when it could not run. */
public final class ChaosEvents {
	@FunctionalInterface
	public interface Action {
		boolean run(ServerPlayer player, RandomSource random);
	}

	/**
	 * {@code lethal}: can kill a full-health player; only used when the config allows it.
	 * {@code hostile}: spawns hostile mobs, which vanish on Peaceful.
	 * {@code names}: title per language; null when it is in this mod's own language files.
	 */
	public record ChaosEvent(String id, boolean lethal, boolean hostile, Map<String, String> names, Action action) {
		public String title() {
			if (names == null) return Lang.get("chatchaos.event." + id);
			String name = names.getOrDefault(ChatChaos.config().language, names.get("en_us"));
			return name != null ? name : names.values().stream().findFirst().orElse(id);
		}
	}

	private static final Map<String, ChaosEvent> BUILT_IN = new LinkedHashMap<>();
	/** Built-in events plus the ones {@link EventLoader} found. */
	private static Map<String, ChaosEvent> all = Map.of();

	private static void add(String id, boolean lethal, Action action) {
		BUILT_IN.put(id, new ChaosEvent(id, lethal, id.equals("creeper_behind") || id.equals("zombie_horde"), null, action));
	}

	static {
		add("creeper_behind", false, (p, r) -> spawnBehind(p, type("creeper"), 3.0));
		add("zombie_horde", false, (p, r) -> ring(p, type("zombie"), 4, 7.0, r));
		add("diamonds", false, (p, r) -> give(p, new ItemStack(Items.DIAMOND, 3)));
		add("golden_apple", false, (p, r) -> give(p, new ItemStack(Items.GOLDEN_APPLE)));
		add("levitate", false, (p, r) -> effect(p, MobEffects.LEVITATION, 60, 0) & effect(p, MobEffects.SLOW_FALLING, 240, 0));
		add("launch", false, (p, r) -> {
			p.setDeltaMovement(p.getDeltaMovement().add(0, 1.6, 0));
			p.needsSync = true; // send the new motion to the client
			return effect(p, MobEffects.SLOW_FALLING, 200, 0);
		});
		add("speed_burst", false, (p, r) -> effect(p, MobEffects.SPEED, 300, 2));
		add("blindness", false, (p, r) -> effect(p, MobEffects.BLINDNESS, 80, 0));
		add("nausea", false, (p, r) -> effect(p, MobEffects.NAUSEA, 160, 0));
		add("jump_boost", false, (p, r) -> effect(p, MobEffects.JUMP_BOOST, 200, 3));
		add("glowing", false, (p, r) -> effect(p, MobEffects.GLOWING, 400, 0));
		add("hunger", false, (p, r) -> effect(p, MobEffects.HUNGER, 300, 1));
		add("feast", false, (p, r) -> {
			p.getFoodData().eat(20, 20f);
			return true;
		});
		add("chicken_rain", false, (p, r) -> {
			for (int i = 0; i < 12; i++) {
				var c = type("chicken").create(p.level(), EntitySpawnReason.EVENT);
				if (c == null) return false;
				c.snapTo(p.getX() + r.nextGaussian() * 3, p.getY() + 8 + r.nextInt(5), p.getZ() + r.nextGaussian() * 3, r.nextFloat() * 360, 0);
				p.level().addFreshEntity(c);
			}
			return true;
		});
		add("lightning_show", false, (p, r) -> {
			for (int i = 0; i < 3; i++) {
				LightningBolt bolt = ChaosEvents.<LightningBolt>type("lightning_bolt").create(p.level(), EntitySpawnReason.EVENT);
				if (bolt == null) return false;
				double a = r.nextDouble() * Math.PI * 2;
				bolt.snapTo(p.getX() + Math.cos(a) * 5, p.getY(), p.getZ() + Math.sin(a) * 5);
				bolt.setVisualOnly(true); // flash and thunder, no fire or damage
				p.level().addFreshEntity(bolt);
			}
			return true;
		});
		add("night", false, (p, r) -> setTime(p, ClockTimeMarkers.NIGHT));
		add("day", false, (p, r) -> setTime(p, ClockTimeMarkers.DAY));
		add("thunderstorm", false, (p, r) -> {
			p.level().getServer().setWeatherParameters(0, 6000, true, true);
			return true;
		});
		add("shuffle_hotbar", false, (p, r) -> {
			List<ItemStack> hotbar = new ArrayList<>();
			for (int i = 0; i < 9; i++) hotbar.add(p.getInventory().getItem(i));
			Collections.shuffle(hotbar, new java.util.Random(r.nextLong()));
			for (int i = 0; i < 9; i++) p.getInventory().setItem(i, hotbar.get(i));
			p.inventoryMenu.broadcastChanges();
			return true;
		});
		add("drop_held", false, (p, r) -> {
			ItemStack held = p.getMainHandItem();
			if (held.isEmpty()) return false;
			p.drop(held.copyAndClear(), false, true);
			return true;
		});
		add("random_teleport", false, ChaosEvents::randomTeleport);
		add("pet_wolf", false, (p, r) -> {
			Wolf w = ChaosEvents.<Wolf>type("wolf").create(p.level(), EntitySpawnReason.EVENT);
			if (w == null) return false;
			w.snapTo(p.getX() + 1, p.getY(), p.getZ() + 1, 0, 0);
			w.tame(p);
			return p.level().addFreshEntity(w);
		});
		add("fireworks", false, (p, r) -> {
			for (int i = 0; i < 6; i++) {
				ItemStack rocket = new ItemStack(Items.FIREWORK_ROCKET);
				int color = 0xFF0000 >> (r.nextInt(3) * 8) | 0x202020;
				rocket.set(DataComponents.FIREWORKS, new Fireworks(1, List.of(
						new FireworkExplosion(FireworkExplosion.Shape.LARGE_BALL, IntList.of(color), IntList.of(), true, true))));
				double a = i * Math.PI / 3;
				p.level().addFreshEntity(new FireworkRocketEntity(p.level(), p.getX() + Math.cos(a) * 4, p.getY(), p.getZ() + Math.sin(a) * 4, rocket));
			}
			return true;
		});
		add("cobweb_trap", false, (p, r) -> {
			BlockPos at = p.blockPosition();
			ServerLevel l = p.level();
			if (!l.getBlockState(at).isAir()) return false;
			return l.setBlockAndUpdate(at, Blocks.COBWEB.defaultBlockState());
		});
		add("tnt", true, (p, r) -> {
			PrimedTnt tnt = new PrimedTnt(p.level(), p.getX(), p.getY(), p.getZ(), null);
			tnt.setFuse(60);
			return p.level().addFreshEntity(tnt);
		});
		setExtra(Map.of());
	}

	private ChaosEvents() {}

	public static Map<String, ChaosEvent> all() {
		return all;
	}

	static void setExtra(Map<String, ChaosEvent> extra) {
		Map<String, ChaosEvent> m = new LinkedHashMap<>(BUILT_IN);
		m.putAll(extra);
		all = Collections.unmodifiableMap(m);
	}

	public static boolean isBuiltIn(String id) {
		return BUILT_IN.containsKey(id);
	}

	public static ChaosEvent get(String id) {
		return all.get(id);
	}

	/** Events that may run with this config (not disabled, lethal ones only when allowed). */
	public static List<String> enabled(List<String> disabled, boolean allowLethal) {
		List<String> out = new ArrayList<>();
		for (ChaosEvent e : all.values()) {
			if (disabled.contains(e.id()) || (e.lethal() && !allowLethal)) continue;
			out.add(e.id());
		}
		return out;
	}

	static boolean effect(ServerPlayer p, net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect> effect, int ticks, int amp) {
		return p.addEffect(new MobEffectInstance(effect, ticks, amp));
	}

	static boolean give(ServerPlayer p, ItemStack stack) {
		if (!p.getInventory().add(stack)) p.drop(stack, false, true);
		return true;
	}

	/** Moves the overworld clock to a time marker, like /time set day|night (works from any dimension). */
	static boolean setTime(ServerPlayer p, ResourceKey<ClockTimeMarker> marker) {
		var server = p.level().getServer();
		var clock = server.overworld().dimensionType().defaultClock();
		if (clock.isEmpty()) return false;
		return server.clockManager().moveToTimeMarker(clock.get(), marker);
	}

	static boolean spawnBehind(ServerPlayer p, EntityType<?> type, double dist) {
		Vec3 look = Vec3.directionFromRotation(0, p.getYRot());
		Vec3 pos = p.position().subtract(look.scale(dist));
		BlockPos at = BlockPos.containing(pos);
		return type.spawn(p.level(), at, EntitySpawnReason.EVENT) != null;
	}

	static boolean ring(ServerPlayer p, EntityType<?> type, int count, double radius, RandomSource r) {
		int ok = 0;
		double start = r.nextDouble() * Math.PI * 2;
		for (int i = 0; i < count; i++) {
			double a = start + i * Math.PI * 2 / count;
			BlockPos at = BlockPos.containing(p.getX() + Math.cos(a) * radius, p.getY(), p.getZ() + Math.sin(a) * radius);
			if (type.spawn(p.level(), at, EntitySpawnReason.EVENT) != null) ok++;
		}
		return ok > 0;
	}

	static boolean randomTeleport(ServerPlayer p, RandomSource r) {
		ServerLevel l = p.level();
		if (l.dimension() != Level.OVERWORLD) return false; // the Nether roof makes surface search unreliable
		for (int tries = 0; tries < 12; tries++) {
			double a = r.nextDouble() * Math.PI * 2, d = 10 + r.nextDouble() * 15;
			int x = (int) Math.floor(p.getX() + Math.cos(a) * d), z = (int) Math.floor(p.getZ() + Math.sin(a) * d);
			int y = l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			BlockPos ground = new BlockPos(x, y - 1, z);
			var below = l.getBlockState(ground);
			if (y <= l.getMinY() || !below.isSolidRender() || !l.getFluidState(ground.above()).isEmpty()) continue;
			p.teleportTo(l, x + 0.5, y, z + 0.5, Set.<Relative>of(), p.getYRot(), p.getXRot(), true);
			return true;
		}
		return false;
	}

	/** Entity types by id: 26.1 keeps them on EntityType, 26.2 moved them to EntityTypes; the registry works on both. */
	@SuppressWarnings("unchecked")
	public static <T extends net.minecraft.world.entity.Entity> EntityType<T> type(String id) {
		return (EntityType<T>) net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getValue(net.minecraft.resources.Identifier.withDefaultNamespace(id));
	}
}
