# Chat Chaos

Your Twitch chat runs your Minecraft world. Every half minute chat votes between a few events,
and cheers, subs, gifted subs and raids trigger events of their own.

- Server-side: works in singleplayer and on your own server. Players do not need the mod.
- No Twitch login or token: the mod only reads your channel's public chat.
- 25 built-in events, from free diamonds and chicken rain to a creeper behind you. Events that can kill a player at full
  health (TNT) are off unless you turn them on.
- Works with your other mods: chat can send their monsters and items, and you can turn any command, from any mod,
  into an event. See [docs/EVENTS.md](docs/EVENTS.md).
- The vote shows in a boss bar for everyone; the winning event appears as a title on the streamer's screen
  with the reason ("Chat voted (12 of 20 votes)", "Ana cheered 500 bits").
- English and Brazilian Portuguese messages.

## Commands

The singleplayer host can use them even with cheats off; on a server you need operator level 2.

| Command | What it does |
|---|---|
| `/chaos connect <channel>` | Start reading a Twitch channel's chat (saved for next time) |
| `/chaos disconnect` | Stop |
| `/chaos status` | Connection, votes and queued events |
| `/chaos vote on` / `off` | Turn chat votes on or off |
| `/chaos vote end` | End the current vote now |
| `/chaos trigger <event>` | Run an event now (`random` for a random one) |
| `/chaos reload` | Read the settings again after editing them |
| `/chaos sim rehearse true` | Run votes without Twitch, to rehearse |
| `/chaos sim chat <user> <message>` | Pretend a viewer typed something (e.g. `1` to vote) |
| `/chaos sim bits <user> <amount>` / `sub <user>` / `raid <user> <viewers>` | Pretend a cheer, sub or raid |

Viewers vote by typing the option number (`1`, `2`, `3`) in chat. Each viewer counts once and can change their vote.

## Settings

`config/chatchaos.json` (created on first launch): channel, target player, language (`en_us` / `pt_br`),
vote length and options, time between votes, `allowLethal`, `disabledEvents`, your own `customEvents`, `moddedBlocklist`, cheer tiers (`bits`),
and the events for subs, gift bombs and raids.

## Events

creeper_behind, zombie_horde, diamonds, golden_apple, levitate, launch, speed_burst, blindness, nausea, jump_boost,
glowing, hunger, feast, chicken_rain, lightning_show (harmless), night, day, thunderstorm, shuffle_hotbar,
drop_held, random_teleport, pet_wolf, fireworks, cobweb_trap, tnt (off by default).

With other mods installed: modded_mob, modded_item, and events from the mods themselves ([docs/EVENTS.md](docs/EVENTS.md)).

## Limits

- Twitch only for now. YouTube and TikTok have no open chat access without keys or unofficial tools.
- At most one event per second; at most 20 waiting (a huge raid can't freeze the server).

## How it was made

The code was written with heavy AI assistance (Claude), directed, tested and reviewed by Rafael.
Tests: `gradlew test` (chat parsing, votes, settings, a fake Twitch server), `gradlew runGametest`
(every event inside a real server, and a full vote and cheer run), and an optional live read of real Twitch chat
(`gradlew test --tests '*LiveTwitchTest' -PliveChannels=<channel>`).

## License

MIT
