package io.github.rafaelrr5.chatchaos.vote;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** One chat vote: viewers type 1..N; each viewer counts once and can change their vote. */
public final class VoteRound {
	private static final Pattern VOTE = Pattern.compile("^\\s*#?([1-9])\\s*$");

	private final List<String> options;
	private final long endTick;
	private final Map<String, Integer> votes = new HashMap<>();

	public VoteRound(List<String> options, long endTick) {
		if (options.isEmpty()) throw new IllegalArgumentException("no options");
		this.options = List.copyOf(options);
		this.endTick = endTick;
	}

	/** Same round, same votes, different end. */
	public VoteRound endingAt(long tick) {
		VoteRound r = new VoteRound(options, tick);
		r.votes.putAll(votes);
		return r;
	}

	public List<String> options() {
		return options;
	}

	public long endTick() {
		return endTick;
	}

	/** @return true when the message was a valid vote */
	public boolean vote(String user, String message) {
		Matcher m = VOTE.matcher(message);
		if (!m.matches()) return false;
		int idx = Integer.parseInt(m.group(1)) - 1;
		if (idx >= options.size()) return false;
		votes.put(user.toLowerCase(Locale.ROOT), idx);
		return true;
	}

	public int[] counts() {
		int[] c = new int[options.size()];
		for (int v : votes.values()) c[v]++;
		return c;
	}

	public int totalVotes() {
		return votes.size();
	}

	/** Most votes wins; ties (and a round with no votes) are decided at random. */
	public int winner(Random random) {
		int[] c = counts();
		int best = -1;
		List<Integer> top = new ArrayList<>();
		for (int i = 0; i < c.length; i++) {
			if (c[i] > best) {
				best = c[i];
				top.clear();
				top.add(i);
			} else if (c[i] == best) {
				top.add(i);
			}
		}
		return top.get(random.nextInt(top.size()));
	}
}
