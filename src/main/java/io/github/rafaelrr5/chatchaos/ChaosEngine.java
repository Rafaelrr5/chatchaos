package io.github.rafaelrr5.chatchaos;

import io.github.rafaelrr5.chatchaos.event.ChaosEvents;
import io.github.rafaelrr5.chatchaos.twitch.ChatEvent;
import io.github.rafaelrr5.chatchaos.twitch.TwitchClient;
import io.github.rafaelrr5.chatchaos.vote.VoteRound;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Random;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.BossEvent;

/** Turns chat events into game events on the server thread: votes, cheers, subs, raids. */
public final class ChaosEngine {
	static final int MAX_PENDING = 20;
	static final int TICKS_BETWEEN_EVENTS = 20;

	record Pending(String eventId, String reasonText) {}

	private final Deque<Pending> pending = new ArrayDeque<>();
	private final Random random = new Random();
	private final RandomSource worldRandom = RandomSource.create();
	private TwitchClient twitch;
	private VoteRound round;
	/** bars[0] is the timer; bars[1..] are the options, filled by their share of the votes. */
	private final List<ServerBossEvent> bars = new ArrayList<>();
	private boolean votesOn;
	private long tick;
	private long nextRoundTick;
	private long nextEventTick;
	private boolean announcedJoin;

	// ---- connection

	public void connect(String channel) {
		disconnect();
		twitch = new TwitchClient(channel);
		twitch.start();
		announcedJoin = false;
		votesOn = ChatChaos.config().votes;
		nextRoundTick = tick + 100;
	}

	public void disconnect() {
		if (twitch != null) twitch.stop();
		twitch = null;
		endRound();
	}

	public TwitchClient twitch() {
		return twitch;
	}

	public void setVotes(boolean on) {
		votesOn = on;
		if (!on) endRound();
		else nextRoundTick = tick + 20;
	}

	public boolean votesOn() {
		return votesOn;
	}

	public VoteRound round() {
		return round;
	}

	public int pendingCount() {
		return pending.size();
	}

	// ---- per tick

	public void tick(MinecraftServer server) {
		tick++;
		if (twitch != null) {
			if (twitch.joined() && !announcedJoin) {
				announcedJoin = true;
				broadcast(server, Lang.text("chatchaos.connected", twitch.channel()).withStyle(ChatFormatting.GREEN));
			}
			ChatEvent e;
			int budget = 200;
			while (budget-- > 0 && (e = twitch.poll()) != null) handle(server, e);
		}
		tickVote(server);
		if (!pending.isEmpty() && tick >= nextEventTick) {
			Pending p = pending.poll();
			run(server, p.eventId(), p.reasonText());
			nextEventTick = tick + TICKS_BETWEEN_EVENTS;
		}
	}

	/** Feeds one chat event in (from Twitch or from /chaos sim). */
	public void handle(MinecraftServer server, ChatEvent e) {
		ChaosConfig cfg = ChatChaos.config();
		switch (e) {
			case ChatEvent.Message m -> {
				if (round != null) round.vote(m.user(), m.text());
				if (m.bits() > 0) {
					String ev = cfg.eventForBits(m.bits());
					if (ev != null) enqueue(ev, Lang.get("chatchaos.reason.bits", m.user(), m.bits()));
				}
				if (cfg.showChatInGame) broadcast(server, Component.literal("[" + m.user() + "] " + m.text()).withStyle(ChatFormatting.DARK_PURPLE));
			}
			case ChatEvent.Sub s -> enqueue(cfg.subEvent, s.gifter() == null
					? Lang.get("chatchaos.reason.sub", s.user()) : Lang.get("chatchaos.reason.gift", s.gifter(), s.user()));
			case ChatEvent.GiftBomb g -> enqueue(cfg.giftBombEvent, Lang.get("chatchaos.reason.giftbomb", g.user(), g.count()));
			case ChatEvent.Raid r -> enqueue(cfg.raidEvent, Lang.get("chatchaos.reason.raid", r.user(), r.viewers()));
			default -> { }
		}
	}

	/** Queues an event ("random" picks one). Returns false when unknown, disabled or the queue is full. */
	public boolean enqueue(String eventId, String reasonText) {
		String id = resolve(eventId);
		if (id == null) {
			ChatChaos.LOGGER.warn("Chat Chaos: unknown or disabled event '{}'", eventId);
			return false;
		}
		if (pending.size() >= MAX_PENDING) return false;
		pending.add(new Pending(id, reasonText));
		return true;
	}

	String resolve(String eventId) {
		List<String> enabled = enabledEvents(null);
		if (enabled.isEmpty()) return null;
		if ("random".equals(eventId)) return enabled.get(random.nextInt(enabled.size()));
		return enabled.contains(eventId) ? eventId : null;
	}

	/** Enabled events; with a server on Peaceful, hostile mobs are left out (they would vanish at once). */
	List<String> enabledEvents(MinecraftServer server) {
		ChaosConfig cfg = ChatChaos.config();
		List<String> list = ChaosEvents.enabled(cfg.disabledEvents, cfg.allowLethal);
		if (server != null && peaceful(server)) list.removeIf(id -> ChaosEvents.get(id).hostile());
		return list;
	}

	private static boolean peaceful(MinecraftServer server) {
		return server.getWorldData().getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL;
	}

	/** Runs an event right now on the target player. */
	public boolean run(MinecraftServer server, String eventId, String reasonText) {
		ServerPlayer target = ChatChaos.target(server);
		var event = ChaosEvents.get(eventId);
		if (target == null || event == null) return false;
		if (event.hostile() && peaceful(server)) {
			List<String> calm = enabledEvents(server);
			if (calm.isEmpty()) return false;
			eventId = calm.get(random.nextInt(calm.size()));
			event = ChaosEvents.get(eventId);
		}
		boolean ok;
		try {
			ok = event.action().run(target, worldRandom);
		} catch (RuntimeException ex) {
			ChatChaos.LOGGER.error("Chat Chaos: event {} failed", eventId, ex);
			ok = false;
		}
		Component name = Component.literal(event.title()).withStyle(ChatFormatting.GOLD);
		target.connection.send(new ClientboundSetTitlesAnimationPacket(5, 40, 10));
		target.connection.send(new ClientboundSetTitleTextPacket(name));
		target.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(reasonText == null ? "" : reasonText)));
		ChatChaos.LOGGER.info("Chat Chaos: {} -> {} ({})", eventId, ok ? "done" : "could not run", reasonText);
		return ok;
	}

	// ---- votes

	private void tickVote(MinecraftServer server) {
		ChaosConfig cfg = ChatChaos.config();
		boolean active = votesOn && (twitch != null || simMode);
		if (round == null) {
			if (active && tick >= nextRoundTick) startRound(server, cfg);
			return;
		}
		if (tick >= round.endTick()) {
			int w = round.winner(random);
			String id = round.options().get(w);
			int votes = round.counts()[w];
			int total = round.totalVotes();
			endRound();
			enqueue(id, Lang.get("chatchaos.reason.vote", votes, total));
			nextRoundTick = tick + cfg.secondsBetweenVotes * 20L;
			return;
		}
		updateBar(server, cfg);
	}

	private boolean simMode;

	/** Votes also run without Twitch (for rehearsals and tests). */
	public void setSimMode(boolean on) {
		simMode = on;
	}

	private static final BossEvent.BossBarColor[] OPTION_COLORS = {
			BossEvent.BossBarColor.BLUE, BossEvent.BossBarColor.GREEN, BossEvent.BossBarColor.YELLOW,
			BossEvent.BossBarColor.RED, BossEvent.BossBarColor.WHITE};

	void startRound(MinecraftServer server, ChaosConfig cfg) {
		List<String> pool = new ArrayList<>(enabledEvents(server));
		if (pool.size() < 2) return;
		Collections.shuffle(pool, random);
		round = new VoteRound(pool.subList(0, Math.min(cfg.optionsPerVote, pool.size())), tick + cfg.voteSeconds * 20L);
		bars.add(new ServerBossEvent(java.util.UUID.randomUUID(), Component.empty(), BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.NOTCHED_20));
		for (int i = 0; i < round.options().size(); i++) {
			bars.add(new ServerBossEvent(java.util.UUID.randomUUID(), Component.empty(), OPTION_COLORS[i % OPTION_COLORS.length], BossEvent.BossBarOverlay.PROGRESS));
		}
		updateBar(server, cfg);
	}

	private void updateBar(MinecraftServer server, ChaosConfig cfg) {
		if (bars.isEmpty() || round == null) return;
		long left = Math.max(0, round.endTick() - tick);
		bars.get(0).setName(Component.literal(Lang.get("chatchaos.vote.title") + " " + (left + 19) / 20 + "s"));
		bars.get(0).setProgress(Math.max(0f, Math.min(1f, left / (cfg.voteSeconds * 20f))));
		int[] counts = round.counts();
		int total = Math.max(1, round.totalVotes());
		for (int i = 0; i < counts.length; i++) {
			ServerBossEvent bar = bars.get(i + 1);
			bar.setName(Component.literal((i + 1) + ") " + title(round.options().get(i)) + "  [" + counts[i] + "]"));
			bar.setProgress(counts[i] / (float) total);
		}
		for (ServerBossEvent bar : bars) {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) if (!bar.getPlayers().contains(p)) bar.addPlayer(p);
		}
	}

	/** An option can lose its event to a reload in the middle of a vote. */
	private static String title(String eventId) {
		var event = ChaosEvents.get(eventId);
		return event == null ? eventId : event.title();
	}

	void endRound() {
		round = null;
		for (ServerBossEvent bar : bars) bar.removeAllPlayers();
		bars.clear();
	}

	/** Ends the current vote at the next tick (tests and /chaos vote end). */
	public void finishRoundNow() {
		if (round != null) round = round.endingAt(tick);
	}

	private static void broadcast(MinecraftServer server, Component msg) {
		server.getPlayerList().broadcastSystemMessage(msg, false);
	}
}
