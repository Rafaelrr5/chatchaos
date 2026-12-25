package io.github.rafaelrr5.chatchaos;

import static org.junit.jupiter.api.Assertions.*;

import io.github.rafaelrr5.chatchaos.twitch.ChatEvent;
import io.github.rafaelrr5.chatchaos.twitch.IrcParser;
import io.github.rafaelrr5.chatchaos.twitch.TwitchClient;
import io.github.rafaelrr5.chatchaos.vote.VoteRound;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class ChatChaosTest {
	// Lines in the shape Twitch documents for its IRC interface.
	static final String CHEER = "@badge-info=;badges=bits/100;bits=100;color=#1E90FF;display-name=Ronni;emotes=;id=b34ccfc7;mod=0;room-id=1337;"
			+ "subscriber=0;tmi-sent-ts=1507246572675;turbo=1;user-id=1337;user-type=staff :ronni!ronni@ronni.tmi.twitch.tv PRIVMSG #ronni :cheer100 nice: one";
	static final String RESUB = "@badge-info=;badges=staff/1,broadcaster/1;color=#008000;display-name=ronni;emotes=;id=db25007f;login=ronni;mod=0;"
			+ "msg-id=resub;msg-param-cumulative-months=6;msg-param-streak-months=2;msg-param-should-share-streak=1;msg-param-sub-plan=Prime;"
			+ "msg-param-sub-plan-name=Prime;room-id=12345678;subscriber=1;system-msg=ronni\\shas\\ssubscribed\\sfor\\s6\\smonths!;"
			+ "tmi-sent-ts=1507246572675;turbo=1;user-id=87654321;user-type=staff :tmi.twitch.tv USERNOTICE #dallas :Great stream -- keep it up!";
	static final String RAID = "@badge-info=;badges=turbo/1;color=#9ACD32;display-name=TestChannel;emotes=;id=3d830f12;login=testchannel;mod=0;"
			+ "msg-id=raid;msg-param-displayName=TestChannel;msg-param-login=testchannel;msg-param-viewerCount=15;room-id=33332222;"
			+ "subscriber=0;system-msg=15\\sraiders\\sfrom\\sTestChannel\\shave\\sjoined\\n!;tmi-sent-ts=1507246572675;turbo=1;user-id=123456;user-type= :tmi.twitch.tv USERNOTICE #othertestchannel";
	static final String GIFT = "@display-name=Gifter;login=gifter;msg-id=subgift;msg-param-recipient-display-name=Lucky;msg-param-months=1 :tmi.twitch.tv USERNOTICE #chan";
	static final String GIFT_IN_BOMB = "@display-name=Gifter;msg-id=subgift;msg-param-community-gift-id=123;msg-param-recipient-display-name=Lucky :tmi.twitch.tv USERNOTICE #chan";
	static final String BOMB = "@display-name=Gifter;msg-id=submysterygift;msg-param-mass-gift-count=5 :tmi.twitch.tv USERNOTICE #chan";

	@Test
	void parsesCheersSubsRaidsAndGifts() {
		assertEquals(new ChatEvent.Message("Ronni", "cheer100 nice: one", 100), IrcParser.parse(CHEER));
		assertEquals(new ChatEvent.Sub("ronni", 6, null), IrcParser.parse(RESUB));
		assertEquals(new ChatEvent.Raid("TestChannel", 15), IrcParser.parse(RAID));
		assertEquals(new ChatEvent.Sub("Lucky", 1, "Gifter"), IrcParser.parse(GIFT));
		assertNull(IrcParser.parse(GIFT_IN_BOMB), "gifts inside a mystery gift are counted once, by the bomb");
		assertEquals(new ChatEvent.GiftBomb("Gifter", 5), IrcParser.parse(BOMB));
	}

	@Test
	void parsesProtocolLines() {
		assertEquals(new ChatEvent.Ping("tmi.twitch.tv"), IrcParser.parse("PING :tmi.twitch.tv"));
		assertEquals(new ChatEvent.Reconnect(), IrcParser.parse(":tmi.twitch.tv RECONNECT"));
		assertEquals(new ChatEvent.Joined("dallas"), IrcParser.parse("@emote-only=0;room-id=1 :tmi.twitch.tv ROOMSTATE #dallas"));
		assertEquals(new ChatEvent.Message("bob", "1", 0), IrcParser.parse(":bob!bob@bob.tmi.twitch.tv PRIVMSG #chan :1"));
		assertNull(IrcParser.parse(":tmi.twitch.tv 001 justinfan123 :Welcome, GLHF!"));
		assertNull(IrcParser.parse(""));
		assertNull(IrcParser.parse("@broken-without-space"));
	}

	@Test
	void votesCountOncePerViewerAndCanChange() {
		VoteRound r = new VoteRound(List.of("a", "b", "c"), 100);
		assertTrue(r.vote("Ann", "1"));
		assertTrue(r.vote("ann", " 2 ")); // same viewer, changed mind
		assertTrue(r.vote("Bob", "#2"));
		assertFalse(r.vote("Cid", "4")); // no option 4
		assertFalse(r.vote("Dee", "1 please"));
		assertArrayEquals(new int[] {0, 2, 0}, r.counts());
		assertEquals(2, r.totalVotes());
		assertEquals(1, r.winner(new Random(1)));
		VoteRound later = r.endingAt(5);
		assertEquals(5, later.endTick());
		assertArrayEquals(r.counts(), later.counts());
	}

	@Test
	void tiesAndEmptyRoundsPickRandomlyAmongTheTop() {
		VoteRound r = new VoteRound(List.of("a", "b", "c"), 100);
		r.vote("x", "1");
		r.vote("y", "3");
		var seen = new java.util.HashSet<Integer>();
		Random rnd = new Random(42);
		for (int i = 0; i < 200; i++) seen.add(r.winner(rnd));
		assertEquals(java.util.Set.of(0, 2), seen);
		VoteRound empty = new VoteRound(List.of("a", "b"), 1);
		seen.clear();
		for (int i = 0; i < 200; i++) seen.add(empty.winner(rnd));
		assertEquals(java.util.Set.of(0, 1), seen);
	}

	@Test
	void configTiersAndClamping() {
		ChaosConfig c = ChaosConfig.parse("{\"voteSeconds\": 2, \"optionsPerVote\": 9, \"language\": \"xx\","
				+ "\"bits\": [{\"minBits\": 1, \"event\": \"diamonds\"}, {\"minBits\": 1000, \"event\": \"tnt\"}, {\"minBits\": 0, \"event\": \"bad\"}]}");
		assertEquals(10, c.voteSeconds);
		assertEquals(5, c.optionsPerVote);
		assertEquals("en_us", c.language);
		assertEquals("diamonds", c.eventForBits(999));
		assertEquals("tnt", c.eventForBits(1000));
		assertEquals(2, c.bits.size(), "a tier with minBits 0 is dropped");
		assertEquals(30, ChaosConfig.parse("{not json").voteSeconds);
		assertNull(ChaosConfig.parse("{\"bits\": []}").eventForBits(50));
	}

	@Test
	void channelNames() {
		assertTrue(TwitchClient.validChannel("lofigirl"));
		assertTrue(TwitchClient.validChannel("#Some_Name1"));
		assertFalse(TwitchClient.validChannel("a"));
		assertFalse(TwitchClient.validChannel("bad name"));
		assertFalse(TwitchClient.validChannel(null));
	}

	/** The client against a fake Twitch server on localhost: login lines, PONG, events, reconnect. */
	@Test
	@Timeout(20)
	void clientTalksToAFakeTwitchServer() throws Exception {
		List<String> received = new CopyOnWriteArrayList<>();
		try (ServerSocket server = new ServerSocket(0)) {
			Thread fake = new Thread(() -> {
				try {
					for (int session = 0; session < 2; session++) {
						try (Socket s = server.accept()) {
							BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
							OutputStream out = s.getOutputStream();
							for (int i = 0; i < 4; i++) received.add(in.readLine());
							String body = session == 0
									? ":tmi.twitch.tv ROOMSTATE #mychan\r\nPING :tmi.twitch.tv\r\n" + CHEER + "\r\n:tmi.twitch.tv RECONNECT\r\n"
									: ":tmi.twitch.tv ROOMSTATE #mychan\r\n" + RAID + "\r\n";
							out.write(body.getBytes(StandardCharsets.UTF_8));
							out.flush();
							if (session == 0) received.add(in.readLine()); // the PONG
							else Thread.sleep(3000);
						}
					}
				} catch (Exception ignored) {
					// test ends by closing the socket
				}
			});
			fake.start();
			TwitchClient c = new TwitchClient("MyChan", "127.0.0.1", server.getLocalPort(), false);
			c.start();
			List<ChatEvent> got = new ArrayList<>();
			long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
			while (System.nanoTime() < deadline && got.stream().noneMatch(e -> e instanceof ChatEvent.Raid)) {
				ChatEvent e = c.poll();
				if (e != null) got.add(e);
				else Thread.sleep(20);
			}
			c.stop();
			assertEquals("CAP REQ :twitch.tv/tags twitch.tv/commands", received.get(0));
			assertEquals("PASS SCHMOOPIIE", received.get(1));
			assertTrue(received.get(2).startsWith("NICK justinfan"));
			assertEquals("JOIN #mychan", received.get(3));
			assertEquals("PONG :tmi.twitch.tv", received.get(4));
			assertTrue(got.contains(new ChatEvent.Message("Ronni", "cheer100 nice: one", 100)), got.toString());
			assertTrue(got.contains(new ChatEvent.Raid("TestChannel", 15)), "reconnected after RECONNECT: " + got);
			assertEquals("JOIN #mychan", received.get(8), "second session joined again");
		}
	}

	/** A typo in the file must not cost the user their settings and events. */
	@Test
	void brokenConfigFileIsKept(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
		var file = dir.resolve("chatchaos.json");
		String typo = "{\"customEvents\": [{\"id\": \"a\" \"commands\": [\"say hi\"]}]}";
		java.nio.file.Files.writeString(file, typo);
		ChaosConfig c = ChaosConfig.load(file);
		assertTrue(c.error().contains("line 1") && !c.error().contains("Exception"), c.error());
		assertEquals(typo, java.nio.file.Files.readString(file), "left as the user wrote it");
		c.twitchChannel = "somebody";
		c.save(file);
		assertEquals(typo, java.nio.file.Files.readString(dir.resolve("chatchaos.json.bak")), "copied before a command overwrites it");
		assertNull(ChaosConfig.load(file).error());
	}

	@Test
	void ownEventsSurviveSavingTheConfig(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) {
		var file = dir.resolve("chatchaos.json");
		ChaosConfig c = ChaosConfig.parse("{\"customEvents\": [{\"id\": \"a\", \"name\": {\"pt_br\": \"Oi\"}, \"commands\": [\"say hi\"], \"requires\": [\"x\"]}, null], \"moddedBlocklist\": null}");
		c.save(file);
		ChaosConfig back = ChaosConfig.load(file);
		assertEquals(1, back.customEvents.size());
		assertEquals("Oi", back.customEvents.get(0).name.getAsJsonObject().get("pt_br").getAsString());
		assertEquals(List.of("say hi"), back.customEvents.get(0).commands);
		assertTrue(back.moddedBlocklist.isEmpty());
	}
}
