package io.github.rafaelrr5.chatchaos.event;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.rafaelrr5.chatchaos.ChaosConfig;
import io.github.rafaelrr5.chatchaos.ChatChaos;
import io.github.rafaelrr5.chatchaos.event.ChaosEvents.ChaosEvent;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.ParseContext;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;

/** Collects the events that are not built in: from mods and datapacks, from the config, and from installed content. */
public final class EventLoader {
	private static final String DIR = "chatchaos/event";
	private static final Pattern ID = Pattern.compile("[a-z0-9_.-]+(:[a-z0-9_./-]+)?");
	private static final Gson GSON = new Gson();

	private EventLoader() {}

	/** Replaces all extra events. Returns one line per event that had to be left out. */
	public static List<String> load(MinecraftServer server, ChaosConfig cfg) {
		Map<String, ChaosEvent> found = new LinkedHashMap<>();
		List<String> problems = new ArrayList<>();
		ModContent.addEvents(server, cfg.moddedBlocklist, found);
		server.getResourceManager().listResources(DIR, id -> id.getPath().endsWith(".json")).forEach((file, resource) -> {
			String path = file.getPath();
			String id = file.getNamespace() + ":" + path.substring(DIR.length() + 1, path.length() - ".json".length());
			try (Reader in = resource.openAsReader()) {
				add(server, id, GSON.fromJson(in, EventSpec.class), found, problems);
			} catch (IOException | JsonParseException e) {
				problems.add(id + ": " + ChaosConfig.reason(e));
			}
		});
		for (EventSpec spec : cfg.customEvents) add(server, spec.id, spec, found, problems);
		ChaosEvents.setExtra(found);
		problems.forEach(p -> ChatChaos.LOGGER.warn("Chat Chaos: event left out: {}", p));
		ChatChaos.LOGGER.info("Chat Chaos: {} events, {} of them from other mods, datapacks or the config",
				ChaosEvents.all().size(), found.size());
		return problems;
	}

	private static void add(MinecraftServer server, String id, EventSpec spec, Map<String, ChaosEvent> found, List<String> problems) {
		if (spec != null && spec.requires != null) {
			for (String mod : spec.requires) if (!FabricLoader.getInstance().isModLoaded(mod)) return;
		}
		String problem = problem(server, id, spec, found);
		if (problem != null) {
			problems.add(id + ": " + problem);
			return;
		}
		List<String> commands = spec.commands.stream().map(EventLoader::withoutSlash).toList();
		found.put(id, new ChaosEvent(id, spec.lethal, spec.hostile, names(spec), (p, r) -> {
			boolean any = false;
			for (String c : commands) any |= run(p, id, c);
			return any;
		}));
	}

	private static String problem(MinecraftServer server, String id, EventSpec spec, Map<String, ChaosEvent> found) {
		if (id == null || !ID.matcher(id).matches()) return "the id must be lowercase letters, numbers and _ . - (with an optional namespace:)";
		if (ChaosEvents.isBuiltIn(id) || found.containsKey(id) || "random".equals(id)) return "this id is already taken";
		if (spec == null || spec.commands == null || spec.commands.isEmpty()) return "it has no commands";
		CommandSourceStack src = gameMaster(FakePlayer.get(server.overworld()));
		for (String c : spec.commands) {
			if (c == null || c.isBlank()) return "it has an empty command";
			try {
				server.getCommands().parseBox().parse(withoutSlash(c), ParseContext.of(src)).unpack();
			} catch (CommandSyntaxException e) {
				return "/" + withoutSlash(c) + " -> " + e.getMessage();
			}
		}
		return null;
	}

	private static String withoutSlash(String command) {
		String c = command.strip();
		return c.startsWith("/") ? c.substring(1) : c;
	}

	private static Map<String, String> names(EventSpec spec) {
		Map<String, String> out = new LinkedHashMap<>();
		if (spec.name != null && spec.name.isJsonPrimitive()) out.put("en_us", spec.name.getAsString());
		if (spec.name != null && spec.name.isJsonObject()) {
			spec.name.getAsJsonObject().entrySet().forEach(e -> {
				if (e.getValue().isJsonPrimitive()) out.put(e.getKey(), e.getValue().getAsString());
			});
		}
		return out;
	}

	private static CommandSourceStack gameMaster(ServerPlayer p) {
		return p.createCommandSourceStack().withPermission(LevelBasedPermissionSet.GAMEMASTER);
	}

	/** Runs one command as the player, without chat output. A failure goes to the log with the command's own message. */
	private static boolean run(ServerPlayer p, String id, String command) {
		String[] error = {null};
		boolean[] failed = {false};
		CommandSource quiet = new CommandSource() {
			@Override
			public void sendSystemMessage(Component msg) {
				error[0] = msg.getString();
			}

			@Override
			public boolean acceptsSuccess() {
				return false;
			}

			@Override
			public boolean acceptsFailure() {
				return true;
			}

			@Override
			public boolean shouldInformAdmins() {
				return false;
			}
		};
		CommandSourceStack src = gameMaster(p).withSource(quiet).withCallback((success, result) -> failed[0] |= !success);
		p.level().getServer().getCommands().performPrefixedCommand(src, command);
		// A function without "return" reports nothing at all, so only a reported failure counts as one.
		boolean ok = !failed[0] && error[0] == null;
		if (!ok) ChatChaos.LOGGER.warn("Chat Chaos: event {}: /{} failed: {}", id, command, error[0]);
		return ok;
	}
}
