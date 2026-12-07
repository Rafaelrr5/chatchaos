package io.github.rafaelrr5.chatchaos.twitch;

import java.util.HashMap;
import java.util.Map;

/** Parses Twitch IRC lines (with the tags and commands capabilities) into {@link ChatEvent}s. */
public final class IrcParser {
	private IrcParser() {}

	/** @return the event for this line, or null when the line is not interesting */
	public static ChatEvent parse(String line) {
		if (line == null || line.isEmpty()) return null;
		Map<String, String> tags = Map.of();
		String rest = line;
		if (rest.startsWith("@")) {
			int sp = rest.indexOf(' ');
			if (sp < 0) return null;
			tags = tags(rest.substring(1, sp));
			rest = rest.substring(sp + 1);
		}
		String prefix = null;
		if (rest.startsWith(":")) {
			int sp = rest.indexOf(' ');
			if (sp < 0) return null;
			prefix = rest.substring(1, sp);
			rest = rest.substring(sp + 1);
		}
		String trailing = null;
		int colon = rest.indexOf(" :");
		if (colon >= 0) {
			trailing = rest.substring(colon + 2);
			rest = rest.substring(0, colon);
		} else if (rest.startsWith(":")) {
			trailing = rest.substring(1);
			rest = "";
		}
		String[] parts = rest.trim().split(" ");
		String command = parts.length > 0 ? parts[0] : "";

		switch (command) {
			case "PING":
				return new ChatEvent.Ping(trailing != null ? trailing : (parts.length > 1 ? parts[1] : "tmi.twitch.tv"));
			case "RECONNECT":
				return new ChatEvent.Reconnect();
			case "ROOMSTATE":
				return new ChatEvent.Joined(parts.length > 1 ? strip(parts[1]) : "");
			case "PRIVMSG": {
				String user = name(tags, prefix);
				int bits = intTag(tags, "bits", 0);
				return new ChatEvent.Message(user, trailing == null ? "" : trailing, Math.max(0, bits));
			}
			case "USERNOTICE":
				return userNotice(tags);
			default:
				return null;
		}
	}

	private static ChatEvent userNotice(Map<String, String> tags) {
		String id = tags.getOrDefault("msg-id", "");
		String user = name(tags, null);
		return switch (id) {
			case "sub", "resub" -> new ChatEvent.Sub(user, intTag(tags, "msg-param-cumulative-months", 1), null);
			// A gift that is part of a mystery gift is already counted by the GiftBomb notice.
			case "subgift" -> tags.containsKey("msg-param-community-gift-id") ? null
					: new ChatEvent.Sub(tags.getOrDefault("msg-param-recipient-display-name", "?"), 1, user);
			case "submysterygift" -> new ChatEvent.GiftBomb(user, Math.max(1, intTag(tags, "msg-param-mass-gift-count", 1)));
			case "raid" -> new ChatEvent.Raid(tags.getOrDefault("msg-param-displayName", user), Math.max(0, intTag(tags, "msg-param-viewerCount", 0)));
			default -> null;
		};
	}

	private static String name(Map<String, String> tags, String prefix) {
		String dn = tags.get("display-name");
		if (dn != null && !dn.isEmpty()) return dn;
		String login = tags.get("login");
		if (login != null && !login.isEmpty()) return login;
		if (prefix != null) {
			int bang = prefix.indexOf('!');
			return bang > 0 ? prefix.substring(0, bang) : prefix;
		}
		return "?";
	}

	private static String strip(String channel) {
		return channel.startsWith("#") ? channel.substring(1) : channel;
	}

	private static int intTag(Map<String, String> tags, String key, int fallback) {
		try {
			return Integer.parseInt(tags.getOrDefault(key, ""));
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	static Map<String, String> tags(String raw) {
		Map<String, String> out = new HashMap<>();
		for (String kv : raw.split(";")) {
			int eq = kv.indexOf('=');
			if (eq < 0) out.put(kv, "");
			else out.put(kv.substring(0, eq), unescape(kv.substring(eq + 1)));
		}
		return out;
	}

	/** IRCv3 tag value escaping. */
	static String unescape(String v) {
		StringBuilder sb = new StringBuilder(v.length());
		for (int i = 0; i < v.length(); i++) {
			char c = v.charAt(i);
			if (c == '\\' && i + 1 < v.length()) {
				char n = v.charAt(++i);
				switch (n) {
					case 's' -> sb.append(' ');
					case ':' -> sb.append(';');
					case '\\' -> sb.append('\\');
					case 'r' -> sb.append('\r');
					case 'n' -> sb.append('\n');
					default -> sb.append(n);
				}
			} else if (c != '\\') {
				sb.append(c);
			}
		}
		return sb.toString();
	}
}
