# Adding events: other mods, datapacks and your own

Everything here works in votes, cheers, subs, raids and `/chaos trigger`, like the built-in events.
After a change, run `/chaos reload` (settings) or `/reload` (datapacks). `/chaos reload` lists any event it had to leave out, and why.

## Without any setup

If you have mods that add monsters or craftable items, chat can already get them:

- `modded_mob`: a random monster from your mods appears near you. Bosses and very strong monsters are left out.
- `modded_item`: you get a random craftable item from your mods.

To keep something out, put its id or its whole mod in `moddedBlocklist` in `config/chatchaos.json`:
`"moddedBlocklist": ["somemod", "othermod:nasty_monster"]`

These events also appear on their own when the mod is installed:

| Mod | Events |
|---|---|
| Enhanced Celestials | `chatchaos:blood_moon`, `chatchaos:harvest_moon` |
| When Prophecy Comes True | `chatchaos:wpct_ufo`, `chatchaos:wpct_squad`, `chatchaos:wpct_helicopter` |

## Your own events

Add them to `customEvents` in `config/chatchaos.json`. Anything a command can do can be an event:

```json
"customEvents": [
  {
    "id": "mutant",
    "name": "A mutant is here",
    "commands": ["summon mutantmonsters:mutant_zombie ~5 ~ ~"],
    "hostile": true
  },
  {
    "id": "lunch",
    "name": {"en_us": "Lunch time", "pt_br": "Hora do almoço"},
    "commands": ["give @s farmersdelight:hamburger 2", "effect give @s minecraft:regeneration 5"]
  }
],
"raidEvent": "mutant"
```

| Field | Meaning |
|---|---|
| `id` | Lowercase letters, numbers and `_ . -`. Used in `/chaos trigger`, `disabledEvents`, `bits`, `subEvent` and `raidEvent` |
| `name` | What chat and the streamer see: one text, or one per language |
| `commands` | Run in order as the target player (`@s`), where they stand, with command block permissions |
| `lethal` | `true` if it can kill a healthy player: it then needs `allowLethal` |
| `hostile` | `true` if it spawns monsters: on Peaceful a calm event runs instead |
| `requires` | Mod ids it needs. Without them the event is left out |

## For mod and datapack authors

Put the same thing, without `id`, in `data/<your namespace>/chatchaos/event/<name>.json`. The event is then called
`<your namespace>:<name>`. Your mod does not need Chat Chaos to build or run; without it the file does nothing.

```json
{
  "name": {"en_us": "Meteor shower"},
  "commands": ["function mymod:meteor_shower"],
  "lethal": true
}
```

The other way round, your mod, datapack or command block can start any event with `/chaos trigger <event>`.
