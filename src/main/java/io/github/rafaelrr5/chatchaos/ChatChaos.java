package io.github.rafaelrr5.chatchaos;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.arguments.BooleanArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import io.github.rafaelrr5.chatchaos.event.ChaosEvents;
import io.github.rafaelrr5.chatchaos.event.EventLoader;
import io.github.rafaelrr5.chatchaos.twitch.ChatEvent;
import io.github.rafaelrr5.chatchaos.twitch.TwitchClient;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Supplier;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

public final class ChatChaos implements ModInitializer {
	public static final String MOD_ID = "chatchaos";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private static ChaosConfig config;
	private static Path configFile;
	private static final ChaosEngine ENGINE = new ChaosEngine();

	@Override
	public void onInitialize() {
		configFile = FabricLoader.getInstance().getConfigDir().resolve("chatchaos.json");
		config = ChaosConfig.load(configFile);
		ServerTickEvents.END_SERVER_TICK.register(ENGINE::tick);
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			EventLoader.load(server, config);
			if (TwitchClient.validChannel(config.twitchChannel)) ENGINE.connect(config.twitchChannel);
		});
		ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> EventLoader.load(server, config));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> ENGINE.disconnect());
		CommandRegistrationCallback.EVENT.register((dispatcher, registry, env) -> register(dispatcher));
	}

	public static ChaosConfig config() {
		return config;
	}

	/** For tests. */
	public static void setConfig(ChaosConfig c) {
		config = c;
	}

	public static ChaosEngine engine() {
		return ENGINE;
	}

	/** The player events happen to: the configured one, else the singleplayer host, else the first player online. */
	public static ServerPlayer target(MinecraftServer server) {
		var players = server.getPlayerList().getPlayers();
		if (players.isEmpty()) return null;
		if (!config.targetPlayer.isEmpty()) {
			ServerPlayer p = server.getPlayerList().getPlayerByName(config.targetPlayer);
			if (p != null) return p;
		}
		for (ServerPlayer p : players) if (server.isSingleplayerOwner(p.nameAndId())) return p;
		return players.get(0);
	}

	private static boolean allowed(CommandSourceStack src) {
		if (src.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER)) return true;
		// The singleplayer host can use it even with cheats off.
		ServerPlayer p = src.getPlayer();
		return p != null && src.getServer().isSingleplayerOwner(p.nameAndId());
	}

	// 26.4 only accepts vanilla-wrapped suggestion providers.
	private static final SuggestionProvider<CommandSourceStack> EVENTS = net.minecraft.commands.suggestions.SuggestionProviders.serverOnly(
			(server, ctx, b) -> SuggestionContext.suggest(ChaosEvents.all().keySet(), b));

	static void register(CommandDispatcher<CommandSourceStack> d) {
		var connect = literal("connect").then(argument("channel", StringArgument.word()).executes(ctx -> {
			String ch = StringArgument.getString(ctx, "channel");
			if (!TwitchClient.validChannel(ch)) return fail(ctx, Lang.text("chatchaos.bad_channel", ch));
			config.twitchChannel = ch;
			config.save(configFile);
			ENGINE.connect(ch);
			return ok(ctx, () -> Lang.text("chatchaos.connecting", ch));
		}));
		var disconnect = literal("disconnect").executes(ctx -> {
			config.twitchChannel = "";
			config.save(configFile);
			ENGINE.disconnect();
			return ok(ctx, () -> Lang.text("chatchaos.disconnected"));
		});
		var status = literal("status").executes(ctx -> {
			TwitchClient t = ENGINE.twitch();
			String state = t == null ? Lang.get("chatchaos.status.off") : t.joined()
					? Lang.get("chatchaos.status.on", t.channel()) : Lang.get("chatchaos.status.connecting", t.channel());
			String line = state + " | " + Lang.get("chatchaos.status.votes", ENGINE.votesOn()) + " | " + Lang.get("chatchaos.status.queue", ENGINE.pendingCount())
					+ " | " + Lang.get("chatchaos.status.events", ChaosEvents.all().size());
			return ok(ctx, () -> Component.literal(line));
		});
		var vote = literal("vote")
				.then(literal("on").executes(ctx -> {
					ENGINE.setVotes(true);
					return ok(ctx, () -> Lang.text("chatchaos.votes_on"));
				}))
				.then(literal("off").executes(ctx -> {
					ENGINE.setVotes(false);
					return ok(ctx, () -> Lang.text("chatchaos.votes_off"));
				}))
				.then(literal("end").executes(ctx -> {
					if (ENGINE.round() == null) return fail(ctx, Lang.text("chatchaos.no_vote"));
					ENGINE.finishRoundNow();
					return 1;
				}));
		var trigger = literal("trigger").then(argument("event", StringArgument.greedyString()).suggests(EVENTS).executes(ctx -> {
			String id = StringArgument.getString(ctx, "event").strip();
			if (!ChaosEvents.all().containsKey(id) && !"random".equals(id)) return fail(ctx, Lang.text("chatchaos.unknown_event", id));
			return ENGINE.enqueue(id, Lang.get("chatchaos.reason.test")) ? 1 : fail(ctx, Lang.text("chatchaos.not_queued", id));
		}));

		var reload = literal("reload").executes(ctx -> {
			ChaosConfig fresh = ChaosConfig.load(configFile);
			if (fresh.error() != null) return fail(ctx, Lang.text("chatchaos.bad_config", fresh.error()));
			boolean sameChannel = fresh.twitchChannel.equalsIgnoreCase(config.twitchChannel);
			config = fresh;
			List<String> problems = EventLoader.load(ctx.getSource().getServer(), config);
			if (!sameChannel) {
				if (TwitchClient.validChannel(config.twitchChannel)) ENGINE.connect(config.twitchChannel);
				else ENGINE.disconnect();
			}
			for (String p : problems) fail(ctx, Lang.text("chatchaos.event_left_out", p));
			return ok(ctx, () -> Lang.text("chatchaos.reloaded", ChaosEvents.all().size()));
		});

		// Rehearse without going live: pretend chat did something.
		var rehearse = literal("rehearse").then(argument("on", BooleanArgument.bool()).executes(ctx -> {
			boolean on = BooleanArgument.getBool(ctx, "on");
			ENGINE.setSimMode(on);
			ENGINE.setVotes(on);
			return ok(ctx, () -> Lang.text(on ? "chatchaos.votes_on" : "chatchaos.votes_off"));
		}));
		var chat = literal("chat").then(argument("user", StringArgument.word())
				.then(argument("message", StringArgument.greedyString()).executes(ctx -> sim(ctx,
						new ChatEvent.Message(StringArgument.getString(ctx, "user"), StringArgument.getString(ctx, "message"), 0)))));
		var bits = literal("bits").then(argument("user", StringArgument.word())
				.then(argument("amount", IntegerArgument.integer(1, 1_000_000)).executes(ctx -> sim(ctx,
						new ChatEvent.Message(StringArgument.getString(ctx, "user"), "Cheer", IntegerArgument.getInteger(ctx, "amount"))))));
		var sub = literal("sub").then(argument("user", StringArgument.word()).executes(ctx -> sim(ctx,
				new ChatEvent.Sub(StringArgument.getString(ctx, "user"), 1, null))));
		var raid = literal("raid").then(argument("user", StringArgument.word())
				.then(argument("viewers", IntegerArgument.integer(0, 1_000_000)).executes(ctx -> sim(ctx,
						new ChatEvent.Raid(StringArgument.getString(ctx, "user"), IntegerArgument.getInteger(ctx, "viewers"))))));
		var simulate = literal("sim").then(rehearse).then(chat).then(bits).then(sub).then(raid);

		// 26.4 only accepts vanilla or Fabric permission predicates; fallback false where no permission context exists.
		d.register(literal("chaos").requires((java.util.function.Predicate<CommandSourceStack>) (java.util.function.Predicate<?>) net.fabricmc.fabric.api.permission.v1.PermissionPredicates.custom(ctx -> {
			CommandSourceStack src = ctx.orElse(net.fabricmc.fabric.api.permission.v1.PermissionContext.COMMAND_SOURCE_STACK, null);
			return src != null && allowed(src);
		}, false))
				.then(connect).then(disconnect).then(status).then(vote).then(trigger).then(reload).then(simulate));
	}

	private static int sim(CommandContext<CommandSourceStack> ctx, ChatEvent e) {
		ENGINE.handle(ctx.getSource().getServer(), e);
		return 1;
	}

	private static int ok(CommandContext<CommandSourceStack> ctx, Supplier<Component> msg) {
		ctx.getSource().sendSuccess(msg, false);
		return 1;
	}

	private static int fail(CommandContext<CommandSourceStack> ctx, Component msg) {
		ctx.getSource().sendFailure(msg.copy().withStyle(ChatFormatting.RED));
		return 0;
	}
}
