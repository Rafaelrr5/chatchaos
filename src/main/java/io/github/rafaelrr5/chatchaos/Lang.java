package io.github.rafaelrr5.chatchaos;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * Server-side text. The mod only runs on the server, so players without it would see raw translation keys;
 * instead the server picks the language from the config and sends plain text.
 */
public final class Lang {
	private static final Map<String, Map<String, String>> CACHE = new HashMap<>();

	private Lang() {}

	static Map<String, String> table(String lang) {
		return CACHE.computeIfAbsent(lang, l -> {
			Map<String, String> m = new HashMap<>();
			try (InputStream in = Lang.class.getResourceAsStream("/chatchaos/lang/" + l + ".json")) {
				if (in != null) {
					JsonObject o = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
					o.entrySet().forEach(e -> m.put(e.getKey(), e.getValue().getAsString()));
				}
			} catch (Exception e) {
				ChatChaos.LOGGER.warn("Chat Chaos: language file {} unreadable: {}", l, e.toString());
			}
			return m;
		});
	}

	/** True when the language file has this key (used by the game tests). */
	public static boolean has(String lang, String key) {
		return table(lang).containsKey(key);
	}

	public static String get(String key, Object... args) {
		String lang = ChatChaos.config() == null ? "en_us" : ChatChaos.config().language;
		String fmt = table(lang).getOrDefault(key, table("en_us").getOrDefault(key, key));
		try {
			return args.length == 0 ? fmt : String.format(fmt, args);
		} catch (java.util.IllegalFormatException e) {
			return fmt;
		}
	}

	public static MutableComponent text(String key, Object... args) {
		return Component.literal(get(key, args));
	}
}
