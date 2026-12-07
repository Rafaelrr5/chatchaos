# 0001 Chat Chaos: Twitch chat drives game events

Server-side Fabric mod (Minecraft 1.21.1 first). Vanilla clients can join.

- WHEN `/chaos connect <channel>` is run with a valid name, THEN the server reads that channel's chat anonymously,
  saves the channel, announces when joined, and reconnects with backoff (1 s doubling to 60 s) if the connection drops
  or Twitch asks to reconnect.
- WHILE connected (or rehearsing) with votes on, THEN every `secondsBetweenVotes` a vote with `optionsPerVote` random
  enabled events runs for `voteSeconds`, shown in a boss bar to all players; viewers vote by typing 1..N, one vote per
  viewer (case-insensitive name), last vote counts; the winner runs; ties and empty votes are decided at random.
- WHEN a cheer arrives, THEN the tier with the highest `minBits` not above the amount runs.
  WHEN a sub/resub or single gifted sub arrives, THEN `subEvent` runs; a mystery gift runs `giftBombEvent` once
  (its individual gift notices are ignored); a raid runs `raidEvent`.
- Events run on the target player (configured name, else singleplayer host, else first player) at most one per second;
  at most 20 wait; extra ones are dropped. Lethal events run only with `allowLethal`.
- Text sent to players is plain text in the configured language, so players without the mod see it correctly.

Evidence: `gradlew test` (7 + optional live), `gradlew runGametest` (7).
