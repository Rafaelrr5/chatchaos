package io.github.rafaelrr5.chatchaos.test;

import io.github.rafaelrr5.chatchaos.ChaosConfig;
import io.github.rafaelrr5.chatchaos.ChatChaos;
import io.github.rafaelrr5.chatchaos.Lang;
import io.github.rafaelrr5.chatchaos.event.ChaosEvents;
import io.github.rafaelrr5.chatchaos.event.EventLoader;
import io.github.rafaelrr5.chatchaos.event.ModContent;
import io.github.rafaelrr5.chatchaos.twitch.ChatEvent;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;

public class ChatChaosGameTest implements FabricGameTest {
	private static ServerPlayer player(GameTestHelper h) {
		for (int x = 0; x < 8; x++) for (int z = 0; z < 8; z++) h.setBlock(x, 0, z, Blocks.STONE);
		ServerPlayer p = h.makeMockServerPlayerInLevel();
		BlockPos at = h.absolutePos(new BlockPos(4, 1, 4));
		p.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
		return p;
	}

	private static <T extends net.minecraft.world.entity.Entity> int count(GameTestHelper h, EntityType<T> type, ServerPlayer near, double r) {
		return h.getLevel().getEntities(type, new AABB(near.blockPosition()).inflate(r), e -> true).size();
	}

	private static void check(boolean ok, String what) {
		if (!ok) throw new net.minecraft.gametest.framework.GameTestAssertException(what);
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void everyEventHasNamesInBothLanguages(GameTestHelper h) {
		List<String> missing = new ArrayList<>();
		for (var event : ChaosEvents.all().values()) {
			if (event.names() != null) continue; // brings its own name
			String id = event.id();
			for (String lang : new String[] {"en_us", "pt_br"}) {
				if (!Lang.has(lang, "chatchaos.event." + id)) missing.add(lang + ":" + id);
			}
		}
		check(missing.isEmpty(), "missing names: " + missing);
		h.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void itemAndEffectEventsWork(GameTestHelper h) {
		ServerPlayer p = player(h);
		RandomSource r = RandomSource.create(1);
		check(ChaosEvents.get("diamonds").action().run(p, r), "diamonds ran");
		check(p.getInventory().countItem(Items.DIAMOND) == 3, "3 diamonds given");
		check(ChaosEvents.get("levitate").action().run(p, r), "levitate ran");
		check(p.hasEffect(MobEffects.LEVITATION) && p.hasEffect(MobEffects.SLOW_FALLING), "levitation + slow falling");
		check(ChaosEvents.get("speed_burst").action().run(p, r) && p.hasEffect(MobEffects.MOVEMENT_SPEED), "speed");
		p.getFoodData().setFoodLevel(2);
		check(ChaosEvents.get("feast").action().run(p, r) && p.getFoodData().getFoodLevel() == 20, "feast fills food");
		h.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void spawnEventsWork(GameTestHelper h) {
		ServerPlayer p = player(h);
		RandomSource r = RandomSource.create(2);
		float[] health = {0};
		// The chickens land up to three chunks around: give a slow server time to load them.
		h.runAfterDelay(20, () -> {
			check(ChaosEvents.get("creeper_behind").action().run(p, r), "creeper ran");
			check(count(h, EntityType.CREEPER, p, 6) == 1, "one creeper near the player");
			check(ChaosEvents.get("chicken_rain").action().run(p, r), "chickens ran");
			int chickens = count(h, EntityType.CHICKEN, p, 20);
			check(chickens == 12, "12 chickens, found " + chickens);
			check(ChaosEvents.get("pet_wolf").action().run(p, r), "wolf ran");
			var wolves = h.getLevel().getEntities(EntityType.WOLF, new AABB(p.blockPosition()).inflate(4), w -> true);
			check(wolves.size() == 1 && wolves.get(0).isOwnedBy(p), "tamed wolf owned by the player");
			check(ChaosEvents.get("lightning_show").action().run(p, r), "lightning ran");
			var bolts = h.getLevel().getEntities(EntityType.LIGHTNING_BOLT, new AABB(p.blockPosition()).inflate(8), b -> true);
			check(bolts.size() == 3, "3 bolts");
			// Clean up the mobs so they don't wander into other tests, then check the bolts did no harm.
			h.getLevel().getEntities((net.minecraft.world.entity.Entity) null, new AABB(p.blockPosition()).inflate(24),
					e -> !(e instanceof ServerPlayer) && !(e instanceof net.minecraft.world.entity.LightningBolt)).forEach(e -> e.discard());
			health[0] = p.getHealth();
		});
		h.runAfterDelay(30, () -> {
			check(p.getHealth() == health[0] && !p.isOnFire(), "bolts are visual only: no damage, no fire");
			for (BlockPos b : BlockPos.betweenClosed(p.blockPosition().offset(-8, -2, -8), p.blockPosition().offset(8, 3, 8))) {
				check(!h.getLevel().getBlockState(b).is(Blocks.FIRE), "no fire blocks from the bolts");
			}
			h.succeed();
		});
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void inventoryAndWorldEventsWork(GameTestHelper h) {
		ServerPlayer p = player(h);
		RandomSource r = RandomSource.create(3);
		for (int i = 0; i < 9; i++) p.getInventory().items.set(i, new ItemStack(Items.STONE, i + 1));
		check(ChaosEvents.get("shuffle_hotbar").action().run(p, r), "shuffle ran");
		int total = 0;
		java.util.Set<Integer> sizes = new java.util.HashSet<>();
		for (int i = 0; i < 9; i++) { total += p.getInventory().items.get(i).getCount(); sizes.add(p.getInventory().items.get(i).getCount()); }
		check(total == 45 && sizes.size() == 9, "same items after the shuffle");
		p.getInventory().selected = 0;
		check(ChaosEvents.get("drop_held").action().run(p, r), "drop ran");
		check(p.getMainHandItem().isEmpty(), "hand empty");
		check(!h.getLevel().getEntities(EntityType.ITEM, new AABB(p.blockPosition()).inflate(4), e -> true).isEmpty(), "item on the ground");
		check(ChaosEvents.get("night").action().run(p, r) && h.getLevel().getDayTime() % 24000 == 13000, "night");
		check(ChaosEvents.get("day").action().run(p, r) && h.getLevel().getDayTime() % 24000 == 1000, "day");
		check(ChaosEvents.get("cobweb_trap").action().run(p, r), "cobweb ran");
		check(h.getLevel().getBlockState(p.blockPosition()).is(Blocks.COBWEB), "cobweb at the feet");
		h.getLevel().getEntities(EntityType.ITEM, new AABB(p.blockPosition()).inflate(4), e -> true).forEach(ItemEntity::discard);
		h.succeed();
	}

	@GameTest(template = EMPTY_STRUCTURE)
	public void lethalEventsAreOffByDefault(GameTestHelper h) {
		check(!ChaosEvents.enabled(List.of(), false).contains("tnt"), "tnt off by default");
		check(ChaosEvents.enabled(List.of(), true).contains("tnt"), "tnt on when allowed");
		check(!ChaosEvents.enabled(List.of("diamonds"), false).contains("diamonds"), "disabled list respected");
		h.succeed();
	}

	/** Whole path: chat votes go in like Twitch messages, the winner runs on the player. */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 400, batch = "engine_vote")
	public void chatVoteRunsTheWinner(GameTestHelper h) {
		ServerPlayer p = player(h);
		ChaosConfig cfg = new ChaosConfig();
		cfg.targetPlayer = p.getGameProfile().getName();
		cfg.optionsPerVote = 2;
		cfg.secondsBetweenVotes = 600;
		cfg.disabledEvents = new ArrayList<>(ChaosEvents.all().keySet());
		cfg.disabledEvents.remove("diamonds");
		cfg.disabledEvents.remove("golden_apple");
		ChaosConfig saved = ChatChaos.config();
		ChatChaos.setConfig(cfg);
		var engine = ChatChaos.engine();
		engine.setSimMode(true);
		engine.setVotes(true);
		var server = h.getLevel().getServer();
		// Every mock player has the same name, so check whoever the mod resolves as the target.
		ServerPlayer t = ChatChaos.target(server);
		int diamondsBefore = t.getInventory().countItem(Items.DIAMOND), applesBefore = t.getInventory().countItem(Items.GOLDEN_APPLE);
		h.runAfterDelay(30, () -> {
			var round = engine.round();
			if (round == null) { restore(saved); h.fail("no vote round started"); return; }
			int diamonds = round.options().indexOf("diamonds") + 1;
			int apple = round.options().indexOf("golden_apple") + 1;
			engine.handle(server, new ChatEvent.Message("viewerA", String.valueOf(diamonds), 0));
			engine.handle(server, new ChatEvent.Message("viewerB", String.valueOf(diamonds), 0));
			engine.handle(server, new ChatEvent.Message("viewerC", String.valueOf(apple), 0));
			engine.handle(server, new ChatEvent.Message("viewerD", "lol", 0));
			engine.finishRoundNow();
		});
		h.runAfterDelay(80, () -> {
			restore(saved);
			engine.setVotes(false);
			engine.setSimMode(false);
			check(t.getInventory().countItem(Items.DIAMOND) == diamondsBefore + 3, "diamonds (2 votes) won");
			check(t.getInventory().countItem(Items.GOLDEN_APPLE) == applesBefore, "golden apple (1 vote) did not run");
			h.succeed();
		});
	}

	/** Cheers through the real command, mapped by tier. */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200, batch = "engine_cheer")
	public void cheerCommandTriggersTier(GameTestHelper h) {
		ServerPlayer p = player(h);
		ChaosConfig cfg = new ChaosConfig();
		cfg.targetPlayer = p.getGameProfile().getName();
		cfg.bits = new ArrayList<>(List.of(new ChaosConfig.BitsTier(1, "golden_apple"), new ChaosConfig.BitsTier(100, "diamonds")));
		ChaosConfig saved = ChatChaos.config();
		ChatChaos.setConfig(cfg);
		var server = h.getLevel().getServer();
		ServerPlayer t = ChatChaos.target(server);
		int diamondsBefore = t.getInventory().countItem(Items.DIAMOND), applesBefore = t.getInventory().countItem(Items.GOLDEN_APPLE);
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "chaos sim bits fan 150");
		h.runAfterDelay(40, () -> {
			restore(saved);
			check(t.getInventory().countItem(Items.DIAMOND) == diamondsBefore + 3, "150 bits -> diamonds tier");
			check(t.getInventory().countItem(Items.GOLDEN_APPLE) == applesBefore, "lower tier not used");
			h.succeed();
		});
	}

	/** On Peaceful a hostile event is swapped for a calm one instead of spawning mobs that vanish. */
	@GameTest(template = EMPTY_STRUCTURE, batch = "engine_peaceful")
	public void peacefulSwapsHostileEvents(GameTestHelper h) {
		ServerPlayer p = player(h);
		var server = h.getLevel().getServer();
		var before = server.getWorldData().getDifficulty();
		ChaosConfig cfg = new ChaosConfig();
		cfg.targetPlayer = p.getGameProfile().getName();
		cfg.disabledEvents = new ArrayList<>(ChaosEvents.all().keySet());
		cfg.disabledEvents.remove("zombie_horde");
		cfg.disabledEvents.remove("diamonds");
		ChaosConfig saved = ChatChaos.config();
		ChatChaos.setConfig(cfg);
		ServerPlayer t = ChatChaos.target(server);
		int diamondsBefore = t.getInventory().countItem(Items.DIAMOND);
		server.setDifficulty(net.minecraft.world.Difficulty.PEACEFUL, true);
		try {
			check(ChatChaos.engine().run(server, "zombie_horde", "test"), "something ran");
			check(count(h, EntityType.ZOMBIE, t, 12) == 0, "no zombies on Peaceful");
			check(t.getInventory().countItem(Items.DIAMOND) == diamondsBefore + 3, "the only calm event (diamonds) ran instead");
		} finally {
			server.setDifficulty(before, true);
			restore(saved);
		}
		h.succeed();
	}

	/** Event files of another mod (this test mod): good ones run, broken ones are left out one by one with a reason. */
	@GameTest(template = EMPTY_STRUCTURE, batch = "engine_files")
	public void eventFilesFromOtherModsWork(GameTestHelper h) {
		ServerPlayer p = player(h);
		RandomSource r = RandomSource.create(4);
		List<String> problems = EventLoader.load(h.getLevel().getServer(), ChatChaos.config());
		var sticks = ChaosEvents.get("chatchaos-gametest:sticks");
		check(sticks != null && sticks.title().equals("Sticks"), "event file loaded with its name");
		check(sticks.action().run(p, r) && p.getInventory().countItem(Items.STICK) == 3, "its command ran as the player");
		var feathers = ChaosEvents.get("chatchaos-gametest:from/function");
		check(feathers != null && feathers.action().run(p, r) && p.getInventory().countItem(Items.FEATHER) == 2, "a datapack function ran");
		for (String bad : new String[] {"unknown_command", "operator_only", "not_json"}) {
			check(ChaosEvents.get("chatchaos-gametest:" + bad) == null, bad + " left out");
			check(problems.stream().anyMatch(x -> x.startsWith("chatchaos-gametest:" + bad + ": ")), bad + " has a reason: " + problems);
		}
		check(ChaosEvents.get("chatchaos-gametest:missing_mod") == null, "needs a mod that is not here");
		check(problems.stream().noneMatch(x -> x.contains("missing_mod")), "a missing optional mod is not a problem");
		check(problems.stream().noneMatch(x -> x.startsWith("chatchaos:")), "our own event files are fine: " + problems);
		h.succeed();
	}

	/** An event from the config, by its id, through the real command and the queue. */
	@GameTest(template = EMPTY_STRUCTURE, timeoutTicks = 200, batch = "engine_custom")
	public void ownEventsFromTheConfigWork(GameTestHelper h) {
		ServerPlayer p = player(h);
		var server = h.getLevel().getServer();
		ChaosConfig cfg = ChaosConfig.parse("{\"language\": \"pt_br\", \"customEvents\": ["
				+ "{\"id\": \"my:bread\", \"name\": {\"en_us\": \"Bread\", \"pt_br\": \"P\u00e3o\"}, \"commands\": [\"give @s bread 4\"]},"
				+ "{\"id\": \"diamonds\", \"commands\": [\"give @s bread\"]}, {\"id\": \"Bad Id\", \"commands\": [\"give @s bread\"]}, {\"id\": \"empty\"},"
				+ "{\"id\": \"fails\", \"commands\": [\"kill @e[type=minecraft:wither,distance=..1]\"]}]}");
		cfg.targetPlayer = p.getGameProfile().getName();
		ChaosConfig saved = ChatChaos.config();
		ChatChaos.setConfig(cfg);
		List<String> problems = EventLoader.load(server, cfg);
		check(ChaosEvents.get("my:bread").title().equals("P\u00e3o"), "name in the configured language");
		check(problems.stream().anyMatch(x -> x.startsWith("diamonds: ")), "a built-in event can't be replaced");
		check(problems.stream().anyMatch(x -> x.startsWith("Bad Id: ")) && problems.stream().anyMatch(x -> x.startsWith("empty: ")), "bad entries explained: " + problems);
		check(!ChaosEvents.get("fails").action().run(p, RandomSource.create(5)), "a command that fails is reported as failed");
		ServerPlayer t = ChatChaos.target(server);
		int before = t.getInventory().countItem(Items.BREAD);
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "chaos trigger my:bread");
		h.runAfterDelay(40, () -> {
			restore(saved);
			EventLoader.load(server, saved);
			check(ChaosEvents.get("my:bread") == null, "gone once the config no longer has it");
			check(t.getInventory().countItem(Items.BREAD) == before + 4, "/chaos trigger with a namespaced id ran it");
			h.succeed();
		});
	}

	/** With real mods installed (-PrealMods) their monsters and items show up; without any, the two events don't exist. */
	@GameTest(template = EMPTY_STRUCTURE, batch = "engine_modded")
	public void contentOfInstalledModsIsUsed(GameTestHelper h) {
		ServerPlayer p = player(h);
		var server = h.getLevel().getServer();
		RandomSource r = RandomSource.create(6);
		EventLoader.load(server, ChatChaos.config());
		var mobs = ModContent.mobs(List.of());
		var items = ModContent.items(server, List.of());
		boolean real = Boolean.getBoolean("chatchaos.realMods");
		check(real == !mobs.isEmpty() && real == !items.isEmpty(), "real mods: " + real + ", found " + mobs.size() + " monsters, " + items.size() + " items");
		check(real == (ChaosEvents.get("modded_mob") != null) && real == (ChaosEvents.get("modded_item") != null), "events exist only with content");
		if (real) {
			ChatChaos.LOGGER.info("REAL MODS monsters: {}", mobs.stream().map(m -> EntityType.getKey(m).toString()).toList());
			var modded = (java.util.function.Predicate<net.minecraft.world.entity.Entity>) e -> !EntityType.getKey(e.getType()).getNamespace().equals("minecraft");
			for (EntityType<?> m : mobs) check(!EntityType.getKey(m).getNamespace().equals("minecraft"), "only other mods' monsters");
			check(mobs.stream().noneMatch(m -> EntityType.getKey(m).getPath().equals("mutant_zombie")), "a 150-health mutant is left out like a boss");
			for (int i = 0; i < 10; i++) check(ChaosEvents.get("modded_mob").action().run(p, r), "monster " + i + " spawned");
			var spawned = h.getLevel().getEntities((net.minecraft.world.entity.Entity) null, new AABB(p.blockPosition()).inflate(8), modded);
			check(spawned.size() >= 10, "10 modded monsters near the player: " + spawned.size());
			spawned.forEach(net.minecraft.world.entity.Entity::discard);
			check(ChaosEvents.get("modded_item").action().run(p, r), "item given");
			boolean has = false;
			for (int i = 0; i < 36; i++) {
				ItemStack st = p.getInventory().getItem(i);
				has |= !st.isEmpty() && !net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(st.getItem()).getNamespace().equals("minecraft");
			}
			check(has, "a modded item in the inventory");
			String mod = EntityType.getKey(mobs.get(0)).getNamespace();
			check(ModContent.mobs(List.of(mod)).stream().noneMatch(m -> EntityType.getKey(m).getNamespace().equals(mod)), "a blocked mod is left out");
			if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("enhancedcelestials")) {
				var moon = ChaosEvents.get("chatchaos:blood_moon");
				check(moon != null && moon.action().run(p, r), "Enhanced Celestials' blood moon started");
			}
		}
		h.succeed();
	}

	/** Our event files for When Prophecy Comes True, when it is installed (gradlew runGametest -PextraMod=<its jar>). */
	@GameTest(template = EMPTY_STRUCTURE, batch = "engine_wpct")
	public void prophecyEventsMatchTheInstalledMod(GameTestHelper h) {
		boolean here = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("ruido");
		EventLoader.load(h.getLevel().getServer(), ChatChaos.config());
		for (String id : new String[] {"wpct_ufo", "wpct_squad", "wpct_helicopter"}) check(here == (ChaosEvents.get("chatchaos:" + id) != null), id + " exists only with the mod: " + here);
		h.succeed();
	}

	private static void restore(ChaosConfig saved) {
		ChatChaos.setConfig(saved);
	}
}
