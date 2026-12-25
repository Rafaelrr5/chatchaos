package io.github.rafaelrr5.chatchaos.event;

import com.google.gson.JsonElement;
import java.util.List;

/** An event written as JSON: a data/&lt;namespace&gt;/chatchaos/event file, or an entry of customEvents in the config. */
public final class EventSpec {
	/** Config entries only; event files are named after their path. */
	public String id;
	/** A text, or an object with one text per language ({"en_us": "...", "pt_br": "..."}). */
	public JsonElement name;
	/** Run as the target player, at their position, with permission level 2. */
	public List<String> commands;
	public boolean lethal;
	public boolean hostile;
	/** Mod ids that must be installed; otherwise the event is left out. */
	public List<String> requires;
}
