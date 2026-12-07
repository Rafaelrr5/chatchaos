package io.github.rafaelrr5.chatchaos;

import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.rafaelrr5.chatchaos.twitch.ChatEvent;
import io.github.rafaelrr5.chatchaos.twitch.TwitchClient;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

/**
 * Reads real Twitch chat anonymously. Skipped unless run with
 * {@code gradlew test --tests '*LiveTwitchTest' -PliveChannels=chan1,chan2} (first live channel wins).
 */
class LiveTwitchTest {
	@Test
	void readsRealChat() throws Exception {
		String channels = System.getProperty("live.channels", "");
		Assumptions.assumeFalse(channels.isBlank(), "no live channels given");
		for (String ch : channels.split(",")) {
			TwitchClient c = new TwitchClient(ch.trim());
			c.start();
			int messages = 0;
			boolean joined = false;
			long end = System.currentTimeMillis() + 40_000;
			while (System.currentTimeMillis() < end && messages < 5) {
				ChatEvent e = c.poll();
				if (e == null) { Thread.sleep(50); continue; }
				if (e instanceof ChatEvent.Joined) joined = true;
				if (e instanceof ChatEvent.Message) messages++;
			}
			c.stop();
			System.out.println("LIVE #" + ch + ": joined=" + joined + " messages=" + messages);
			if (joined && messages >= 5) return;
		}
		assertTrue(false, "no channel produced 5 chat messages in 40 s");
	}
}
