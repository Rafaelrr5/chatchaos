# 0002 Events from other mods

Status: Implemented (1.1.0)

## Why
The 25 events were fixed in code. A streamer with a modpack could not let chat use the content of the other mods.

## Requirements
- **Event files.** WHEN any mod or datapack contains `data/<namespace>/chatchaos/event/<path>.json`, THEN the event
  `<namespace>:<path>` can be voted on, triggered, and used for cheers, subs and raids, with no code dependency.
  It runs its `commands` as the target player.
- **Own events.** WHEN `customEvents` in `config/chatchaos.json` has an entry with an `id`, THEN it works the same way.
- **Optional mods.** WHEN a mod in `requires` is not installed, THEN the event is left out silently.
- **No dead votes.** WHEN an event is malformed or one of its commands does not exist, THEN it is left out, and the
  reason is in the log and in the answer of `/chaos reload`; the other events keep working.
- **Installed content.** WHEN installed mods add monsters or craftable items, THEN `modded_mob` / `modded_item` exist and
  pick from them. Bosses are left out (tag `c:bosses`, more than 40 health, more than 10 attack damage or wider than 2.5
  blocks), and so is anything in `moddedBlocklist` (an id or a whole namespace).
  WHEN there is no such content, THEN those two events do not exist.
- **Reload.** `/chaos reload` reads the config again; `/reload` reads event files again.
- **A typo never costs the config.** WHEN `chatchaos.json` is not valid JSON, THEN the file is not overwritten at launch,
  `/chaos reload` keeps the settings in use and says what is wrong, and a later save first copies it to `chatchaos.json.bak`.

## Decisions
- Commands instead of a Java API: every mod's content is already reachable by command (`summon`, `give`, `function`, the
  mod's own commands), and it keeps the two mods independent. Add an API if a mod author asks for one.
- One format for both sources, read from the server's resources after start and after `/reload`.
- Commands are checked when loaded, with a fake player as the source.

## Security
Commands run at permission level 2, like command blocks and datapack functions: no `/op`, `/stop` or `/ban`. They come only
from the config, mods and datapacks the server owner installed. Viewer names and messages never become part of a command.

## Verification
`gradlew test`, `gradlew runGametest`, and `gradlew runGametestMods`,
which runs the game tests with published mods installed (CI runs all three).
