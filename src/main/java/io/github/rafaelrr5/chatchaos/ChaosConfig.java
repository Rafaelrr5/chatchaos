package io.github.rafaelrr5.chatchaos;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import io.github.rafaelrr5.chatchaos.event.EventSpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/** config/chatchaos.json. Missing or broken files fall back to defaults; numbers are clamped. */
public final class ChaosConfig {
	/** Twitch channel to read (empty: not connected). */
	public String twitchChannel = "";
	/** Player that events happen to; empty = the singleplayer host, or the first player online. */
	public String targetPlayer = "";
	/** "en_us" or "pt_br" for the messages players see. */
	public String language = "en_us";
	/** Run chat votes automatically while connected. */
	public boolean votes = true;
	public int voteSeconds = 30;
	public int optionsPerVote = 3;
	public int secondsBetweenVotes = 15;
	/** Events that can kill a full-health player (primed TNT). Off by default. */
	public boolean allowLethal = false;
	public List<String> disabledEvents = new ArrayList<>();
	/** Your own events, made of commands (any mod's commands too). See docs/EVENTS.md. */
	public List<EventSpec> customEvents = new ArrayList<>();
	/** Never used by modded_mob and modded_item: ids ("somemod:big_boss") or whole mods ("somemod"). */
	public List<String> moddedBlocklist = new ArrayList<>();
	/** Cheers: the tier with the highest {@code minBits} not above the cheer wins. */
	public List<BitsTier> bits = new ArrayList<>(List.of(new BitsTier(1, "random"), new BitsTier(100, "creeper_behind"), new BitsTier(500, "zombie_horde")));
	public String subEvent = "random";
	public String giftBombEvent = "chicken_rain";
	public String raidEvent = "zombie_horde";
	/** Show Twitch chat lines in the game chat. */
	public boolean showChatInGame = false;

	public static final class BitsTier {
		public int minBits;
		public String event;

		public BitsTier(int minBits, String event) {
			this.minBits = minBits;
			this.event = event;
		}
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** Why the file could not be read, or null. The settings are then the defaults and the file is still the user's. */
	private transient String error;

	public String error() {
		return error;
	}

	public static ChaosConfig parse(String json) {
		try {
			ChaosConfig c = GSON.fromJson(json, ChaosConfig.class);
			return c == null ? new ChaosConfig() : c.clamped();
		} catch (JsonParseException | IllegalStateException e) {
			ChaosConfig c = new ChaosConfig();
			c.error = reason(e);
			return c;
		}
	}

	ChaosConfig clamped() {
		if (twitchChannel == null) twitchChannel = "";
		if (targetPlayer == null) targetPlayer = "";
		if (!"pt_br".equals(language)) language = "en_us";
		voteSeconds = Math.max(10, Math.min(120, voteSeconds));
		optionsPerVote = Math.max(2, Math.min(5, optionsPerVote));
		secondsBetweenVotes = Math.max(0, Math.min(600, secondsBetweenVotes));
		if (disabledEvents == null) disabledEvents = new ArrayList<>();
		if (customEvents == null) customEvents = new ArrayList<>();
		customEvents.removeIf(e -> e == null);
		if (moddedBlocklist == null) moddedBlocklist = new ArrayList<>();
		if (bits == null) bits = new ArrayList<>();
		bits.removeIf(t -> t == null || t.event == null || t.minBits < 1);
		if (subEvent == null) subEvent = "random";
		if (giftBombEvent == null) giftBombEvent = "random";
		if (raidEvent == null) raidEvent = "random";
		return this;
	}

	/** Event for a cheer of {@code amount} bits, or null when no tier applies. */
	public String eventForBits(int amount) {
		BitsTier best = null;
		for (BitsTier t : bits) if (t.minBits <= amount && (best == null || t.minBits > best.minBits)) best = t;
		return best == null ? null : best.event;
	}

	/** Where the mistake is, without the names of Java classes. */
	public static String reason(Exception e) {
		Throwable t = e.getCause() != null ? e.getCause() : e;
		return String.valueOf(t.getMessage()).lines().findFirst().orElse("");
	}

	public String toJson() {
		return GSON.toJson(this);
	}

	public static ChaosConfig load(Path file) {
		ChaosConfig c = new ChaosConfig();
		try {
			if (Files.exists(file)) c = parse(Files.readString(file, StandardCharsets.UTF_8));
			if (c.error == null) c.save(file);
			else ChatChaos.LOGGER.warn("Chat Chaos: {} has a mistake and was not used: {}", file, c.error);
		} catch (IOException e) {
			c.error = e.toString();
			ChatChaos.LOGGER.warn("Chat Chaos: could not read {}: {}. Using defaults.", file, e.toString());
		}
		return c;
	}

	public void save(Path file) {
		try {
			Files.createDirectories(file.getParent());
			if (error != null && Files.exists(file)) {
				Files.copy(file, file.resolveSibling(file.getFileName() + ".bak"), StandardCopyOption.REPLACE_EXISTING);
			}
			error = null;
			Files.writeString(file, toJson(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			ChatChaos.LOGGER.warn("Chat Chaos: could not write {}: {}", file, e.toString());
		}
	}
}
