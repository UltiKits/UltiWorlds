# UltiWorlds — Feature Inventory

This document catalogues every operator- or player-visible function, command, content item and
configuration key in this repository, as read directly from source. It is an internal reference
for UAT execution and issue reconciliation — the public description of these features lives on
<https://doc.ultikits.com/>. Update this file in the same pull request as any feature change.

## Conventions

- **ID grammar:** `<repo-slug>.<area>.<action>`, dot-separated, every segment lowercase ASCII
  drawn from `[a-z0-9-]`. `<repo-slug>` is the repository name lowercased with no separators —
  `ultiworlds` here, `ultitools`, `ultichat`, `ultilogin`, and `ultitools-example` for
  `UltiTools-External-Example`. `<area>` is the feature section's slug. `<action>` is the verb.
  A `config` row is the one shape that exceeds three segments and is exempt from the
  lowercase-ASCII rule for its key-path suffix:
  `<repo-slug>.config.<file-stem>.<yml key path>`, the key path keeping its own dots and its own
  casing verbatim from the yml file — a config ID is a citation of the key, not a re-derived slug,
  so lowercasing it would make it un-greppable against its own source line. An ID changes only
  when the feature's identity changes, never on rewording. IDs are unique within a repository.
- **Kind**, exactly these eight values: `command`, `config`, `event`, `gui`, `scheduled`,
  `placeholder`, `persistence`, `gate`. Each maps one-to-one onto a reconciliation-table line.
  This module has no `placeholder` rows (registers no PlaceholderAPI expansion, consumes none) —
  the Kind stays in the vocabulary for cross-repository consistency even though it does not
  appear below. This is the fan-out's clearest case of the executor-versus-mapping distinction:
  `@CmdExecutor` = 1 (one class, `WorldCommand`) and `@CmdMapping` = 21.
  The 22 command rows cover those 21 mappings and the framework's help command.
  The two rows under `## Lifecycle Hooks` are `event` rows with no `@EventHandler` site behind them:
  `/ul reload` and module enable are framework-invoked lifecycle steps, not commands this repository
  maps or config reads, so `event` is the closest-fitting Kind.
- **Tier**, exactly three: `player`, `admin`, `internal`. Judged from what the feature is for, not
  from whether it carries a permission string. Most, but not all, of this module's 21
  `@CmdMapping` methods check a method-specific `player.hasPermission(...)` node by hand inside
  the method body (not via the framework's own `@CmdMapping(permission=...)` attribute, which
  none of them use) — a hand-written guard, not a framework-enforced one, so a malformed guard
  would be silently absent, not merely misclassified. Five mappings (`openWorldList`,
  `listWorlds`, `teleportToWorld` and the two `worldInfo` overloads) have NO such hand-written check at all and rely
  solely on the class-level `@CmdExecutor(permission = "ultiworlds.use")`, enforced by the
  framework's own `PermissionValidator` before the method body ever runs — a genuinely different
  enforcement path, not an oversight in this reading. Each such row's own Permission cell still
  names `ultiworlds.use`, since that IS the node actually required, just enforced one layer up.
- **Manual**, exactly three: `detailed`, `brief`, `none`.
- **Target**, exactly four: `player`, `console`, `both`, or `n/a` — the first three read straight
  off `@CmdTarget` for a `command` row; it is a property, not a tier. `n/a` is for every other
  Kind. `WorldCommand` carries class-level `@CmdTarget(BOTH)` and a method-level
  `@CmdTarget(PLAYER)` on 20 of its 21 mappings. The `delete <name>` mapping and the
  framework's `help` command use the class-level `BOTH` target, so their rows record `both`.
- **Permission:** the literal node string, `none`, or `n/a`, each optionally suffixed with the
  literal text `(requireOp=true)` (preceded by one space) when the row's class-level
  `@CmdExecutor` carries that flag — `WorldCommand`'s class-level `@CmdExecutor` does not set
  `requireOp = true`, so no row below carries the suffix. Every admin-only row's Permission cell
  names the specific `ultiworlds.admin.*` (or `ultiworlds.use`) node the method checks by hand —
  see the Tier note above for why this is a hand-written check, not a framework attribute.
- **Source:** cite `ClassName#member` for the code that reads or applies the feature.
  Use the class name for a class-level annotation or a feature that concerns the whole class.
  For a configuration key read through a generated getter, cite the member that calls it.
- **Row order:** by section, then by ID ascending within the section.
- **No manual prose:** no troubleshooting column, no explanatory paragraphs, no draft page text.
  A hazard noticed while reading becomes a negative checklist row, not a note here. Where a
  feature's actual runtime behaviour genuinely diverges from what its config comment or lang key
  describes (a declared-but-dead key, a class never wired into any command), that fact is itself
  part of "what the feature does" and is stated here as a plain, sourced observation, with the
  filed issue number, never as advice on how to fix it.

### Reconciliation command family

The canonical form for counting an annotation site across this repository's real sources:

```bash
find <repo-root> -path '*/src/main/java/*' -name '*.java' -not -path '*/target/*' \
  -not -path '*/.worktrees/*' -print0 | xargs -0 grep -nE '^[[:space:]]*@AnnotationName\b' | wc -l
```

This form defeats three measured traps, each of which produces a wrong-but-plausible number
rather than an error:

1. **Multi-root repositories** — UltiBot's sources live under `ultibot-api/`, `ultibot-core/`
   and `ultibot-v1_21_R1/`, so a naive `<repo>/src/main/java` glob returns 0 for it, silently.
   This module is a single-root Maven project, so this trap does not apply to it, but the robust
   `find` form is used regardless — the same command must work unmodified across all 18
   repositories.
2. **Git worktrees and build output** — UltiEconomy carries
   `.worktrees/economy-v2/src/main/java`, so a `find` without the `-not -path` exclusions above
   reports 48 `@CmdMapping` sites where the real number is 24. This module carries no worktree
   directory.
3. **Javadoc and string literals** — requiring the annotation to start its own line (the
   `^[[:space:]]*@` anchor) is what defeats a javadoc mention or a warning-message string literal
   that merely contains the annotation's name as text. A plain search also counts mentions in
   comments. For example, it finds three matches for `@Scheduled` and two for
   `@ConditionalOnConfig`, while the anchored search finds one of each.

**Positive control:** the line-start form returns `@CmdExecutor` = 1, `@CmdMapping` = 21,
`@EventListener` = 1 (class), `@EventHandler` = 10 (handler methods; 9 before `WorldListener#onThunderChange`, `UltiKits/UltiWorlds#24`; the attack-attempt handler of `UltiKits/UltiWorlds#23` is registered by `WorldListener#registerAttackAttemptHandler` under `@PostConstruct` and carries no `@EventHandler`), `@Scheduled` = 1,
`@ConditionalOnConfig` = 1, `@ConfigEntity` = 1 (class), `@ConfigEntry` = 19, `@Table` = 2
(`WorldSettings`, `WorldInventory`). The count covers all 18 Java files under `src/main/java`.
Each of `WorldCommand`'s 21 mappings has its own row below.

## World

`WorldCommand` — the sole `@CmdExecutor(alias = {"world", "worlds"}, permission =
"ultiworlds.use")` (`w` was removed because it is a vanilla command label, `UltiKits/UltiWorlds#45`) (its `description` attribute is the language-catalogue key `worlds.command.description`, whose
English text in `src/main/resources/messages/en.yml` is "World management", `UltiKits/UltiWorlds#44`), class-level `@CmdTarget(BOTH)` with a method-level `@CmdTarget(PLAYER)` on
every mapping except `delete <name>` (`UltiKits/UltiWorlds#19`). The framework registers
`/world help` separately and routes it to `#handleHelp`. Help has its own row below and
uses no `@CmdMapping`.

| ID | Feature | Kind | How to reach | Permission | Target | Tier | Manual | Source |
|---|---|---|---|---|---|---|---|---|
| ultiworlds.world.block | Set `blocked: true` on a world and immediately teleport every currently-present player out to the default world (or, if unavailable, `Bukkit.getWorlds().get(0)`) | command | `/world block <world>` | ultiworlds.admin.block | player | admin | brief | WorldCommand#blockWorld |
| ultiworlds.world.create | Create and load a NORMAL-environment, NORMAL-type world. A verifiably missing recorded directory permits same-name creation and replacement of its location record. If the command opens a verified existing save, it reports that seed/type options were not applied. A loaded name, unverified save or conflicting old layout is refused. | command | `/world create <name>` | ultiworlds.admin.create | player | admin | brief | WorldCommand#createWorld |
| ultiworlds.world.create-with-type | Same storage checks and replies as `/world create <name>`, with an explicit environment (`NORMAL`/`NETHER`/`THE_END`) and NORMAL terrain type for new worlds. | command | `/world create <name> <type>` | ultiworlds.admin.create | player | admin | brief | WorldCommand#createWorldWithType |
| ultiworlds.world.delete | After confirmation, ask Paper to save and unload the world, then remove its `load_worlds_on_start` entry (all case variants) and settings under the server's canonical name. Retain the location record and save files. The success reply and server log name Paper's actual save path and the `/world load <name>` command; permanent deletion is manual with the server stopped. Unloaded worlds require a verified location record and are reopened before removal; this never imports a legacy save. Paper's built-in worlds, the configured default and `protected_worlds` are refused. Players confirm through the GUI; only the local console identity can confirm by repeating the same command, with the same typed world spelling, within 30 seconds. RCON and command blocks are refused. Earlier confirmations are invalidated when the module attempts another removal under the same name. | command | `/world delete <name>` | ultiworlds.admin.delete | both | admin | detailed | WorldCommand#deleteWorld, WorldDeleteConfirmPage#confirm, ConsoleDeleteConfirmations#confirm, WorldService#deleteWorld |
| ultiworlds.world.difficulty | Set a world's difficulty (`PEACEFUL`/`EASY`/`NORMAL`/`HARD`), persisted to `WorldSettings` and applied to the live `World` immediately | command | `/world difficulty <world> <level>` | ultiworlds.admin.settings | player | admin | brief | WorldCommand#setDifficulty |
| ultiworlds.world.help | Show players the basic usage, plus admin commands if they hold `ultiworlds.admin`. The admin entries for `unprotect`, `unblock`, `difficulty` and `postcmd` use `worlds.command.help.*` keys. The player entry for `delete` says it asks for confirmation. The server console sees the help header and the delete command with its 30-second confirmation window. Other senders receive the unsupported-sender message. | command | `/world help` | ultiworlds.use | both | player | none | WorldCommand#handleHelp |
| ultiworlds.world.info | Show a world's name, display name, environment, seed, online-player count and difficulty, then all twelve `WorldSettings` flags by name: PVP, monsters, animals, weather, the four protections (block breaking, block placing, interaction, explosions), hidden, locked, blocked and auto-unload. `/world info` shows the current world; `/world info <world>` is its own row below. Before `UltiKits/UltiWorlds#17` it showed four flags, one of them an aggregate of the four protections | command | `/world info` | ultiworlds.use | player | player | brief | WorldCommand#worldInfo, WorldCommand#showInfo |
| ultiworlds.world.info.named | The same lines as `ultiworlds.world.info` for a named loaded world; a name that is not a loaded world gets `worlds.world.not_found` (`UltiKits/UltiWorlds#17`) | command | `/world info <world>` | ultiworlds.use | player | player | brief | WorldCommand#worldInfo, WorldCommand#showInfo |
| ultiworlds.world.list | List every currently loaded world that is not marked `hidden` as text, with display name and online-player count per line, under a header giving the number listed; a hidden world is left out of both, exactly as `ultiworlds.gui.world-list-page` leaves it out, and there is no operator bypass (`UltiKits/UltiWorlds#48`) | command | `/world list` | ultiworlds.use | player | player | brief | WorldCommand#listWorlds |
| ultiworlds.world.load | Load a recorded world only if the saved dimension matches its recorded key and UUID, restoring the recorded environment. When the recorded directory is verifiably absent, suggest `/world create <name>` instead. An unrecorded 6.x sibling save may be imported only if it passes the legacy checks in the migration guide. Other unverified saves and conflicting layouts are refused. An already-loaded world succeeds without reloading it. Unlike `/world list`, the world-list GUI only shows loaded worlds. | command | `/world load <name>` | ultiworlds.admin.load | player | admin | brief | WorldCommand#loadWorld, WorldService#loadWorld |
| ultiworlds.world.open-list | Open the paginated world-list GUI (`WorldListPage`) | command | bare `/world` | ultiworlds.use | player | player | brief | WorldCommand#openWorldList |
| ultiworlds.world.postcmd-add | Append one console command (with `{player}`/`{world}` placeholders, resolved at teleport time by `WorldService#executePostTeleportCommands`) to a world's post-teleport command list, newline-joined onto any existing ones | command | `/world postcmd <world> add <command...>` | ultiworlds.admin.settings | player | admin | brief | WorldCommand#addPostCmd |
| ultiworlds.world.postcmd-clear | Remove every post-teleport command configured for a world | command | `/world postcmd <world> clear` | ultiworlds.admin.settings | player | admin | brief | WorldCommand#clearPostCmd |
| ultiworlds.world.postcmd-list | List every post-teleport command currently configured for a world, one per line | command | `/world postcmd <world> list` | ultiworlds.admin.settings | player | admin | brief | WorldCommand#listPostCmd |
| ultiworlds.world.protect | Enable all four protection flags (`protectBreak`/`protectPlace`/`protectInteract`/`protectExplosion`) on a world in one call | command | `/world protect <world>` | ultiworlds.admin.protect | player | admin | brief | WorldCommand#protectWorld |
| ultiworlds.world.set-option | Set one named world option (a boolean flag — `pvp`, `monsters`, `animals`, `weather`, `hidden`, `locked`, `blocked`, `autoUnload`, `protectBreak`, `protectPlace`, `protectInteract`, `protectExplosion`, any case; the last five since `UltiKits/UltiWorlds#17` — or `displayname`, `description`, `icon`, or `difficulty`) by value, persisted to `WorldSettings`. The `pvp` option additionally applies to the live `World#setPVP` after the settings change returns: a thrown storage failure leaves the live flag unchanged and sends no success reply, while a returned memory-only change still applies the flag (`UltiKits/UltiWorlds#58`); `icon` must name an item (any case; a name that is none is refused with `worlds.world.set.invalid_icon` and nothing is stored); `difficulty` additionally applies immediately to the live `World#setDifficulty` — every other option is settings-only until something else reads it. The world is found ignoring letter case, as the server finds it, and its settings are read and written under the server's own spelling of its name (`World#getName()`), never under the text as typed, so `/world set MYWORLD pvp false` changes the row the listeners read (`UltiKits/UltiWorlds#46`); the same holds for every other `/world` command that takes a world name and touches settings (`protect`, `unprotect`, `block`, `unblock`, `difficulty`, `postcmd`, `tp`, `delete`) | command | `/world set <world> <option> <value>` | ultiworlds.admin.settings | player | admin | detailed | WorldCommand#setWorldOption |
| ultiworlds.world.setspawn | Set the CALLING player's current location as their current world's spawn point, applied both to `WorldSettings` (exact coordinates, yaw and pitch) and the live `World#setSpawnLocation` (which the server stores at block precision, so `World#getSpawnLocation()` returns the floored block coordinates) | command | `/world setspawn` | ultiworlds.admin.setspawn | player | admin | brief | WorldCommand#setWorldSpawn |
| ultiworlds.world.teleport | Teleport the caller to a named world's spawn (or configured custom spawn) location, subject to `tp_to_world.enabled`, a 5-second command cooldown (`@CmdCD(5)`, independent of `tp_to_world.cooldown`'s own separate cooldown enforced inside `WorldService#teleportToWorld`), and access checks, evaluated against the settings of the world's own name even when it is typed in another letter case (`UltiKits/UltiWorlds#46`) | command | `/world tp <world>` | ultiworlds.use | player | player | brief | WorldCommand#teleportToWorld |
| ultiworlds.world.unblock | Clear `blocked` on a world, allowing teleportation again | command | `/world unblock <world>` | ultiworlds.admin.block | player | admin | brief | WorldCommand#unblockWorld |
| ultiworlds.world.unload | Unload a loaded world, teleporting any present players to the default world first. Refuses the configured default world | command | `/world unload <name>` | ultiworlds.admin.unload | player | admin | brief | WorldCommand#unloadWorld |
| ultiworlds.world.unprotect | Disable all four protection flags on a world in one call | command | `/world unprotect <world>` | ultiworlds.admin.protect | player | admin | brief | WorldCommand#unprotectWorld |
| ultiworlds.world.wizard | Multi-step, 60-second-timeout conversation wizard: name → environment → terrain type → generate-structures (y/n) → optional seed → confirm, then creates a world or opens a verified existing save and teleports the player into it. If it opens a save, it reports that seed, world type and structure generation options were not applied. | command | `/world wizard` | ultiworlds.admin.create | player | admin | detailed | WorldCreateConversation#beginConversation |

## Protection and World Rules

`WorldListener` — one `@EventListener`-annotated class (confirmed: exactly 1), registering 9
`@EventHandler` methods, each guarding one distinct mechanic — no bundling needed, unlike the
per-action guard clusters in other modules' listeners.

For `ultiworlds.world.change-effects`, a failed destination settings read leaves PvP unchanged.
The listener still calls the registered inventory service with both worlds so it can track
which group owns the player's items (#98).

| ID | Feature | Kind | How to reach | Permission | Target | Tier | Manual | Source |
|---|---|---|---|---|---|---|---|---|
| ultiworlds.protection.block-break | Cancel block-breaking in a world with `protect_break` enabled, unless the breaker holds `ultiworlds.bypass.protection` | event | break a block in a protected world | n/a | n/a | player | brief | WorldListener#onBlockBreak |
| ultiworlds.protection.block-place | Cancel block-placing in a world with `protect_place` enabled, unless the placer holds `ultiworlds.bypass.protection` | event | place a block in a protected world | n/a | n/a | player | brief | WorldListener#onBlockPlace |
| ultiworlds.protection.explosion | Clear the destroyed-block list of any explosion in a world with `protect_explosion` enabled (the explosion itself still occurs — only block damage is suppressed) | event | trigger an explosion in a protected world | n/a | n/a | player | brief | WorldListener#onEntityExplode |
| ultiworlds.protection.interact | Cancel block interaction in a world with `protect_interact` enabled, unless the actor holds `ultiworlds.bypass.protection` | event | right-click a block in a protected world | n/a | n/a | player | brief | WorldListener#onPlayerInteract |
| ultiworlds.protection.pvp | Cancel player-vs-player damage in a world with PVP disabled, and tell the attacker `worlds.protection.pvp_disabled` once per swing, on the attack attempt: the server itself may stop the hit before the damage event is handled, so a line sent from the damage handler never arrived (`UltiKits/UltiWorlds#23`). The attempt handler is registered at start by the event's name, only on a Paper build that has the event (1.19.3 and later); on an older one the line is not sent and nothing else changes | event | attack another player in a PVP-disabled world | n/a | n/a | player | brief | WorldListener#onPlayerDamage, WorldListener#onPlayerAttackAttempt, WorldListener#registerAttackAttemptHandler |
| ultiworlds.rules.mob-spawn | Disable monster and animal spawns independently per world. Since #95 the flags cover Bukkit interfaces, including previously omitted species. `monsters` covers `Enemy` (including husks and cave spiders) and takes precedence for hoglins. `animals` covers `Animals`, `WaterMob` and `Ambient` (including donkeys, mooshrooms, fish and bats). Neutral mobs follow their interfaces. Commands, custom plugin spawns, bucket releases and spawn eggs (including dispensers) bypass both flags. Default Ender Dragon spawns in worlds with a dragon battle remain enabled so players can complete the fight and open the exit portal. Mob spawners, breeding and ordinary egg hatches still obey them. | event | a mob attempts to spawn in a world with the matching flag disabled | n/a | n/a | internal | brief | WorldListener#onCreatureSpawn |
| ultiworlds.rules.weather | Cancel a transition INTO rain, and a transition INTO thunder (a separate state), in a world with `weatherEnabled: false`; does not affect an already-active weather state or a transition back to clear (`UltiKits/UltiWorlds#24`: thunder was not blocked) | event | weather attempts to change in a world with weather disabled | n/a | n/a | internal | brief | WorldListener#onWeatherChange, WorldListener#onThunderChange |
| ultiworlds.world.access-guard | Cancel a cross-world teleport into a blocked or locked world (respecting `ultiworlds.bypass.blocked`/`ultiworlds.bypass.locked`), or into a permission-gated world without the matching `ultiworlds.world.<name>`/`ultiworlds.world.*` node when `tp_to_world.permission_per_world` is enabled; sends the specific reason (blocked/locked/no-permission) | event | attempt any cross-world teleport (not only `/world tp`) into a restricted world | n/a | n/a | player | detailed | WorldListener#onPlayerTeleport |
| ultiworlds.world.change-effects | On crossing into a different world, apply that world's `pvpEnabled` flag to the live `World#setPVP`, and (if `InventoryIsolationService` is registered) trigger an inventory save/load swap when the two worlds are in different inventory-isolation groups. The service snapshots the live state and validates every enabled destination field before committing exactly one source row (including the JSON journal) and applying the destination. A missing off-hand field preserves the slot in the full inventory. A missing group starts empty without a placeholder write. An ungrouped world named `group_0` has its own inventory even when that group exists. On first access a legacy `group_N` record moves in place to the matching configured group, or to the standalone world if no such group exists. If a player logged out in the namesake world before upgrading, the live inventory stays with the configured group until the first swap. Loading the standalone inventory marks it as separate across restarts. Malformed data blocks the swap before either row changes. An unknown potion effect in an otherwise valid record is skipped with a warning naming the player and effect. If the prepared destination disappears during the source write, the transaction rolls back. If both applying and undoing the swap fail, the committed source stays protected through quit and is restored on return to its group. On other failures the player keeps the live items, receives one warning and the log identifies the player, groups and reason. Bukkit saves the live inventory’s group in player data. On join, an unmarked inventory adopts the current group under the same legacy ownership rule. If the group changed while offline, the same swap runs from the saved group to the current one. A pending failed crossing keeps its existing recovery rules. Until a successful crossing, saves cannot overwrite the visited group. Returning to the original group keeps the live items without a reload. | event | change world (teleport, portal, etc.) | n/a | n/a | internal | brief | WorldListener#onPlayerChangeWorld, WorldListener#onPlayerJoin, InventoryIsolationService#transition, InventoryIsolationService#onJoin |

## GUI

This module's GUI classes are excluded from its JaCoCo `check` gate.
Two remain below, and both are reachable: `WorldListPage` from bare `/world`, and
`WorldDeleteConfirmPage` from `/world delete` since `UltiKits/UltiWorlds#19`. A third,
`WorldListGUI` — the predecessor of `WorldListPage`, never constructed by any class — was deleted
(`UltiKits/UltiWorlds#18`).

| ID | Feature | Kind | How to reach | Permission | Target | Tier | Manual | Source |
|---|---|---|---|---|---|---|---|---|
| ultiworlds.gui.world-delete-confirm | `/world delete <name>` opens a three-row Grid titled with the world name. Its bottom row has red Cancel and green OK. OK re-checks the delete permission, configured default and case-insensitive protected list, then calls the same save-and-unload service used by the console. A success reports the save path and preserves the directory. The window expires after 30 seconds and is invalidated by a later removal attempt by this module; it does not recognise an externally replaced world under the same name. OK acts at most once and only in this open window, not on the matching slot in the player inventory below it. Cancel sends `worlds.command.delete.cancelled`; closing the window does nothing. | gui | `ultiworlds.world.delete` | ultiworlds.admin.delete | n/a | admin | detailed | WorldDeleteConfirmPage#confirm |
| ultiworlds.gui.world-list-page | Paginated (45 items/page) world list: one icon per VISIBLE (non-hidden) world, lore showing description (one lore line per line of a multi-line description, `UltiKits/UltiWorlds#26`)/environment/player-count/time/weather/PVP/monster state, plus protected/locked/blocked indicators; clicking closes the GUI and, one tick later, outside the click event (so a post-teleport command that opens another module's window can open it, and a player who left in that tick is not teleported; `UltiKits/UltiWorlds#50`), teleports the viewer to that world via the same path as `/world tp` | gui | `ultiworlds.world.open-list` | n/a | n/a | player | detailed | WorldListPage#worldIcon |

## Scheduled Tasks

The first check that finds an eligible world empty starts its timer. With checks every
60 seconds and a 120-second limit, the check exactly 120 seconds later unloads it (#100).

| ID | Feature | Kind | How to reach | Permission | Target | Tier | Manual | Source |
|---|---|---|---|---|---|---|---|---|
| ultiworlds.task.auto-unload-empty-worlds | Every `auto_unload.check_interval` seconds (default 60), when `auto_unload.enabled`, unload worlds with `WorldSettings#autoUnload` enabled after at least `auto_unload.unload_after` seconds empty. Always skip `default_world` and entries in `protected_worlds`, ignoring case | scheduled | the framework's config-bound `@Scheduled` on the check itself, bound to `auto_unload.check_interval` for both its period and its first delay, so the first check comes one interval after load; `/ul reload` applies a changed value keeping the task's place in its cycle, and refuses an out-of-range value, keeping the running interval and reporting the reload as partial (`UltiKits/UltiWorlds#38`: the check ran every 60 seconds whatever the key said; a one-second counting tick applied the key until this module declared `api-version: 630`) | n/a | n/a | internal | brief | WorldService#checkAutoUnloadEmptyWorlds |

## Lifecycle Hooks

This module declares no unload hook of its own, and one reload hook, `onReload()`, whose only work is
the removed-key check of `ultiworlds.lifecycle.removed-key-warning`. Before `UltiKits/UltiWorlds#27` it overrode
`unregisterSelf()` and `reloadSelf()` with log-only bodies (its reload override did call the
framework's reload first); both overrides were deleted, and as of UltiTools 6.3.0 both methods are
`final` on the framework's `UltiToolsPlugin`, so `/ul reload UltiWorlds` runs only the framework's
own reload: `config/worlds.yml` is re-read into `WorldConfig`, only the language catalogue in use
is rebuilt and checked (not every shipped language), and a changed framework `language` setting
is reported as pending rather than applied — a full `/ul reload` applies that change.
`@ConditionalOnConfig` drift is reported for this module's one gated class
(`InventoryIsolationService`, `## Configuration Gate` below), and the framework logs its own
per-module line `Module 'UltiWorlds' reloaded.` (when a language change is pending, that line instead says
`reloaded partially; not reloaded: ...`). The module prints no reload line of its own. The
reload row's Source cell names that inherited framework member.

| ID | Feature | Kind | How to reach | Permission | Target | Tier | Manual | Source |
|---|---|---|---|---|---|---|---|---|
| ultiworlds.lifecycle.reload | `/ul reload UltiWorlds` re-reads `config/worlds.yml` and, when `world_isolation.enabled` now evaluates differently from its value at startup, logs a warning-level `@ConditionalOnConfig` drift line naming `InventoryIsolationService`, `config/worlds.yml` and `world_isolation.enabled` — it never registers or unregisters the service, which still needs a restart; then logs the framework's `Module 'UltiWorlds' reloaded.` line. No drift line when the value is unchanged | event | `/ul reload UltiWorlds` (framework calls the module's inherited final `reloadSelf()`) | n/a | n/a | admin | brief | UltiToolsPlugin#reloadSelf |
| ultiworlds.lifecycle.removed-key-warning | When the module is enabled and again on every reload of it (`/ul reload` or `/ul reload UltiWorlds`), read the operator's own `config/worlds.yml` and, for each of the eight keys this version no longer reads that is still in it (`gui_title`, `messages.world_teleport`, `messages.world_not_found`, `messages.no_permission`, `messages.world_created`, `messages.world_deleted` — nothing ever read them; their text comes from the language file — and the deprecated aliases `unload_empty_worlds` and `unload_delay`, which nothing read either: `auto_unload.enabled` and `auto_unload.unload_after` decide), log one console WARNING naming the file, the key, where the text comes from and that the key can be deleted (`worlds.removed_key_warning`). Silent for a file without those keys | event | module enable; `/ul reload UltiWorlds` | n/a | n/a | admin | brief | UltiWorlds#registerSelf, UltiWorlds#onReload, RemovedConfigKeys#warnAboutLeftovers |

## Configuration Gate

| ID | Feature | Kind | How to reach | Permission | Target | Tier | Manual | Source |
|---|---|---|---|---|---|---|---|---|
| ultiworlds.gate.inventory-isolation | Register the `InventoryIsolationService` bean (and therefore every inventory/ender-chest/XP/health/hunger/effects save-swap behaviour in `## Protection and World Rules`'s `ultiworlds.world.change-effects` row) only if `world_isolation.enabled` is `true` at component-scan time; `/ul reload UltiWorlds` checks the condition again and logs a warning if the result differs from startup. A full server restart is required to change registration | gate | `world_isolation.enabled` in `plugins/UltiTools/pluginConfig/UltiWorlds/config/worlds.yml`, applied only on a full server restart | n/a | n/a | admin | brief | InventoryIsolationService (`@ConditionalOnConfig`), ConditionalRegistrationEvaluator#reportDrift |

## Data persistence

| ID | Feature | Kind | How to reach | Permission | Target | Tier | Manual | Source |
|---|---|---|---|---|---|---|---|---|
| ultiworlds.settings.restart-survival | Per-world settings (`world_settings` table: rules, protection, spawn, post-teleport commands) and, when `world_isolation.enabled`, per-player-per-group inventory snapshots (`ulti_world_inventory` table) both survive a full server restart. Existing settings row IDs are retained. Only a missing world's new settings row receives a stable ID derived from its exact name: concurrent first inserts by upgraded servers sharing a relational database use the primary key to choose one stored row, and a loser reads that winner, not its own defaults (`UltiKits/UltiWorlds#57`). JSON's existing-ID insert is a no-op, so the stored row is read back after a successful insert too; this does not add cross-process JSON-directory coordination. Pre-existing same-name duplicates are never merged or deleted, and older random-ID writers are not fenced; see README Known limitations. A settings change is written field by field through a conditional write (see `ultiworlds.settings.shared-db-external-change-kept`, `UltiKits/UltiWorlds#55`); when no stored row exists any more (deleted by another server on a shared database, or by hand) the console logs `worlds.log.settings_update_failed` and the change is kept in this server's memory only, exactly as after a failed write (`UltiKits/UltiWorlds#51`), until this server's next successful change to that world (which replaces it with what is stored) or a restart. A `world_settings` row whose name equals no loaded world exactly but equals one ignoring letter case (left by a version before `UltiKits/UltiWorlds#46`, which stored a command's result under the name as typed) is not used and not merged; at start-up each such row is listed in one WARNING (`worlds.log.settings_row_case_mismatch`) naming the row and the world | persistence | change a world's settings (or trigger an inventory-isolation swap), then restart the server | n/a | n/a | admin | none | WorldSettings, WorldInventory, WorldService#changeSettings, WorldService#init |
| ultiworlds.settings.shared-db-external-change-kept | A world-settings change never writes back a copy of the row: `/world set` (every option), `protect`, `unprotect`, `block`, `unblock`, `difficulty`, `postcmd add`/`clear` and `setspawn` each read the world's `world_settings` row from the database, change only the fields the command sets, and write the row with `DataOperator#updateIf` conditioned on every value read (a setting stored as unset included: it is compared as unset), so a change another server sharing the database made to any other setting of that world is kept. If the row changed between that read and the write, nothing is written and the change is read again and re-applied, at most three times; after the third miss the console logs `worlds.log.settings_update_failed` and the change is kept in this server's memory only (as after any failed write) until this server's next successful change to that world, which replaces it with what is stored, or a restart. The server's read cache is not refreshed from the database otherwise: a change made on another server reaches this server's own checks (the module's PvP damage check, protection, access, the world list) when this server next changes any setting of that world -- the change re-reads the row and keeps what it wrote -- or after a restart. The world's own Bukkit PvP flag changes only when a player changes into that world, so until then a PvP change made on another server is enforced by the module's damage check but not by the world flag; a difficulty change made on another server reaches this server's world only after a restart. Documented limit: if a local difficulty change misses all three writes and a later change to another setting succeeds, the cache returns to the stored difficulty but the live world keeps the unsaved difficulty until an explicit difficulty command or a restart; once contention subsides, re-apply the desired value with `/world difficulty <world> <level>` (`UltiKits/UltiWorlds#58`). Documented limit: spawn yaw and pitch are not compared (MySQL stores them as single-precision `FLOAT`, which does not compare equal to the value read) and are only ever written together with the spawn position, which is compared (`UltiKits/UltiWorlds#55`) | persistence | change a world's setting on one server while another server sharing the database changes another setting of the same world | n/a | n/a | admin | none | WorldService#changeSettings, WorldService#valuesAsRead, WorldCommand |

## Configuration

Every `@ConfigEntry`-annotated field on this module's one `@ConfigEntity` class (19 keys total,
matching the reconciliation table's own `@ConfigEntry` count exactly). Several of these keys
already have a behavioural row above (block/protect/teleport/wizard/auto-unload/inventory
isolation) — that row documents the *feature* the key drives, this row documents the *key*
itself, at key granularity, so the reconciliation table can prove every key is accounted for
without also making every behavioural row carry a `config` Kind.

Eight keys that nothing read were removed from `WorldConfig` and from the shipped `worlds.yml`
(UltiKits/UltiWorlds#38): the five `messages.*` keys and `gui_title`, and the two deprecated
aliases `unload_empty_worlds` and `unload_delay` (`auto_unload.enabled` and
`auto_unload.unload_after` are the keys that decide). A copy left in an operator's file is
reported by `ultiworlds.lifecycle.removed-key-warning`.

| ID | Feature | Kind | How to reach | Permission | Target | Tier | Manual | Source |
|---|---|---|---|---|---|---|---|---|
| ultiworlds.config.worlds.auto_unload.check_interval | Seconds between two auto-unload checks, and before the first one after load: range 1-107374182, enforced by the framework's config-bound `@Scheduled`, not by `@Range`; at least 10 seconds is recommended (the old minimum of 10 is no longer enforced). A value outside the range refuses the module at load; at `/ul reload` it is not applied, a WARNING names the key, the running interval is kept and the reload is reported as partial; the file is never rewritten. A valid change applies at `/ul reload`. It was never read before `UltiKits/UltiWorlds#38`: the check ran every 60 seconds | config | `config/worlds.yml: auto_unload.check_interval (default: 60)` | n/a | n/a | admin | brief | WorldService#checkAutoUnloadEmptyWorlds |
| ultiworlds.config.worlds.auto_unload.enabled | Master switch for the empty-world auto-unload scheduled task | config | `config/worlds.yml: auto_unload.enabled (default: false)` | n/a | n/a | admin | brief | WorldService#checkAutoUnloadEmptyWorlds |
| ultiworlds.config.worlds.auto_unload.unload_after | Seconds a non-protected, `autoUnload`-eligible world must sit empty before the scheduled task unloads it | config | `config/worlds.yml: auto_unload.unload_after (default: 300)` | n/a | n/a | admin | brief | WorldService#checkAutoUnloadEmptyWorlds |
| ultiworlds.config.worlds.default_world | The default world is always protected from automatic unloading, even when omitted from `protected_worlds`. `/world unload`/`/world delete` both refuse to act on it, and it is the fallback teleport target when kicking players out of a blocked/unloading world. Every site that compares a name against this key does so without regard to letter case — `/world unload`, `/world delete`'s own `worlds.world.delete.default` message, `WorldDeleteConfirmPage`, `WorldService#checkAutoUnloadEmptyWorlds`, and the service-level refusal in `WorldService#deleteWorld` — because `CraftServer#getWorld` resolves a world name as `name.toLowerCase(Locale.ROOT)`, so an exact comparison was bypassable by typing the name in another case. A value that is no loaded world is named in one WARNING at module enable and on every reload, with the world used instead (the server's first world) | config | `config/worlds.yml: default_world (default: "world")` | n/a | n/a | admin | detailed | WorldCommand#unloadWorld, WorldCommand#deleteWorld, WorldDeleteConfirmPage#confirm, WorldCommand#blockWorld, WorldService#deleteWorld, WorldService#checkAutoUnloadEmptyWorlds, WorldService#warnAboutUnknownDefaultWorld |
| ultiworlds.config.worlds.load_worlds_on_start | World names to load automatically during this module's own `@PostConstruct` boot step; an entry that cannot be loaded is skipped and named in one WARNING | config | `config/worlds.yml: load_worlds_on_start (default: [])` | n/a | n/a | admin | brief | WorldService#init |
| ultiworlds.config.worlds.protected_worlds | The `@ConfigEntry` on `WorldConfig#protectedWorlds` uses the message key `worlds.config.protected_worlds`. The English comment reads "Worlds that cannot be auto-unloaded or deleted"; both halves are enforced — the empty-world scheduled task skips a listed world, and `WorldService#deleteWorld` refuses to delete one, removing neither its folder nor its settings row (`UltiKits/UltiWorlds#20`, fixed). Both call sites compare names without regard to letter case, through one shared helper, so the two halves cannot drift apart again. The list does NOT restrict `/world unload`, which the key's comment does not claim: only the *auto*-unload task consults it | config | `config/worlds.yml: protected_worlds (default: [world, world_nether, world_the_end])` | n/a | n/a | admin | detailed | WorldService#checkAutoUnloadEmptyWorlds, WorldService#deleteWorld, WorldService#isDeleteProtected |
| ultiworlds.config.worlds.tp_to_world.cooldown | Per-player teleport cooldown (seconds) enforced inside `WorldService#teleportToWorld`, independent of `/world tp`'s own separate 5-second `@CmdCD` command-level cooldown | config | `config/worlds.yml: tp_to_world.cooldown (default: 10)` | n/a | n/a | admin | detailed | WorldService#canTeleport |
| ultiworlds.config.worlds.tp_to_world.enabled | Master switch for `/world tp` specifically; does NOT gate teleports triggered by clicking a world in the GUI, nor any other cross-world teleport `WorldListener#onPlayerTeleport` intercepts | config | `config/worlds.yml: tp_to_world.enabled (default: true)` | n/a | n/a | admin | detailed | WorldCommand#teleportToWorld |
| ultiworlds.config.worlds.tp_to_world.permission_per_world | Whether entering a world requires the specific `ultiworlds.world.<name>` (or `ultiworlds.world.*`) permission node, checked both by `/world tp` and by the general cross-world teleport guard | config | `config/worlds.yml: tp_to_world.permission_per_world (default: false)` | n/a | n/a | admin | brief | WorldService#checkTeleportPermissions |
| ultiworlds.config.worlds.tp_to_world.show_description | Whether a world's configured description is sent to the player immediately after a successful teleport | config | `config/worlds.yml: tp_to_world.show_description (default: true)` | n/a | n/a | admin | brief | WorldService#sendDescription |
| ultiworlds.config.worlds.world_isolation.enabled | Master switch for per-world inventory isolation — see `## Configuration Gate` for registration at startup and the reload warning | config | `config/worlds.yml: world_isolation.enabled (default: false)` | n/a | n/a | admin | detailed | InventoryIsolationService (`@ConditionalOnConfig`) |
| ultiworlds.config.worlds.world_isolation.separate_effects | Whether to save and restore active potion effects per inventory-isolation group. Effects are saved by registry key. Unqualified keys and older Bukkit names are also accepted. Particle and HUD icon visibility are saved independently. For older records without an icon flag, the icon follows particle visibility. | config | `config/worlds.yml: world_isolation.separate_effects (default: false)` | n/a | n/a | admin | brief | InventoryIsolationService#transition, InventoryIsolationService#snapshot, InventoryIsolationService#apply |
| ultiworlds.config.worlds.world_isolation.separate_ender_chest | Whether ender chest contents are saved/restored per inventory-isolation group | config | `config/worlds.yml: world_isolation.separate_ender_chest (default: true)` | n/a | n/a | admin | brief | InventoryIsolationService#transition, InventoryIsolationService#snapshot, InventoryIsolationService#apply |
| ultiworlds.config.worlds.world_isolation.separate_experience | Whether XP level/points are saved/restored per inventory-isolation group | config | `config/worlds.yml: world_isolation.separate_experience (default: false)` | n/a | n/a | admin | brief | InventoryIsolationService#transition, InventoryIsolationService#snapshot, InventoryIsolationService#apply |
| ultiworlds.config.worlds.world_isolation.separate_health | Whether health/max-health are saved/restored per inventory-isolation group | config | `config/worlds.yml: world_isolation.separate_health (default: false)` | n/a | n/a | admin | brief | InventoryIsolationService#transition, InventoryIsolationService#snapshot, InventoryIsolationService#apply |
| ultiworlds.config.worlds.world_isolation.separate_hunger | Whether food level/saturation are saved/restored per inventory-isolation group | config | `config/worlds.yml: world_isolation.separate_hunger (default: false)` | n/a | n/a | admin | brief | InventoryIsolationService#transition, InventoryIsolationService#snapshot, InventoryIsolationService#apply |
| ultiworlds.config.worlds.world_isolation.separate_inventory | Whether main inventory, armor, and off-hand contents are saved/restored per inventory-isolation group | config | `config/worlds.yml: world_isolation.separate_inventory (default: true)` | n/a | n/a | admin | brief | InventoryIsolationService#transition, InventoryIsolationService#snapshot, InventoryIsolationService#apply |
| ultiworlds.config.worlds.world_isolation.shared_world_ids_migrated | On first isolation startup, UltiWorlds writes zero-based `group_N` IDs for a fully legacy list and sets this flag. Leave it true so later edits cannot reassign old keys by position. | config | `config/worlds.yml: world_isolation.shared_world_ids_migrated (default: false)` | n/a | n/a | admin | brief | InventoryIsolationService#migrateGroups |
| ultiworlds.config.worlds.world_isolation.shared_worlds | Each entry binds a permanent inventory key to comma-separated worlds, e.g. `group_0=a,b`. Start isolation once with the unchanged legacy list before editing it. If the original order is lost, restore a backup or supply verified IDs manually. Keep each ID when reordering entries or members. The reorder guarantee requires each world to appear in only one group. Before changing membership, move all affected players to an unchanged independent world. For splits or merges choose which existing record to keep by retaining its ID, and use unused numbers for new groups. Retired records remain stored. Shared rows use `group/group_N` and standalone worlds named like group IDs use `world/group_N` after legacy key migration. Missing, invalid or duplicate IDs disable switching for affected worlds and log an error. When a swap is blocked, the player keeps the live inventory and its origin world across visits and restarts. During an uninterrupted visit from a valid origin the next resolved crossing uses that origin for the save. After a restart or rejoin with a blocked crossing pending, the first resolved crossing saves the carried inventory in a separate `ulti_world_inventory` row under a unique `recovery/<UUID>` key before loading the destination. The player and console receive the key for administrator recovery. If the recovery write fails the player keeps the carried items and the switch stays pending. A failed migration leaves unconverted groups disabled. An unreadable configuration or a legacy list that loses entries or changes types when loaded disables all swaps without writing IDs. Otherwise, a world not named in any group is its own singleton group. Names are matched ignoring case (folded in `Locale.ROOT`), like the server's own world lookup, so `MyWorld` in the list applies to the world `myworld`; a name listed a second time, in any case, is ignored with one WARNING naming both entries, and the world stays in the group of the first (`UltiKits/UltiWorlds#34`: a case mismatch made each world its own group, so a portal transit emptied the inventory) | config | `config/worlds.yml: world_isolation.shared_worlds (default: ["world,world_nether,world_the_end"])` | n/a | n/a | admin | detailed | InventoryIsolationService#parseWorldGroups, InventoryIsolationService#getWorldGroup |
| ultiworlds.config.worlds.world_spawn.use_spawn_location | Whether a teleport destination uses the world's configured custom spawn (`WorldSettings#spawnX/Y/Z`, when non-zero X) instead of the world's own Bukkit spawn location | config | `config/worlds.yml: world_spawn.use_spawn_location (default: true)` | n/a | n/a | admin | brief | WorldService#resolveDestination |
