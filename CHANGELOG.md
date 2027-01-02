# Changelog

All notable changes to this project are documented in this file.
Format based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

本文件记录本项目的所有重要更改，格式基于 [Keep a Changelog](https://keepachangelog.com/en/1.1.0/)。

## [5.3.0] - 2027-01-02

**Upgrade warning** In worlds with only `protectInteract` enabled, players can mine and place blocks after upgrading.
In 5.2.0, placement was blocked and mining could trigger a denial even when the block eventually broke.
Enable both `protectBreak` and `protectPlace` before upgrading to prevent this.

**升级提醒** 只开启 `protectInteract` 的世界，升级后玩家能挖也能放。5.2.0 会阻止放置，挖掘时可能提示禁止交互，即使持续挖掘后方块仍会被挖掉。要防止破坏，请在升级前同时开启 `protectBreak` 和 `protectPlace`。

Requires UltiTools-API 7.15.0 or later. To upgrade from 5.2.0, stop the server, back up configuration and data,
replace the UltiWorlds JAR and restart. For earlier versions, read the [5.2.0 upgrade notes](https://github.com/UltiKits/UltiWorlds/blob/v5.2.0/CHANGELOG.md#520---2027-01-02) first.

需要 UltiTools-API 7.15.0 或更高版本。从 5.2.0 升级时，先停服，备份配置和数据，替换 UltiWorlds JAR 后再启动。
从更早版本升级前请先阅读 [5.2.0 升级说明](https://github.com/UltiKits/UltiWorlds/blob/v5.2.0/CHANGELOG.md#520---2027-01-02)。

### Independent protection settings / 保护开关各自生效

Interaction protection still blocks opening chests and using tools such as hoes. Mining and bucket collection follow
break protection. Placing blocks or decorations and emptying buckets follow placement protection, even against a chest.
The defaults, bypass permission and `/world protect` settings are unchanged.

交互保护仍会阻止开箱、锄地等操作。挖掘和用桶舀取由破坏保护控制，放置方块、装饰物和倒桶由放置保护控制。
允许放置时可以对着箱子放方块，箱子不会打开。默认值、绕过权限和 `/world protect` 的设置不变。

**Known limits** With interaction protection on, water aimed at a fence may land beside it even when sneaking. If a bucket or boat does nothing against a chest or cauldron, sneak and try again with a valid target and enough space.

**已知限制** 开启交互保护时，水桶对准栅栏可能把水倒在旁边，潜行也无法避免。若拿桶或船点击箱子、炼药锅时没有反应或提示，请按住潜行键，选有足够空间的有效位置重试。

## [5.2.0] - 2027-01-02

Requires UltiTools-API 7.15.0 or later. To upgrade from 5.1.0, stop the server, back up configuration and data,
replace the UltiWorlds JAR and restart. No settings or saved data need to change. Review any custom protection messages.
For earlier versions, read the [5.1.0 upgrade notes](https://github.com/UltiKits/UltiWorlds/blob/v5.1.0/CHANGELOG.md#510---2027-01-01) first.

### World protection and teleport cooldown

Break protection now covers bucket collection, decorations, vehicles and player attacks on non-enemy mobs.
Placement protection covers emptying buckets, decorations, vehicles and end crystals. Interaction protection covers
item frames and armor stand equipment. Break protection also stops player-created lingering potion clouds from damaging non-enemy mobs.
A teleport denied by the cooldown now shows at least one second remaining.

**Known limits** A flaming arrow can detonate a TNT minecart before the vehicle damage event fires. The explosion can hurt nearby mobs. Players can also place and break cushions (`Cushion`) in protected worlds.

### 升级说明

需要 UltiTools-API 7.15.0 或更高版本。从 5.1.0 升级时，先停服，备份配置和数据，替换 UltiWorlds JAR 后再启动。
无需修改设置或已保存的数据。若自定义了保护提示，请检查措辞。从更早版本升级前请先阅读 [5.1.0 升级说明](https://github.com/UltiKits/UltiWorlds/blob/v5.1.0/CHANGELOG.md#510---2027-01-01)。

### 世界保护与传送冷却

破坏保护新增用桶舀取、破坏装饰和载具、攻击非怪物生物。放置保护新增倒桶、放置装饰、载具与末影水晶。
交互保护新增展示框操作和盔甲架换装。破坏保护也会拦截玩家投出的滞留型伤害药水云对非怪物生物的伤害。因冷却拒绝传送时，剩余时间至少显示 1 秒。

**已知限制** 火焰箭可在载具受伤事件触发前引爆 TNT 矿车，爆炸仍可能伤害附近生物。玩家也可以在受保护的世界放置和破坏坐垫（`Cushion`）。

## [5.1.0] - 2027-01-01

Requires UltiTools-API 7.15.0 or later. To upgrade from 5.0.0, stop the server, back up your configuration and data,
replace the UltiWorlds JAR and start the server. No settings or saved data need to change.
If you use an earlier version, read the [5.0.0 upgrade notes](https://github.com/UltiKits/UltiWorlds/blob/v5.0.0/CHANGELOG.md#500---2026-12-31) first.

### World list

Hover over a blocked world in `/world` to see “⛔ Blocked” in brighter red by default, with or without the panel pack.
The upgrade preserves any custom text or color you set for `worlds.gui.blocked`.

### 升级说明

需要 UltiTools-API 7.15.0 或更高版本。从 5.0.0 升级时，先停服，备份配置和数据，替换 UltiWorlds JAR 后再启动。
无需修改设置或已保存的数据。从更早版本升级前，请先阅读 [5.0.0 升级说明](https://github.com/UltiKits/UltiWorlds/blob/v5.0.0/CHANGELOG.md#500---2026-12-31)。

### 世界列表

在 `/world` 世界列表中，将鼠标悬停在已封禁的世界上，提示中的“⛔ 已禁止”默认以更亮的红色显示，无论是否使用面板材质包。
升级不会覆盖你为 `worlds.gui.blocked` 自定义的文字或颜色。

## [5.0.0] - 2026-12-31

Requires UltiTools-API 7.15.0 or later. Stop the server and [back up your configuration and data](README.md#backup).
Replace both the UltiTools and UltiWorlds JARs, then start the server. The new dialogs require no changes to settings or saved data.

Before upgrading from a version earlier than 4.0.0, read the sections newer than your version in order.
If you already use 4.0.x, check any later upgrade notes in this list, especially if you use inventory isolation.

1. [2.0.0](https://github.com/UltiKits/UltiWorlds/blob/v5.0.0/CHANGELOG.md#200---2026-10-21)
2. [3.0.0](https://github.com/UltiKits/UltiWorlds/blob/v5.0.0/CHANGELOG.md#300---2026-12-07)
3. [4.0.0](https://github.com/UltiKits/UltiWorlds/blob/v5.0.0/CHANGELOG.md#400---2026-12-24)
4. [4.0.1](https://github.com/UltiKits/UltiWorlds/blob/v5.0.0/CHANGELOG.md#401---2026-12-25)
5. [4.0.4](https://github.com/UltiKits/UltiWorlds/blob/v5.0.0/CHANGELOG.md#404---2026-12-26)

### World selection and removal

- `/world` lists eight worlds per page with environment and player counts. Colors distinguish dimensions, and locked
  destinations are marked. Hover for details or select an available world to teleport.
- UltiWorlds substitutes some custom panel icons, such as a sapling for a grass block. On UltiTools 7.15.0,
  an item without a matching texture can leave a blank space. UltiTools 7.15.2 uses a fallback texture in that case.
  For a consistent icon, choose a flat item such as `EMERALD`.
- `/world delete <name>` removes the world from management and **keeps the save on disk**. Players now see the world
  name, a reminder that the save is kept and a 30-second limit. Cancel comes first. Players see a chat message
  when confirmation expires. Local console confirmation is unchanged. Repeat the same command within 30 seconds.
- If your client cannot display dialogs, use `/world list` to see visible worlds in chat and `/world tp <world>`
  to teleport if the server enables that command. Players need dialog support to confirm world removal.

### Optional resource pack

Once someone on the server opens a panel or a non-form dialog, such as the world picker or removal confirmation,
players may be prompted to download the panel pack on subsequent joins. Declining it leaves both plain dialogs
available. To turn off panels, set `mode: "off"` under `dialog-panel` in `plugins/UltiTools/config.yml`.
Upgrading an older configuration does not add this section. If it is missing, add it yourself.
Save the file and run `/ul reload`.

### Custom translations

- Plain dialogs use `worlds.gui.{title,previous,next}` and `worlds.gui.delete.{title,ok}`. New keys are
  `worlds.gui.{count,detail,empty}` and `worlds.gui.delete.{summary,body,unavailable}`.
  The exit button at the bottom uses the new `worlds.panel.leave` key.
- New panel keys for the world list are `worlds.panel.{title,count,travel,online,locked}`. New removal keys are
  `worlds.panel.{remove,window,kept,effect,effect_short,save,ok}`. Both versions use `worlds.gui.delete.cancel`.
- For a count of one, use `worlds.panel.count_one`, `worlds.gui.count_one`, `worlds.world.list.item_one` and
  `worlds.error.players_left_one`. All four keys are new. Other counts use the keys without `_one`.
- The dialogs no longer use `worlds.gui.{click_to_tp,first,last}`.

### 升级说明

需要 UltiTools-API 7.15.0 或更高版本。请先停服并[备份配置和数据](README.md#备份)，再替换 UltiTools 和 UltiWorlds 两个 JAR，最后启动服务器。
新对话框无需改动现有设置或已保存的数据。

从 4.0.0 以前的版本升级时，请先按顺序阅读下列比当前版本新的章节。已使用 4.0.x 的服主也请查看列表中后续版本的升级说明，尤其是开启了背包隔离的服主。

1. [2.0.0](https://github.com/UltiKits/UltiWorlds/blob/v5.0.0/CHANGELOG.md#200---2026-10-21)
2. [3.0.0](https://github.com/UltiKits/UltiWorlds/blob/v5.0.0/CHANGELOG.md#300---2026-12-07)
3. [4.0.0](https://github.com/UltiKits/UltiWorlds/blob/v5.0.0/CHANGELOG.md#400---2026-12-24)
4. [4.0.1](https://github.com/UltiKits/UltiWorlds/blob/v5.0.0/CHANGELOG.md#401---2026-12-25)
5. [4.0.4](https://github.com/UltiKits/UltiWorlds/blob/v5.0.0/CHANGELOG.md#404---2026-12-26)

### 选择和移出世界

- `/world` 每页列出 8 个世界，显示环境和人数，按维度配色并标出已锁定的世界。悬停可查看详情，点击可用的世界即可传送。
- UltiWorlds 会替换部分自定义面板图标，例如用橡树树苗代替草方块。在 UltiTools 7.15.0 上，找不到对应纹理的物品可能留空。
  在这种情况下，UltiTools 7.15.2 会显示替代纹理。希望图标显示一致时，可选用 `EMERALD` 等平面物品。
- `/world delete <名称>` 将世界移出管理，**不会删除磁盘上的存档**。玩家现在会看到确认对话框，其中列出世界名、保留存档的说明和 30 秒时限。
  取消按钮排在首位，超时后聊天栏会提示确认已过期。本机控制台的确认方式不变，仍需在 30 秒内重复同一条命令。
- 如果客户端无法显示对话框，可用 `/world list` 在聊天栏查看可见世界。服务器开启了传送命令时，可用 `/world tp <世界>` 传送。
  玩家确认移出世界需要客户端支持对话框。

### 可选材质包

服务器上首次有人打开面板或非表单对话框（例如世界列表或移出确认）后，玩家再次进服时才可能收到下载面板材质包的询问。拒绝后仍可使用普通版的世界列表和移出确认对话框。
要关闭面板，请在 `plugins/UltiTools/config.yml` 的 `dialog-panel` 下设置 `mode: "off"`。
升级旧配置时不会自动添加这一节，缺少时请自行添加。保存后执行 `/ul reload`。

### 自定义翻译

- 普通版使用 `worlds.gui.{title,previous,next}` 和 `worlds.gui.delete.{title,ok}`，新增
  `worlds.gui.{count,detail,empty}` 和 `worlds.gui.delete.{summary,body,unavailable}`。底部的离开按钮使用新增的 `worlds.panel.leave`。
- 面板列表新增 `worlds.panel.{title,count,travel,online,locked}`，移出确认新增
  `worlds.panel.{remove,window,kept,effect,effect_short,save,ok}`。两版共用 `worlds.gui.delete.cancel`。
- 数量为 1 时使用 `worlds.panel.count_one`、`worlds.gui.count_one`、`worlds.world.list.item_one` 和
  `worlds.error.players_left_one`。这四个键均为新增，其他数量使用不带 `_one` 的键。
- 对话框不再使用 `worlds.gui.{click_to_tp,first,last}`。

## [4.0.4] - 2026-12-26

Requires UltiTools-API 7.8.0 or later. When updating from 4.0.1, 4.0.2 or 4.0.3, replace the module JAR and restart the
server, and read the upgrade notes below. When updating from a version before 4.0.1, first read each of these changelog
sections that is newer than your version, in this order:

1. [2.0.0](https://github.com/UltiKits/UltiWorlds/blob/v4.0.4/CHANGELOG.md#200---2026-10-21)
2. [3.0.0](https://github.com/UltiKits/UltiWorlds/blob/v4.0.4/CHANGELOG.md#300---2026-12-07)
3. [4.0.0](https://github.com/UltiKits/UltiWorlds/blob/v4.0.4/CHANGELOG.md#400---2026-12-24)
4. [4.0.1](https://github.com/UltiKits/UltiWorlds/blob/v4.0.4/CHANGELOG.md#401---2026-12-25)

Where those sections ask you to back up or restore, follow the [backup steps in the README](https://github.com/UltiKits/UltiWorlds/blob/v4.0.4/README.md#backup): stop the
server first, and include every place where the module keeps data.

需要 UltiTools-API 7.8.0 或更高版本。从 4.0.1、4.0.2 或 4.0.3 升级时，替换模块 JAR 并重启服务器，并阅读下面的升级说明。从 4.0.1 以前的版本升级时，
请先按顺序阅读下列更新日志中比你当前版本新的各节：

1. [2.0.0](https://github.com/UltiKits/UltiWorlds/blob/v4.0.4/CHANGELOG.md#200---2026-10-21)
2. [3.0.0](https://github.com/UltiKits/UltiWorlds/blob/v4.0.4/CHANGELOG.md#300---2026-12-07)
3. [4.0.0](https://github.com/UltiKits/UltiWorlds/blob/v4.0.4/CHANGELOG.md#400---2026-12-24)
4. [4.0.1](https://github.com/UltiKits/UltiWorlds/blob/v4.0.4/CHANGELOG.md#401---2026-12-25)

这些章节要求备份或还原时，请按 [README 的备份步骤](https://github.com/UltiKits/UltiWorlds/blob/v4.0.4/README.md#备份)操作：先停服，并包含模块存放数据的每个位置。

### Upgrade notes

- Only with `world_isolation.enabled` on, when you update from 3.0.0 or earlier, or did so before and some players have not joined
  since: 3.0.0 and earlier did not record which group a player's inventory belongs to, so the world in which a player logged out
  must be loaded when that player first joins with the new version. Otherwise the inventory saved for the main world's group may be
  replaced later. Worlds in the same group as the main world are not affected. What to do:
  - Before the first start of the new version, stop the server and back up the inventory database, the player data and `worlds.yml`
    together.
  - List every world in which players may have logged out in `load_worlds_on_start`, and check that the console shows no warning that
    an entry could not be loaded. Worlds that another plugin loads before players join need no entry. Keep `auto_unload.enabled` off.
  - Keep it this way until every player from before the update has joined once with the new version, not only for the first start.
- 仅在开启 `world_isolation.enabled`，并且从 3.0.0 或更早版本升级（或以前这样升级过、之后还有玩家没进过服）时需要：3.0.0 及更早版本没有记下
  玩家身上的背包属于哪一组，所以玩家第一次用新版进服时，他下线的那个世界必须已经加载；否则主世界组保存的背包之后可能被替换。与主世界同组的
  世界不受影响。请这样做：
  - 第一次启动新版之前，停服并一起备份背包数据库、玩家数据和 `worlds.yml`。
  - 把玩家可能下线的世界都写进 `load_worlds_on_start`，并确认控制台没有条目加载失败的警告。由别的插件在玩家进服前加载好的世界不用写。
    不要开启 `auto_unload.enabled`。
  - 一直保持这样，直到升级前的老玩家都用新版进过一次服，而不只是第一次启动时。
- If several servers share one database: older versions did not record that the module had turned off a world's PvP rule. The record
  is added when a player enters a world whose `pvp` setting is off. If the setting was turned back on from another server before
  that, run `/world set <world> pvp true` once on this server.
- 多台服务器共用数据库时：旧版本没有记下世界的 PvP 规则是由模块关掉的。`pvp` 设置为关的世界，有玩家进入时会补上记录。如果在那之前设置已在
  别的服务器改回开，请在本服执行一次 `/world set <世界> pvp true`。
- If `world_isolation.separate_health` is on (it is off by default): a maximum health that an earlier version left too high does not
  go back by itself. While the player is online, run `/attribute <player> minecraft:max_health base set 20` once in a world of each
  affected group; use your server's value if it is not 20. Each group keeps its own value.
- 开启了 `world_isolation.separate_health`（默认关闭）时：旧版本留下的偏高的最大生命不会自动变回。请在玩家在线时，到每个受影响的组的世界里各执行一次
  `/attribute <玩家> minecraft:max_health base set 20`；服务器用的不是 20 就填自己的数值。每个组各存一份。

### Fixed

- PvP that was turned off with `/gamerule` or by another plugin now stays off when players enter the world. A `pvp` setting that is
  off still turns the world's PvP rule off when a player enters, and `/world set <world> pvp true|false` still changes the rule at
  once (UltiKits/UltiWorlds#160).
- 用 `/gamerule` 或其他插件关掉的 PvP，现在在玩家进入该世界后仍然保持关闭。`pvp` 设置为关时，玩家进入仍会关掉该世界的 PvP 规则；
  `/world set <世界> pvp true|false` 仍然立即修改规则（UltiKits/UltiWorlds#160）。
- `/world info` and the world list now show PVP as "Enabled" only when both the setting and the world's own PvP rule are on
  (UltiKits/UltiWorlds#160).
- `/world info` 和世界列表里的 PVP，现在只有设置和世界自身的规则都为开时才显示“已启用”（UltiKits/UltiWorlds#160）。
- With `world_isolation.separate_health` on, each group now stores and restores the base value of maximum health. Bonuses from potions,
  equipment and other plugins are counted on top of it, and current health above the base value is kept
  (UltiKits/UltiWorlds#160).
- 开启 `world_isolation.separate_health` 时，现在每个组保存和恢复的是最大生命的基础值，药水、装备和其他插件的加成另外计算；高于基础值的
  当前生命会保留（UltiKits/UltiWorlds#160）。

## [4.0.3] - 2026-12-25

Requires UltiTools-API 7.8.0 or later. When updating from 4.0.1 or 4.0.2, replace the module JAR and restart the server; no
configuration or data has to be changed. When updating from a version before 4.0.1, first read each of these changelog
sections that is newer than your version, in this order:

1. [2.0.0](https://github.com/UltiKits/UltiWorlds/blob/v4.0.3/CHANGELOG.md#200---2026-10-21)
2. [3.0.0](https://github.com/UltiKits/UltiWorlds/blob/v4.0.3/CHANGELOG.md#300---2026-12-07)
3. [4.0.0](https://github.com/UltiKits/UltiWorlds/blob/v4.0.3/CHANGELOG.md#400---2026-12-24)
4. [4.0.1](https://github.com/UltiKits/UltiWorlds/blob/v4.0.3/CHANGELOG.md#401---2026-12-25)

Where those sections ask you to back up or restore, follow the [backup steps in the README](https://github.com/UltiKits/UltiWorlds/blob/v4.0.3/README.md#backup): stop the
server first, and include every place where the module keeps data.

需要 UltiTools-API 7.8.0 或更高版本。从 4.0.1 或 4.0.2 升级时，替换模块 JAR 并重启服务器即可，不需要改配置或数据。从 4.0.1 以前的版本升级时，
请先按顺序阅读下列更新日志中比你当前版本新的各节：

1. [2.0.0](https://github.com/UltiKits/UltiWorlds/blob/v4.0.3/CHANGELOG.md#200---2026-10-21)
2. [3.0.0](https://github.com/UltiKits/UltiWorlds/blob/v4.0.3/CHANGELOG.md#300---2026-12-07)
3. [4.0.0](https://github.com/UltiKits/UltiWorlds/blob/v4.0.3/CHANGELOG.md#400---2026-12-24)
4. [4.0.1](https://github.com/UltiKits/UltiWorlds/blob/v4.0.3/CHANGELOG.md#401---2026-12-25)

这些章节要求备份或还原时，请按 [README 的备份步骤](https://github.com/UltiKits/UltiWorlds/blob/v4.0.3/README.md#备份)操作：先停服，并包含模块存放数据的每个位置。

### Fixed

- Players are no longer sent into lava, fire or solid blocks, or above a deep drop, when a world's own spawn point is such a
  place, which is common in Nether worlds. They now arrive at the nearest safe place within 16 blocks. This covers `/world tp`,
  the world list, the creation wizard, and players moved to the default world by `/world block`, `/world unload` and
  `/world delete`. A spawn point that does not hurt is used unchanged, and so is a spawn saved with `/world setspawn`. Players in
  creative or spectator mode still go straight to the spawn point (UltiKits/UltiWorlds#158).
- 世界自身的出生点在岩浆、火、实心方块里或高处时（下界世界很常见），玩家不再被直接送过去受伤，而是到达 16 格内最近的安全位置。
  `/world tp`、世界列表、创建向导，以及 `/world block`、`/world unload` 和 `/world delete` 把玩家移到默认世界时都是如此。不会伤人的出生点
  和用 `/world setspawn` 保存的出生点照旧使用，坐标不变。创造和旁观模式的玩家仍直接到达出生点（UltiKits/UltiWorlds#158）。
- If there is no safe place nearby, the player is not teleported and is told that an administrator can set a spawn with
  `/world setspawn`; no cooldown starts and no post-teleport command runs. Players who have to leave a world that is being
  blocked, unloaded or removed are still sent to the spawn point of the default world (UltiKits/UltiWorlds#158).
- 附近找不到安全位置时不传送，并提示管理员可以用 `/world setspawn` 设置出生点；不开始冷却，也不执行传送后命令。因世界被封锁、卸载或
  移出管理而必须离开的玩家，仍会被送到默认世界的出生点（UltiKits/UltiWorlds#158）。

## [4.0.2] - 2026-12-25

Requires UltiTools-API 7.8.0 or later. When updating from 4.0.1, replace the module JAR and restart the server; no
configuration or data has to be changed. When updating from a version before 4.0.1, first read each of these changelog
sections that is newer than your version, in this order:

1. [2.0.0](https://github.com/UltiKits/UltiWorlds/blob/v4.0.2/CHANGELOG.md#200---2026-10-21)
2. [3.0.0](https://github.com/UltiKits/UltiWorlds/blob/v4.0.2/CHANGELOG.md#300---2026-12-07)
3. [4.0.0](https://github.com/UltiKits/UltiWorlds/blob/v4.0.2/CHANGELOG.md#400---2026-12-24)
4. [4.0.1](https://github.com/UltiKits/UltiWorlds/blob/v4.0.2/CHANGELOG.md#401---2026-12-25)

Where those sections ask you to back up or restore, follow the [backup steps in the README](https://github.com/UltiKits/UltiWorlds/blob/v4.0.2/README.md#backup): stop the
server first, and include every place where the module keeps data.

需要 UltiTools-API 7.8.0 或更高版本。从 4.0.1 升级时，替换模块 JAR 并重启服务器即可，不需要改配置或数据。从 4.0.1 以前的版本升级时，
请先按顺序阅读下列更新日志中比你当前版本新的各节：

1. [2.0.0](https://github.com/UltiKits/UltiWorlds/blob/v4.0.2/CHANGELOG.md#200---2026-10-21)
2. [3.0.0](https://github.com/UltiKits/UltiWorlds/blob/v4.0.2/CHANGELOG.md#300---2026-12-07)
3. [4.0.0](https://github.com/UltiKits/UltiWorlds/blob/v4.0.2/CHANGELOG.md#400---2026-12-24)
4. [4.0.1](https://github.com/UltiKits/UltiWorlds/blob/v4.0.2/CHANGELOG.md#401---2026-12-25)

这些章节要求备份或还原时，请按 [README 的备份步骤](https://github.com/UltiKits/UltiWorlds/blob/v4.0.2/README.md#备份)操作：先停服，并包含模块存放数据的每个位置。

### Fixed

- `/world unload` and `/world delete` now say why they fail when players could not be moved out, for example because another
  plugin cancelled the teleport: the administrator is told how many players are still in the world, and the world stays
  loaded. `/world block` gives the same number; the world is blocked all the same. Players who are still inside are no
  longer told that they were moved (UltiKits/UltiWorlds#148).
- 玩家没能移出时（例如传送被其他插件取消），`/world unload` 和 `/world delete` 失败后现在会说明原因：管理员会看到还有几名玩家留在该世界，
  世界保持加载。`/world block` 也会给出人数，但世界照样封锁。仍在里面的玩家不再收到已被移出的提示（UltiKits/UltiWorlds#148）。
- Only if `tp_to_world.permission_per_world` is on (it is off by default): `/world block`, `/world unload` and
  `/world delete` can now move out players who have no permission for the default world. Before, those players stayed
  inside, and the unload could not finish. Players who go to the default world on their own still need its permission
  (UltiKits/UltiWorlds#148).
- 仅在开启 `tp_to_world.permission_per_world`（默认关闭）时：`/world block`、`/world unload` 和 `/world delete` 现在能把没有默认世界权限的
  玩家移出去。以前这些玩家会留在原世界，卸载也无法完成。玩家自己前往默认世界，仍然需要该世界的权限（UltiKits/UltiWorlds#148）。
- These three commands can now also move players to a default world that is itself blocked or locked
  (UltiKits/UltiWorlds#148).
- 默认世界自身被封锁或锁定时，这三个命令现在也能把玩家移过去（UltiKits/UltiWorlds#148）。

## [4.0.1] - 2026-12-25

Requires UltiTools-API 7.8.0 or later. When updating from a version before 4.0.0, first read each of these changelog
sections that is newer than your version, in this order:

1. [2.0.0](https://github.com/UltiKits/UltiWorlds/blob/v4.0.1/CHANGELOG.md#200---2026-10-21)
2. [3.0.0](https://github.com/UltiKits/UltiWorlds/blob/v4.0.1/CHANGELOG.md#300---2026-12-07)
3. [4.0.0](https://github.com/UltiKits/UltiWorlds/blob/v4.0.1/CHANGELOG.md#400---2026-12-24)

需要 UltiTools-API 7.8.0 或更高版本。从 4.0.0 以前的版本升级时，请先按顺序阅读下列更新日志中比你当前版本新的各节：

1. [2.0.0](https://github.com/UltiKits/UltiWorlds/blob/v4.0.1/CHANGELOG.md#200---2026-10-21)
2. [3.0.0](https://github.com/UltiKits/UltiWorlds/blob/v4.0.1/CHANGELOG.md#300---2026-12-07)
3. [4.0.0](https://github.com/UltiKits/UltiWorlds/blob/v4.0.1/CHANGELOG.md#400---2026-12-24)

### Upgrade notes

- If you saved a spawn with `/world setspawn` at X = 0, it takes effect after the update while
  `world_spawn.use_spawn_location` is on: `/world tp` and the world list take players to the exact position and view
  direction you saved, not to the world's own spawn point. To use another place, run `/world setspawn` there.
- 如果用 `/world setspawn` 在 X = 0 处保存过出生点，升级后只要 `world_spawn.use_spawn_location` 开启，它就会生效：`/world tp`
  和世界列表会把玩家送到当时保存的准确位置和朝向，而不是世界自身的出生点。想换位置，请在新位置再执行一次 `/world setspawn`。
- The message `worlds.wizard.error` no longer has the `<error>` argument. If you customised this message in
  `plugins/UltiTools/pluginConfig/UltiWorlds/messages/<locale>.yml`, remove `<error>` from it, or players see it as plain
  text. The reason is in the console.
- 消息 `worlds.wizard.error` 不再提供 `<error>` 参数。如果在 `plugins/UltiTools/pluginConfig/UltiWorlds/messages/<locale>.yml`
  中自定义过这条文案，请删掉其中的 `<error>`，否则玩家会看到这段原文。具体原因请看控制台。
- With inventory isolation on, players now see a message when they enter a world whose inventory switching is disabled, for
  example because its `shared_worlds` entry has no valid ID. The console error at startup says how to correct the entry.
- 开启背包隔离时，玩家进入已停用背包切换的世界，现在会看到一条提示。例如该世界所在的 `shared_worlds` 条目缺少有效标识时就会停用；
  启动时的控制台错误会说明如何改正。
- Correction to the 4.0.0 upgrade notes, for those updating from an earlier version: the player data to back up is in
  `players/data` in the main world folder. Only the older layout uses `playerdata`. If both exist, back up both.
- 更正 4.0.0 的升级说明（从更早版本升级时需要）：要备份的玩家数据在主世界文件夹下的 `players/data`，只有旧布局才用
  `playerdata`；两个都在就都备份。

### Changed

- The comments of `tp_to_world.enabled` and `world_spawn.use_spawn_location` in `config/worlds.yml` now describe what the
  options do: the first turns only `/world tp` on or off, not the world list; the second chooses between the position saved
  by `/world setspawn` and the world's own spawn point. Comments that the module wrote earlier are updated at the next start
  (UltiKits/UltiWorlds#149, UltiKits/UltiWorlds#150).
- `config/worlds.yml` 中 `tp_to_world.enabled` 和 `world_spawn.use_spawn_location` 的注释改为说明实际作用：前者只开关
  `/world tp` 命令，不影响世界列表；后者决定使用 `/world setspawn` 保存的位置，还是世界自身的出生点。模块以前写入的注释会在
  下次启动时更新（UltiKits/UltiWorlds#149、UltiKits/UltiWorlds#150）。

### Fixed

- A teleport that another plugin cancels is no longer reported as a success. The player is told that the teleport failed, the
  cooldown set by `tp_to_world.cooldown` does not start and the world's post-teleport commands do not run. The creation
  wizard no longer claims an arrival either (UltiKits/UltiWorlds#140).
- 传送被其他插件取消时不再提示成功：玩家会收到传送失败的提示，不进入 `tp_to_world.cooldown` 设置的冷却，也不执行该世界的
  传送后命令。创建向导也不再误报已传送（UltiKits/UltiWorlds#140）。
- Explosion protection now also covers beds and respawn anchors (UltiKits/UltiWorlds#141).
- 爆炸保护现在也覆盖床和重生锚（UltiKits/UltiWorlds#141）。
- A spawn saved by `/world setspawn` at X = 0 is no longer ignored. Spawns saved earlier work without running the command
  again (UltiKits/UltiWorlds#142).
- 用 `/world setspawn` 在 X = 0 处保存的出生点不再被忽略，以前保存的无需重新设置（UltiKits/UltiWorlds#142）。
- Admin commands refused for lack of permission now say so and name the missing permission, instead of "You don't have
  permission to enter this world!" (UltiKits/UltiWorlds#143).
- 没有权限使用管理命令时，提示改为说明不能使用该命令并列出缺少的权限，不再提示“你没有权限进入此世界！”（UltiKits/UltiWorlds#143）。
- When `/world create` or the creation wizard fails, the console logs the reason (UltiKits/UltiWorlds#144).
- `/world create` 或创建向导失败时，控制台会记录原因（UltiKits/UltiWorlds#144）。
- Chat shows the `&` colour codes of a world's display name as colours, as the world list window does. The colours end with
  the name (UltiKits/UltiWorlds#145).
- 聊天中的世界显示名称会像世界列表窗口一样把 `&` 颜色代码显示为颜色，且颜色只作用于名称本身（UltiKits/UltiWorlds#145）。
- The error for a `shared_worlds` entry without a valid ID now also explains what to write for a new group
  (UltiKits/UltiWorlds#146).
- `shared_worlds` 条目缺少有效标识时，错误信息现在也说明新增的组应该怎么写（UltiKits/UltiWorlds#146）。
- Players who enter a world whose inventory switching is disabled are told that their inventory was not switched
  (UltiKits/UltiWorlds#147).
- 玩家进入已停用背包切换的世界时，会收到背包未切换的提示（UltiKits/UltiWorlds#147）。
- The wizard's seed prompt no longer suggests an empty answer, which chat does not send. Type `random` for a random seed
  (UltiKits/UltiWorlds#151).
- 创建向导的种子提示不再建议留空，因为聊天无法发送空消息；输入 `random` 使用随机种子（UltiKits/UltiWorlds#151）。

## [4.0.0] - 2026-12-24

### Upgrade notes

- Update UltiTools-API to 7.8.0 before replacing the module JAR.
- 请先把 UltiTools-API 更新到 7.8.0，再替换模块 JAR。
- If you use inventory isolation, first stop every server that shares its database and back up three things together: the
  database, the player data (`playerdata`) and `plugins/UltiTools/pluginConfig/UltiWorlds/config/worlds.yml`. Update all of
  those servers before anyone plays.
- 如果启用了背包隔离，请先停止共用其数据库的全部服务器，并同时备份三样东西：数据库、玩家数据（`playerdata`）和
  `plugins/UltiTools/pluginConfig/UltiWorlds/config/worlds.yml`。这些服务器全部更新后再开放游玩。
- **Once 4.0.0 has started with isolation on, changing only the JAR back to 3.0.0 is not safe.** Restore all three backups;
  inventory changes made since then are lost. With the new `worlds.yml`, 3.0.0 takes the first world of each group out of
  the group. It also cannot switch inventories that 4.0.0 saved with `separate_effects` on.
- **启用隔离的 4.0.0 启动过之后，不能只把 JAR 换回 3.0.0。** 请把上述三份备份一起还原，备份之后的背包变化会丢失。
  使用新的 `worlds.yml` 时，3.0.0 会把每组的第一个世界排除在该组之外；开启 `separate_effects` 后由 4.0.0 保存的背包，3.0.0 也无法切换。
- The first start with isolation on writes an ID before each entry of `shared_worlds`, for example
  `group_0=world,world_nether`, and sets `shared_world_ids_migrated: true`. Keep each ID with its group, give a new group
  an ID that was never used, and do not reset the flag. Entries without a valid, unique ID do not switch inventories.
- 首次启用隔离启动时，`shared_worlds` 的每一项前面会写入标识，例如 `group_0=world,world_nether`，并把
  `shared_world_ids_migrated` 设为 `true`。请让标识始终跟着原来的组，新增的组使用从未用过的标识，不要重置该开关。
  标识缺失、无效或重复的组不会切换背包。

### Changed

- **Requires UltiTools-API 7.8.0 or later** (`api-version: 780`, previously `710`). An older framework refuses to load
  this module. Upgrade the framework before replacing this module's JAR.
- **需要 UltiTools-API 7.8.0 或更高版本**（`api-version` 从 `710` 提高到 `780`）。更早的框架会拒绝加载本模块。请先升级框架，
  再替换本模块的 JAR。
- Reordering the groups in `shared_worlds` no longer gives players another group's inventory, because each group now has
  its own ID (UltiKits/UltiWorlds#94).
- 每个组现在有自己的标识，调整 `shared_worlds` 的顺序不再让玩家拿到另一组的背包（UltiKits/UltiWorlds#94）。
- A world whose name looks like a group ID, such as `group_0`, now has its own inventory. If it shared one with a group
  before, the group keeps the contents and the world starts empty (UltiKits/UltiWorlds#112).
- 名字与组标识相同的世界（例如 `group_0`）现在有独立的背包。如果以前与某个组共用，内容归该组，该世界从空背包开始
  （UltiKits/UltiWorlds#112）。
- The monster and animal settings of a world now cover every such creature, for example husks, cave spiders, donkeys and
  mooshrooms. Creatures from commands, plugins, spawn eggs and buckets are not affected (UltiKits/UltiWorlds#95).
- 世界的怪物和动物设置现在覆盖所有对应生物，例如尸壳、洞穴蜘蛛、驴和哞菇；由命令、插件、刷怪蛋和桶生成的不受影响
  （UltiKits/UltiWorlds#95）。
- UltiTools-API now refuses to write a YAML file when that would move a comment placed between list items. If
  `config/worlds.yml` has such a comment, the first isolation start cannot add the `group_N` IDs (switching stays off
  for the unconverted groups, with an error in the log), and `/world delete` can fail to remove the world's
  `load_worlds_on_start` entry. Move the comment above the list's key, then restart.
- UltiTools-API 现在会拒绝可能挪动列表项之间注释的 YAML 写入。如果 `config/worlds.yml` 有这种注释，首次启用背包隔离时无法写入
  `group_N` 标识（未转换的组不切换背包，日志会报错），`/world delete` 也可能无法移除 `load_worlds_on_start` 中的条目。
  请把注释移到列表键的上方，再重启。
- UltiTools-API 7.8.0 changes two storage defaults that affect isolated inventories. Both are set in
  `plugins/UltiTools/config.yml` and need a restart.
  - SQLite no longer syncs every commit to disk. A power loss or operating system crash can lose the last few commits,
    including an inventory just saved during a world change. Set `sqlite.synchronous: FULL` to sync every commit again.
  - MySQL reads now time out after 30 seconds instead of waiting without limit. If saving an inventory times out during
    a world change, the player keeps the items they carry and is told that the inventory was not switched. They should
    return to the previous world. For a slow database, raise `mysql.socketTimeout` (milliseconds; `0` means no limit).
- UltiTools-API 7.8.0 改了两个影响隔离背包的存储默认值。两项都在 `plugins/UltiTools/config.yml` 中设置，修改后需要重启。
  - SQLite 不再为每次提交同步写盘。断电或操作系统崩溃可能丢失最后几次提交，包括切换世界时刚保存的背包。
    设置 `sqlite.synchronous: FULL` 可恢复每次提交都同步写盘。
  - MySQL 读取现在 30 秒后超时，以前不限时。如果切换世界时保存背包超时，玩家会保留身上的物品，并收到背包未切换的提示，
    此时应返回原来的世界。数据库较慢时，可调大 `mysql.socketTimeout`（单位毫秒，`0` 表示不限时）。

### Fixed

- If an inventory cannot be saved or loaded during a world change, the player now keeps what they carry and is told.
  Before, items could be lost or another group's saved inventory overwritten
  (UltiKits/UltiWorlds#90, UltiKits/UltiWorlds#91).
- 切换世界时背包无法保存或读取，玩家现在会保留身上的物品并收到提示；此前可能丢失物品，或覆盖另一组的存档
  （UltiKits/UltiWorlds#90、UltiKits/UltiWorlds#91）。
- Moving a world to another group while a player is offline no longer overwrites that group's saved inventory
  (UltiKits/UltiWorlds#111).
- 玩家离线期间把世界移到另一组，不再覆盖该组的存档（UltiKits/UltiWorlds#111）。
- An error while reading a world's PvP setting no longer causes items to be saved to the wrong group
  (UltiKits/UltiWorlds#98).
- 读取世界的 PvP 设置出错时，不再导致物品存到错误的组（UltiKits/UltiWorlds#98）。
- With `separate_effects` on, potion effects keep their icon setting when players change groups (UltiKits/UltiWorlds#93).
- 开启 `separate_effects` 时，玩家换组后药水效果会保留图标设置（UltiKits/UltiWorlds#93）。
- Automatic unloading no longer unloads the default world, unloads an empty world at the first check that reaches
  `unload_after`, and starts counting again after any visit
  (UltiKits/UltiWorlds#92, UltiKits/UltiWorlds#96, UltiKits/UltiWorlds#100).
- 自动卸载不再卸载默认世界；空世界在达到 `unload_after` 后的第一次检查时卸载；有人来过就重新计时
  （UltiKits/UltiWorlds#92、UltiKits/UltiWorlds#96、UltiKits/UltiWorlds#100）。
- New Nether and End worlds show their own icon in the world list. Worlds already recorded keep theirs
  (UltiKits/UltiWorlds#84).
- 新的下界和末地世界在世界列表中显示对应的图标；已记录的世界保持原图标（UltiKits/UltiWorlds#84）。
- After `auto_unload.enabled` was turned off and on again with `/ul reload`, the first check could unload an empty world
  at once, because the time spent with the option off counted as empty time. The empty time now starts
  again if the option was off for at least one `auto_unload.check_interval`. (UltiKits/UltiWorlds#135)
- 用 `/ul reload` 关闭 `auto_unload.enabled` 再重新打开后，第一次检查就可能卸载空世界，因为关闭期间也算进了空置时间。
  现在只要关满一个 `auto_unload.check_interval`，空置时间就会重新计算。
- A first save that timed out but completed later could leave two rows for the same player and group. New rows now get an
  ID derived from the player and group, so the database refuses the second one. Existing rows keep their IDs and need no
  migration. Servers sharing a database get this protection once all of them run this version.
  (UltiKits/UltiWorlds#132)
- 首次保存超时、之后才写入完成时，同一玩家的同一组可能留下两行数据。现在新行的 ID 由玩家和组推出，数据库会拒绝第二行。
  已有的行保留原 ID，不需要迁移。共享数据库的服务器全部更新后，这项保护才完整。
- After a `separate_*` option was turned off and on again, players who had changed groups in between got a second copy of
  their items, and items saved for another group were overwritten. UltiWorlds now remembers, for each option, which group
  the contents a player carries belong to. On the next group change they are saved to that group. Changes made while the
  option was off count for that group too. If nobody can enter that group any more, they are saved as a recovery copy and
  the player and the console are given its key. (UltiKits/UltiWorlds#133)
- 关闭某个 `separate_*` 选项再重新打开后，期间换过组的玩家会多出一份物品，另一组的存档也会被覆盖。现在每个选项都会记住
  玩家身上的内容属于哪个组，下次换组时存回该组。选项关闭期间的变动也算在该组。
  如果那个组已经进不去，则存成恢复副本，并把恢复键告知玩家和控制台。

## [3.0.0] - 2026-12-07

- Migrates to UltiTools-API 7.1.0 (`api-version: 710`) on Paper 26.3 and Java 25. Copy custom `lang/` values to
  `plugins/UltiTools/pluginConfig/UltiWorlds/messages/<locale>.yml` using the [MiniMessage migration table](docs/migration-6x-to-7x.md).
  / 迁移到 UltiTools-API 7.1.0，需要 Paper 26.3 和 Java 25；按文案对照表手动迁移旧 `lang/` 的自定义值。
- `/world delete` and the GUI confirmation now save and unload the world, remove its startup entry and settings, and report Paper's actual save path. The location record is retained so `/world load <name>` can reopen the same save after checking its UUID and environment. They never delete save files: Paper has no world-deletion API and recursive deletion cannot be undone. Stop the server and back up before manually removing the reported directory. The command, permission, confirmation rules and protected-world checks are unchanged.
  / `/world delete` 和 GUI 确认改为保存并卸载、仅移除启动加载项和设置，并报告 Paper 的实际存档路径。保留位置记录，便于 `/world load <名称>` 在核对 UUID 和环境后重新加载。Paper 没有删除世界的 API，递归删除不可撤回，因此不删除存档。如需彻底删除，请停服备份后手动删除报告的目录。命令、权限、确认流程和世界保护规则不变。
- `/world create` and `/world delete` do not implicitly import an old-layout save.
  / `/world create` 和 `/world delete` 都不会顺带导入旧存档。
- When the recorded directory is verifiably absent, `/world load` now explains that the save is gone and suggests `/world create`. Successful same-name creation replaces the stale record with the new UUID. A mismatched UUID or redirected path is still refused. If `/world create` opens a verified existing save, it reports that seed and world type options did not take effect.
  / 只有确认记录指向的目录已不在，`/world load` 才会提示用 `/world create` 新建；同名新建成功后以新 UUID 覆盖过期记录。UUID 不符或路径被重定向时仍会拒绝。`/world create` 若打开可验证的现有存档，会提示种子和世界类型参数未生效。
- When `/world wizard` opens a verified existing save, it reports that seed, world type and structure generation options did not take effect. It still teleports the player into the world as before.
  / `/world wizard` 打开可验证的现有存档时，会提示种子、世界类型和结构生成参数未生效，并照常将玩家传送进去。
- `load_worlds_on_start` and `/world load` can ask Paper 26.3 to import an unrecorded 6.x sibling save with a valid `uid.dat`, an unambiguous environment and no same-name dimension. UltiWorlds records it only after checking the UUID and Paper's reported destination. The [migration guide](docs/migration-6x-to-7x.md#legacy-world-saves) describes the checks.
  / `load_worlds_on_start` 和 `/world load` 可加载符合条件的 6.x 同级存档。Paper 迁移，UltiWorlds 核对 UUID 和目标目录后才记录。删除不能触发导入。
- Use a real server path: storage identity checks for create, load and import still reject redirected paths.
  / 请使用真实服务器路径：创建、加载和导入的存档身份检查仍拒绝重定向的路径。
- Back up isolated inventory data before upgrading: 6.x cannot read items newly saved by 7.x.
  / 升级前备份隔离背包数据：6.x 无法读回 7.x 新写入的物品数据。
- From the console, named player-only commands such as `world list` now return `Unknown command, please enter /world help for help` followed by delete-only help, instead of the old in-game-only reply. Bare `world` and local-console delete confirmation are unchanged.
  / 控制台执行 `world list` 等玩家专用子命令时，新框架返回「未知命令」并附上仅含删除用法的帮助，不再提示「仅游戏内执行」；裸 `world` 和本机控制台的删除确认不变。
- In the world list and delete confirmation menu, a second left click on the same icon within 250 ms is ignored. Double-click events on menu icons do not trigger an action. Players can still move items within their own inventory below the menu; that does not confirm a deletion.
  / 世界列表和删除确认菜单中，250 毫秒内再次左键点击同一图标不会执行；菜单图标上的双击事件也不会执行。玩家仍可整理下方背包中的物品，不会因此确认删除。

## [2.0.0] - 2026-10-21

### Added

- On startup, and again on every `/ul reload`, this module now checks your own `config/worlds.yml`
  for the eight keys this version no longer reads (the entries under Removed) and logs one warning per
  leftover, naming the module, the file and the key, and saying where the text comes from. Deleting
  a key from the module stops a *fresh* file being written with it but does nothing to the file you
  already have, so without this warning an edited value would go on meaning nothing, silently. Delete
  the keys from the file to silence it (part of UltiKits/UltiWorlds#38).
- 本模块现在会在启动时、以及每次 `/ul reload` 时检查你自己的 `config/worlds.yml` 中是否仍存在本版本不再读取的
  八个配置键（见下方 Removed 中的条目），并为每个残留键各记一条警告，点明模块、文件与键名，并说明文本来自哪里。
  从模块中删除一个键，只会让**新生成**的文件里不再有它，对你已有的文件没有任何影响，因此若没有这条警告，被改过的值
  会继续悄无声息地不起作用。把这些键从文件中删除即可不再提示（UltiKits/UltiWorlds#38 的一部分）。

### Changed

- **Requires UltiTools 6.3.0.** `plugin.yml` raises `api-version` from `620` in released 1.0.0 to `630`.
  UltiTools 6.2.x refuses to load this module because of that `api-version`.
  Upgrade UltiTools to 6.3.0 or later before replacing this module's JAR.
- **需要 UltiTools 6.3.0。** `plugin.yml` 的 `api-version` 从已发布的 1.0.0 中的 `620` 提升到 `630`。
  UltiTools 6.2.x 会因该 `api-version` 拒绝加载本模块。
  请先将 UltiTools 升级至 6.3.0 或更高版本，再替换本模块的 JAR。

- The empty-world check now runs on the framework's own config-bound scheduling, bound to
  `auto_unload.check_interval` (UltiTools 6.3.0, UltiKits/UltiTools-Reborn#531), instead of a one-second tick
  inside this module. The first check comes one interval after the module loads. `/ul reload` applies a changed
  value keeping the check's place in its cycle; a value outside 1 to 107374182 seconds refuses the module at
  start, and at `/ul reload` is not applied: the running interval is kept, a warning names the key, and the
  reload is reported as partial. **The minimum drops from 10 seconds to 1 second**; at least 10 seconds is
  recommended. Your `config/worlds.yml` is not rewritten; only a newly written file, or a key the framework newly inserts,
  carries the new comment.
- 空世界检查现在由框架自身的配置绑定调度执行，绑定到 `auto_unload.check_interval`（UltiTools 6.3.0，
  UltiKits/UltiTools-Reborn#531），不再使用模块内部的每秒计数。首次检查在模块加载一个间隔之后进行。`/ul reload`
  会应用修改后的值，并保持检查在其周期中的位置；超出 1 到 107374182 秒的值会在启动时令模块被拒绝加载，在 `/ul reload`
  时不会生效：保留正在运行的间隔，一条警告点明该键，且重载被报告为部分完成。**最小值从 10 秒降为 1 秒**；建议至少 10 秒。
  不会改写你的 `config/worlds.yml`；只有新生成的文件、或由框架新插入的键，才带有新的注释。

- `plugin.yml` now declares `identify-string: ultiworlds`, the identifier the UltiKits catalogue lists this
  module under. With it the framework's update check at start and `/upm update` include this module; without
  it they skipped it. A module jar published before this change carries no identifier and cannot be an update
  source for this version.
- `plugin.yml` 现声明 `identify-string: ultiworlds`，即 UltiKits 模块目录中本模块的标识。有了它，框架启动时的更新检查与
  `/upm update` 会包含本模块；此前会跳过它。此前发布、不带该标识的模块 jar 不能作为本版本的更新来源。

- `/world delete <name>` now asks before it deletes. After the checks it always made (permission,
  a world by that name exists, not the default world, not in `protected_worlds`), it opens a
  confirmation window titled "Confirm Delete: <name>" instead of deleting on the spot; the world is
  deleted only when you click the window's green `OK` button. The red `Cancel` button, or closing
  the window any other way, deletes nothing. Clicking `OK` checks the permission, the default world
  and `protected_worlds` again, because they can change while the window is open, and a window
  deletes at most once, never after it has been closed, and only for a click on its own `OK` button
  (not for a click at the same slot in your own inventory). The window is valid for 30 seconds, the
  same limit and clock as the console's confirmation: `OK` after that deletes nothing and asks you
  to run the command again. If this module deletes that world for another request while your window
  is open -- or starts to and fails part-way -- your `OK` deletes nothing either. The chat lines change with it: the old "Deleting world <name>, please
  wait..." / "World <name> has been deleted!" / "Failed to delete the world!" lines
  (`world.delete.deleting`, `world.delete.success`, `world.delete.failed`) are no longer sent to a
  player; the window sends "World <name> has been deleted" or "Failed to delete world <name>"
  (`command.delete.success`, `command.delete.failed`), and "Delete operation cancelled"
  (`command.delete.cancelled`) for `Cancel`. If you customised those three old lines for players, carry
  your text over to the new keys in a custom language file, not in the official `lang/*.yml`: copy the
  official file in the same `lang/` folder to a name that starts with its language code and a hyphen
  (for example `lang/en-myserver.yml`) and set `language: en-myserver` in `plugins/UltiTools/config.yml`.
  An earlier edit made in an official file is not kept: the first start after the upgrade restores the
  file and keeps your previous file as `.bak`, where your old text is (UltiKits/UltiTools-Reborn#616). The
  old lines are now the console's (next entry) (UltiKits/UltiWorlds#19).
- **The server console can now delete a world, behind a typed confirmation.** Until now the whole
  `/world` command was player-only, so the console could not run `/world delete` at all. It now
  can, and it never deletes on the first request: `/world delete <name>` from the console makes the
  same checks as for a player (a world by that name exists, it is not the default world, it is not
  in `protected_worlds`), deletes nothing, and asks you to run the same command again within 30
  seconds. Only that repeat -- same world name, spelled and cased exactly the same, within 30
  seconds -- deletes, and it makes every check again first; it then prints "Deleting world <name>,
  please wait..." followed by "World <name> has been deleted!" or "Failed to delete the world!". A
  repeat after 30 seconds deletes nothing and starts a new 30-second wait; a repeat made after this
  module has deleted (or started deleting) a world by that name for another request deletes nothing, says so, and counts
  as a new request; a check that refuses the
  request or the repeat cancels the pending request; each request allows one deletion. A pending
  request lives in memory only and is lost on restart, and the 30 seconds are measured on a clock
  that changes to the system time do not affect. Command blocks and other non-player,
  non-console senders are refused, and so is RCON (the remote console protocol used by tools such
  as `mcrcon` and many chat bridges): it cannot delete a world. Every other `/world` subcommand stays player-only, as before;
  `/world help` from the console now lists only `/world delete` (UltiKits/UltiWorlds#19).
- **Every command that runs as the server console counts as the console**, and they all share one
  identity: each reports the name `CONSOLE`, so there is one pending confirmation per world name
  for all of them together, and any one of them confirms a request made by any other. That
  includes UltiPanel remote commands, post-teleport commands added with `/world postcmd add`, and
  console commands run by other modules or plugins (for example scheduled commands, menu actions,
  kit commands and mail commands).
  - **UltiPanel.** A panel user can delete a world by sending `world delete <name>` twice within 30
    seconds. When the server accepts the command dispatch, `command_result`'s `data.output` reads
    "Command dispatched to the server console. Its output appears in the server log stream."
    This acknowledges dispatch, not deletion: the command runs as the server console, and its prompt,
    outcome and any refusal go to the server log, not to `data.output`. Read those lines in the
    server log (or in the panel's log view, if log streaming is on).
  - **Post-teleport commands.** A `world delete <name>` stored as a post-teleport command runs every
    time any player teleports into that world with `/world tp` or the world list. Any two such
    teleports within 30 seconds, by the same player or by different players, delete the named world;
    so do one such teleport plus the same command from the console, the panel or any other
    console-run command within 30 seconds. Stored as `world delete {world}`, it targets whichever
    world is teleported into. The prompt goes to the console, so the teleporting players are never
    told. Do not add one. Adding post-teleport commands requires `ultiworlds.admin.settings`, so that
    permission is in effect enough to delete any unprotected world (UltiKits/UltiWorlds#19).
- **Known limitation.** A delete confirmation, from a player or from the console, does not try to
  recognise "the same world": it is bound to its 30 seconds and to this module's own deletions. A
  world deleted by another plugin or by hand, and created again under the same name within those 30
  seconds, is deleted by a confirmation given for the one before it (UltiKits/UltiWorlds#19).
- `/world delete <名称>` 现在会在删除前先询问。它在原有检查（权限、该名称的世界存在、不是默认世界、
  不在 `protected_worlds` 中）之后，不再立即删除，而是打开标题为"Confirm Delete: <名称>"的确认窗口；
  只有点击窗口中绿色的 `OK` 按钮才会删除世界。点击红色的 `Cancel` 按钮，或以其他任何方式关闭窗口，都
  不会删除任何内容。点击 `OK` 时会再次检查权限、默认世界与 `protected_worlds`，因为窗口打开期间它们可能
  发生变化；并且一个窗口最多只执行一次删除，关闭后不再执行，且只响应窗口自身 `OK` 按钮的点击（不会响应在
  自己背包同一格位的点击）。窗口有效期为 30 秒，与控制台确认使用相同的时限和时钟：超过后点击 `OK` 不会删除
  任何内容，并提示重新执行命令。若窗口打开期间本模块因另一个请求删除了该世界（或开始删除但中途失败），你的 `OK` 同样不会删除任何内容。
  聊天提示也随之改变：原来的"正在删除世界……"、"世界已删除"、
  "删除世界失败"三行（`world.delete.deleting`、`world.delete.success`、`world.delete.failed`）不再发送给玩家；
  改由窗口发送"世界 <名称> 已删除"或"删除世界 <名称> 失败"（`command.delete.success`、
  `command.delete.failed`），点击 `Cancel` 时发送"已取消删除操作"（`command.delete.cancelled`）。如果你为玩家
  自定义过旧的三行文本，请把文本迁移到自定义语言文件的新键上，而不是官方的 `lang/*.yml`：在同一 `lang/` 目录中把
  官方文件复制为以其语言代码加连字符开头的文件（例如 `lang/zh-myserver.yml`），并在 `plugins/UltiTools/config.yml`
  中设置 `language: zh-myserver`。在官方文件中做过的修改不会保留：升级后的首次启动会恢复该文件，并把原文件保留为
  `.bak`，你原来的文本就在其中（UltiKits/UltiTools-Reborn#616）。旧的三行现在由控制台使用（见下一条）
  （UltiKits/UltiWorlds#19）。
- **服务器控制台现在可以删除世界，但需要打字确认。** 此前整个 `/world` 命令仅限玩家使用，控制台完全无法
  执行 `/world delete`。现在可以执行，但第一次请求绝不会删除：控制台执行 `/world delete <名称>` 时会做与
  玩家相同的检查（存在该名称的世界、不是默认世界、不在 `protected_worlds` 中），不删除任何内容，并提示在
  30 秒内再次执行同一条命令。只有这次重复——世界名称的拼写和大小写完全相同、且在 30 秒内——才会删除，并且
  删除前会再次完成全部检查；随后输出"正在删除世界……"，再输出"世界已删除"或"删除世界失败"。超过 30 秒的
  重复不会删除任何内容，而是重新开始 30 秒等待；若在请求之后本模块因另一个请求删除（或开始删除）了该名称的世界，重复不会删除
  任何内容，会给出提示，并视为新的请求；请求或重复被任一检查拒绝时，待确认的请求随之取消；每个
  请求只允许一次删除。待确认的请求只保存在内存中，重启后即失效；这 30 秒按不受系统时间调整影响的时钟计算。命令方块等既非玩家也非控制台的发送者会被
  拒绝，RCON（`mcrcon` 及许多聊天桥接工具使用的远程控制台协议）同样被拒绝：它不能删除世界。其余所有 `/world` 子命令与以前一样仅限玩家；控制台执行 `/world help` 时现在只列出
  `/world delete`（UltiKits/UltiWorlds#19）。
- **所有以服务器控制台身份执行的命令都算作控制台**，并且它们共用同一个身份：都报告名称 `CONSOLE`，因此对每个
  世界名称，它们合起来只有一个待确认请求，其中任何一个都能确认由另一个发起的请求。这包括 UltiPanel 远程命令、
  用 `/world postcmd add` 添加的传送后命令，以及其他模块或插件以控制台身份执行的命令（例如定时命令、菜单
  动作、礼包命令、邮件命令）。
  - **UltiPanel。** 面板用户在 30 秒内发送两次 `world delete <名称>` 即可删除世界。服务器接受命令分派时，
    `command_result` 的 `data.output` 为
    "Command dispatched to the server console. Its output appears in the server log stream."
    这只确认命令已分派，不代表删除成功：命令以服务器控制台身份执行，确认提示、执行结果与拒绝原因写入服务器日志，
    不会写入 `data.output`。请查看服务器日志中的这些行（若开启了日志流，也可在面板的日志视图中查看）。
  - **传送后命令。** 作为传送后命令保存的 `world delete <名称>`，会在任何玩家通过 `/world tp` 或世界列表传送
    进该世界时执行。30 秒内任意两次这样的传送（同一玩家或不同玩家）都会删除该世界；30 秒内一次这样的传送加上
    来自控制台、面板或任何其他控制台命令的同一条命令，同样会删除。若保存为 `world delete {world}`，它会作用于
    被传送进入的那个世界。确认提示发给控制台，传送的玩家不会得到任何提示。请不要添加这样的命令。添加传送后
    命令需要 `ultiworlds.admin.settings` 权限，因此该权限实际上足以删除任何未受保护的世界
    （UltiKits/UltiWorlds#19）。
- **已知限制。** 删除确认（无论来自玩家还是控制台）不会尝试识别"是否还是同一个世界"：它只受 30 秒时限和本模块
  自身删除操作的约束。若某个世界在这 30 秒内被其他插件或手工删除、又以同名重新创建，为原世界给出的确认会删除
  新创建的世界（UltiKits/UltiWorlds#19）。

### Fixed

- **World settings on servers that share one database.** A world setting changed on one server is no longer
  undone by the next settings command on another server that shares the database. Each server kept every
  world's settings row in memory from its first read and wrote that whole copy back on every change, so a
  change made elsewhere in the meantime -- `/world set`, `protect`, `unprotect`, `block`, `unblock`,
  `difficulty`, `postcmd add`/`clear` or `setspawn`, on any setting of that world -- was reverted. Every change
  now reads the world's row from the database, changes only what the command sets, and writes it only if the
  row still holds what was read; if another server wrote the row in between, the change is read again and
  re-applied, up to three times, after which the console logs "Failed to update world settings" and the change
  is kept in this server's memory only, as after any failed write, until this server's next successful change to
  that world or a restart. A change made on another server reaches this server's own checks (the module's PvP
  damage check, protection, access, the world list) when this server next changes any setting of that world, or
  after a restart; the world's own PvP flag follows when a player changes into that world, and a difficulty
  change reaches this server's world only after a restart. One narrow limit is documented in `FEATURES.md`
  (`ultiworlds.settings.shared-db-external-change-kept`) (UltiKits/UltiWorlds#55).
- **共享同一数据库的多台服务器上的世界设置。** 在一台服务器上修改的世界设置，不会再被共享该数据库的另一台服务器的下一条设置命令撤销。
  此前每台服务器从首次读取起就把每个世界的设置记录保存在内存里，每次修改都把整份副本写回，因此期间在别处做的修改——
  `/world set`、`protect`、`unprotect`、`block`、`unblock`、`difficulty`、`postcmd add`/`clear` 或 `setspawn`，
  涉及该世界的任一设置——都会被还原。现在每次修改都会从数据库重新读取该世界的记录，只改动命令所设置的内容，并且仅当记录仍是读取时的
  内容时才写入；若另一台服务器在此期间写过该记录，则重新读取并重新应用这次修改，最多三次，之后控制台记录“更新世界设置失败”，
  这次修改只保留在本服务器内存中，与任何写入失败时相同，直到本服务器下次成功修改该世界或重启为止。另一台服务器做的修改，会在本服务器下次修改该世界的任一设置时、或重启后，
  进入本服务器自身的检查（模块的 PvP 伤害检查、保护、进入权限、世界列表）；世界本身的 PvP 开关要等玩家切换进该世界时才跟上，
  难度修改要到重启后才作用到本服务器的世界。一项范围很窄的限制记录在 `FEATURES.md`
  （`ultiworlds.settings.shared-db-external-change-kept`）（UltiKits/UltiWorlds#55）。
- `/world delete` typed in another letter case than the world's name now deletes the world's own folder.
  The world was found ignoring case and unloaded, but the folder was looked up under the typed text; on a
  case-sensitive filesystem (Linux) that folder does not exist, so nothing was removed and the deletion
  was reported as done, leaving the world on disk (UltiKits/UltiWorlds#52).
- 以与世界名不同的大小写输入的 `/world delete` 现在会删除该世界自己的文件夹。此前世界按不区分大小写找到并被卸载，
  文件夹却按输入的文字去找；在区分大小写的文件系统（Linux）上该文件夹并不存在，所以什么也没删除，却报告已删除，
  世界仍留在磁盘上（UltiKits/UltiWorlds#52）。

- A world-settings change whose stored row no longer exists is now logged on the console as failed
  ("Failed to update world settings"); before, it passed as saved without a trace. This can happen when
  two servers share one database and one deletes a world's row while the other still has it in memory,
  or when someone deletes the row by hand: the command answered success and the setting was gone after
  the next restart. The command's own reply is unchanged; only the console line is new. Needs
  UltiTools-API 6.3.0 (UltiKits/UltiWorlds#51, UltiKits/UltiTools-Reborn#558).
- 世界设置的改动若发现其对应的已存记录已不存在，现在会在控制台记录为失败（“更新世界设置失败”）；此前它会不留痕迹地被当作已保存。
  两台服务器共用一个数据库、其中一台删除了某世界的记录而另一台内存里仍有它时，或有人手动删除该记录时都会这样：命令回复成功，
  下次重启后设置却没了。命令本身的回复不变，只多了这条控制台输出。需要 UltiTools-API 6.3.0
  （UltiKits/UltiWorlds#51，UltiKits/UltiTools-Reborn#558）。

- Clicking a world in the world list now teleports you one tick after the click, not inside it. The
  teleport runs the world's post-teleport commands, and since UltiTools 6.3.0 a command of an
  UltiTools module runs the moment it is dispatched; one that opens another module's window (a menu,
  say) would otherwise try to open it inside the click event, which Paper refuses. A player who
  leaves in that tick is not teleported. `/world tp` typed as a command is unchanged
  (UltiKits/UltiWorlds#50).
- 在世界列表中点击一个世界后，现在会在点击的下一个 tick 传送，而不是在点击事件之内。传送会运行该世界的传送后命令，
  而自 UltiTools 6.3.0 起，UltiTools 模块的命令在被分派的那一刻就运行；若某条命令会打开另一个模块的界面（例如菜单），
  就会在点击事件之内尝试打开，而 Paper 不允许这样做。在那一个 tick 内离线的玩家不会被传送。作为命令输入的 `/world tp` 不变
  （UltiKits/UltiWorlds#50）。

- A world-inventory save whose stored row no longer exists is now reported as failed on every storage
  type, in the same console line a failed write always produced ("Failed to save inventory for
  <player>"). Before, only the JSON storage reported it; on SQLite and MySQL the save wrote nothing
  and passed as saved. Needs UltiTools-API 6.3.0 (UltiKits/UltiWorlds#49, UltiKits/UltiTools-Reborn#558).
- 世界背包的保存若发现其对应的已存记录已不存在，现在在所有存储类型上都会报告失败，沿用保存失败时一贯的那一行控制台输出
  （“保存 <玩家> 的背包失败”）。此前只有 JSON 存储会报告；SQLite 和 MySQL 上这次保存什么也没写，却被当作已保存。
  需要 UltiTools-API 6.3.0（UltiKits/UltiWorlds#49，UltiKits/UltiTools-Reborn#558）。

- `/world list` no longer lists a world you marked hidden (`/world set <world> hidden true`). The world
  list window already left it out; the text list showed it anyway, and counted it in the total
  (UltiKits/UltiWorlds#48).
- `/world list` 不再列出被你标记为隐藏的世界（`/world set <世界> hidden true`）。世界列表界面本来就不显示它，
  文字列表却照样列出并计入总数（UltiKits/UltiWorlds#48）。

- Every `/world` command now reads and writes a world's settings under the world's own name, however
  you type it. `/world set MYWORLD pvp false` found `myworld` (the server ignores case) but stored the
  change in a new settings row named `MYWORLD` that nothing reads, so the change applied once and was
  undone the next time a player entered the world, while the command reported success. `set`,
  `protect`, `unprotect`, `block`, `unblock`, `difficulty`, `postcmd`, `tp` (and a click in the world
  list) and `delete` all use the world's own name now; `/world tp` also no longer opens a blocked or
  locked world typed in another case. Rows already stored under another spelling are not merged:
  at start-up each one that matches a loaded world only when case is ignored is listed in one warning,
  naming the row and the world, and is otherwise left alone; the warning says that on MySQL, whose default
  collation ignores case, a lookup may still reach such a row (UltiKits/UltiWorlds#46).
- 现在每条 `/world` 命令都按世界自己的名字读写该世界的设置，不论你怎么输入。此前 `/world set MYWORLD pvp false`
  能找到 `myworld`（服务器不区分大小写），却把改动存进一行名为 `MYWORLD`、无人读取的新设置里，于是改动只生效一次，
  下次有玩家进入该世界时就被撤销，而命令却报告成功。`set`、`protect`、`unprotect`、`block`、`unblock`、`difficulty`、
  `postcmd`、`tp`（以及世界列表中的点击）和 `delete` 现在都使用世界自己的名字；`/world tp` 也不再让以其他大小写输入的
  被封锁或被锁定的世界放行。已按其他写法保存的旧行不会被合并：启动时，只有忽略大小写才与某个已加载世界同名的每一行，
  会各用一条警告列出，点明该行与该世界，其余保持原样；警告中说明，在默认排序规则忽略大小写的 MySQL 上，查找仍可能读到这样的行
  （UltiKits/UltiWorlds#46）。

- A value UltiWorlds cannot use is now named instead of being passed over silently: a
  `default_world` that is no loaded world is reported at start and on `/ul reload`, with the world
  players are sent to instead (the server's first world); a `load_worlds_on_start` entry that cannot
  be loaded is reported at start; and `/world set <world> icon <item>` refuses a name that is no
  item, where it stored it and showed the default icon.
- UltiWorlds 无法使用的值现在会被点名，而不是被悄悄忽略：不是已加载世界的 `default_world` 会在启动和 `/ul reload` 时提示，
  并说明玩家实际会被送往的世界（服务器的第一个世界）；无法加载的 `load_worlds_on_start` 条目会在启动时提示；
  `/world set <世界> icon <物品>` 会拒绝不是物品的名字，此前它会被保存并显示为默认图标。

- `auto_unload.check_interval` now decides how often empty worlds are checked, in seconds; a value
  changed with `/ul reload` applies at that reload (see the UltiTools 6.3.0 entry above). The check ran every
  60 seconds whatever the key said (UltiKits/UltiWorlds#38).
- `auto_unload.check_interval` 现在决定检查无人世界的间隔（秒）；用 `/ul reload` 修改后在该次重载时生效（见上方 UltiTools 6.3.0
  条目）。此前无论该键为何值，都每 60 秒检查一次（UltiKits/UltiWorlds#38）。

- `world_isolation.shared_worlds` now matches world names ignoring case, as the server does. An
  entry typed in another case than the world's name (`MyWorld` for `myworld`) matched nothing, so
  each world became its own group and walking through a portal between them emptied the player's
  inventory. A world listed twice, in any case, is reported at start and stays in the group of its
  first entry (UltiKits/UltiWorlds#34).
- `world_isolation.shared_worlds` 现在与服务器一样按不区分大小写的方式匹配世界名。此前大小写与世界名不同的条目（例如用
  `MyWorld` 指 `myworld`）匹配不到任何世界，于是每个世界各自成组，玩家在它们之间穿过传送门时背包会被清空。
  同一个世界（不论大小写）被列出两次时，会在启动时提示，并保留在第一次出现的组中（UltiKits/UltiWorlds#34）。

- Console and chat lines show a path, a world name or text you typed exactly as it is. A value that
  contained a later placeholder of its line, such as `{KEY}` in the configuration file's path, or
  `{WORLD}` in a description set with `/world set`, was rewritten by it. This covers the removed-key
  warning, the world-environment and invalid-difficulty warnings, the `/world list` lines and the
  `/world set` confirmation (UltiKits/UltiWorlds#43).
- 控制台与聊天中的行现在按原样显示路径、世界名或你输入的文字。此前若值中含有该行随后的占位符（例如配置文件路径中的
  `{KEY}`，或用 `/world set` 设置的描述中的 `{WORLD}`），会被其改写。涉及已移除配置键的警告、世界环境与无效难度的警告、
  `/world list` 的各行以及 `/world set` 的确认消息（UltiKits/UltiWorlds#43）。

- `/world info` shows every setting a world stores: its difficulty and all twelve flags by name
  (PvP, monsters, animals, weather, the four protections, hidden, locked, blocked and auto-unload).
  It showed four, one of them a single "protection" line for all four protections. `/world info
  <world>` shows a named world. `/world set` now also accepts `autoUnload`, `protectBreak`,
  `protectPlace`, `protectInteract` and `protectExplosion`, which had no command to change them
  (UltiKits/UltiWorlds#17).
- `/world info` 现在显示世界保存的全部设置：难度，以及按名称列出的全部十二个开关（PvP、怪物、动物、天气、四项保护、隐藏、
  锁定、禁止进入和自动卸载）。此前只显示四项，其中一项是把四种保护合并成的一行。`/world info <世界>` 可查看指定世界。
  `/world set` 现在还接受 `autoUnload`、`protectBreak`、`protectPlace`、`protectInteract` 与 `protectExplosion`，
  此前没有任何命令能修改它们（UltiKits/UltiWorlds#17）。

- A world description with several lines shows every line in the world list's icon. The whole
  description was one lore line, and the client shows nothing after a line break inside one, so
  only the first line appeared. A Windows line break (`\r\n`) now splits the same way in the list
  and in the lines shown on teleport (UltiKits/UltiWorlds#26).
- 多行的世界描述现在会在世界列表图标中显示每一行。此前整段描述是一行 lore，而客户端不显示一行 lore 中换行之后的内容，
  因此只显示了第一行。Windows 换行（`\r\n`）现在在列表和传送时显示的描述中按同样方式拆分（UltiKits/UltiWorlds#26）。

- A player who hits another player in a world with PvP off is now told "PVP is disabled in this
  world!". The hit was stopped, but the line never arrived: the server stops such a hit before the
  module's damage handler runs, so the line is now sent on the attack attempt (UltiKits/UltiWorlds#23).
- 在关闭 PvP 的世界中攻击其他玩家时，攻击者现在会收到“此世界已禁用 PVP”的提示。此前攻击会被阻止，但提示从未送达：
  服务器会在模块的伤害处理之前拦下这次攻击，因此提示现在改为在攻击发起时发送（UltiKits/UltiWorlds#23）。

- A world with weather disabled (`/world set <world> weather false`) now also keeps thunder from
  starting. Rain was blocked, but thunder is a separate state, so a world could still turn
  thundering (UltiKits/UltiWorlds#24).
- 关闭天气的世界（`/world set <世界> weather false`）现在也会阻止雷暴开始。此前只阻止了下雨，而雷暴是独立的状态，
  因此世界仍可能进入雷暴（UltiKits/UltiWorlds#24）。

- `language: zh` now applies to this module's console lines that were fixed English text: the
  lines about a world's environment when it is loaded, the refusal to delete a protected world, the
  symbolic-link and incomplete-deletion lines of `/world delete`, the empty-world auto-unload line,
  an invalid stored difficulty, and a failed save of world settings or of a player's inventory.
  Their English wording is unchanged. The `/world` command's description (shown by `/help`) now
  follows `language` too; it was fixed Chinese text.
- `/world help` now shows an admin the `/world unprotect` and `/world unblock` lines. Both commands
  worked, and the language files carried their help text, but the help never printed it.
- `language: zh` 现在也对本模块原先写死为英文的控制台日志生效：加载世界时关于其环境的日志、拒绝删除受保护世界的日志、
  `/world delete` 遇到符号链接与未能完整删除时的日志、空世界自动卸载日志、已存储的无效难度，以及保存世界设置或玩家背包
  失败的日志。它们的英文措辞不变。`/world` 命令的描述（由 `/help` 显示）现在也跟随 `language`；原先是写死的中文。
- `/world help` 现在会向管理员显示 `/world unprotect` 与 `/world unblock` 两行。这两个命令本来就能用，语言文件里
  也有它们的帮助文本，但帮助从未打印过。

- `/world load` now brings a NETHER or THE_END world back as itself instead of as an overworld.
  Reloading such a world previously reported success while rebinding it to the `NORMAL`
  environment, so overworld terrain generated over the stored world. The environment is read from
  the dimension folder the server writes inside the world folder, and it is read again every time
  the command runs -- so it survives a restart, and it describes the folder as it is now rather
  than as it was earlier in the session. That is what makes the `move X out ->` column below
  something you can act on without restarting the server (UltiKits/UltiWorlds#22).
- `/world load` 现在会把下界或末地世界按其原本维度载入，而不再变为主世界。此前重新载入这类世界会提示成功，
  却把世界改绑到 `NORMAL` 维度，导致主世界地形覆盖原有世界。维度读取自服务器写入世界文件夹中的维度目录，
  且每次执行该命令时都会重新读取——因此重启后同样有效，并且反映文件夹当前的状态，而不是本次会话中较早时
  的状态。这也是下方 `move X out ->` 一列无需重启服务器即可生效的原因（UltiKits/UltiWorlds#22）。
- `/world load` now works out a world's environment when it has to, refuses to work it out when
  the world folder is ambiguous, and says in the console which of those happened and what it saw.
  The console line reports what was found; it never tells you what to do, because the module has
  just said it cannot read the folder. The shapes below are listed in the order the module tries
  them, and the first one that matches decides — so a folder answering to more than one description,
  both dimension directories and no `region`, say, is the earlier shape:
  - **shape 1 — a dimension entry that is a link leading nowhere** — an unmounted volume or a moved
    directory. Nothing is applied. Restore what the link points at, or replace the link with a real
    directory.
  - **shape 2 — no dimension entry at all** — the ordinary overworld case. Nothing is worked out,
    nothing is logged, and nothing changes from previous versions.
  - **shape 3 — a dimension entry that is a symbolic link** — the module does not follow links when
    reading a world folder, so it did not read what the link points at. Nothing is applied. Because
    the order above reaches this before the two shapes under it, moving other directories out cannot
    help while the link is still a link; replace it with a real directory and the folder is read as
    whichever shape it then matches.
  - **shape 4 — both `DIM-1` and `DIM1` at the top level** — a single-player save or a downloaded
    map, where all three dimensions share one folder. Nothing is applied. Moving the dimension
    directory you do not want out leaves you in shape 5 if the folder also has a top-level `region`
    directory, as a single-player save does, and in shape 6 if it does not.
  - **shape 5 — a dimension directory AND a top-level `region` directory** — two worlds' terrain in
    one folder, which is what `UltiKits/UltiWorlds#22` produced. Nothing is applied. Whichever
    directory you move out, **move** it and do not delete it: players may have built in either one.
  - **shape 6 — a dimension directory and no top-level `region`** — an ordinary nether (or end)
    world, and the one shape where an environment is applied.

  The outcomes are the table below rather than prose, because a test reads this table and fails if
  it and the code ever disagree. `folder holds` lists the world folder's top-level entries,
  `(link)` marking a symbolic link to a directory and `(dangling)` one whose target is missing;
  `applied` is the environment the server is given, `none` meaning the module supplies none and the
  server uses its own default; `move X out ->` is what you get after moving that entry to a path
  outside the world folder.

  | folder holds | applied | move X out -> |
  |---|---|---|
  | `DIM-1` | NETHER | `DIM-1` -> none |
  | `DIM1` | THE_END | `DIM1` -> none |
  | `DIM-1`, `region` | none | `region` -> NETHER; `DIM-1` -> none |
  | `DIM1`, `region` | none | `region` -> THE_END; `DIM1` -> none |
  | `DIM-1`, `DIM1`, `region` | none | `DIM1` -> none; `DIM-1` -> none |
  | `DIM-1`, `DIM1` | none | `DIM1` -> NETHER; `DIM-1` -> THE_END |
  | `DIM-1(link)`, `region` | none | `region` -> none |
  | `DIM-1(dangling)` | none | `DIM-1` -> none |
  | `region` | none | |

  (UltiKits/UltiWorlds#22)
- `/world load` 在需要时推断世界维度；当世界文件夹自相矛盾时则拒绝推断，并在控制台说明发生了哪一种
  情况、以及它看到了什么。该控制台行只陈述观察到的事实，不会告诉你该怎么做——因为模块刚刚声明自己无法
  读懂这个文件夹。下列形态按模块实际判断的顺序排列，第一个匹配的形态即为结果——因此同时符合多条描述的
  文件夹（例如两个维度目录都在、又没有 `region`）按靠前的那一条处理：
  - **形态 1 —— 维度目录是指向不存在位置的链接** —— 例如卷未挂载或目录被移走。不应用任何维度。请恢复
    链接指向的内容，或用真实目录替换该链接。
  - **形态 2 —— 完全没有维度目录条目** —— 普通主世界。不推断、不输出日志，与旧版本完全一致。
  - **形态 3 —— 维度目录是符号链接** —— 本模块读取世界文件夹时不跟随链接，因此没有读取链接指向的内容。
    不应用任何维度。由于上述顺序会在下面两种形态之前到达这一项，只要链接还是链接，移动其他目录都无济
    于事；用真实目录替换该链接后，该文件夹会按它当时匹配的形态重新判断。
  - **形态 4 —— 顶层同时有 `DIM-1` 与 `DIM1`** —— 单人存档或下载的地图，三个维度共用一个文件夹。不应用
    任何维度。移出不需要的那个维度目录后：若该文件夹还有顶层 `region` 目录（单人存档就是如此），会落到
    形态 5；若没有，则落到形态 6。
  - **形态 5 —— 同时有维度目录与顶层 `region` 目录** —— 一个文件夹里存着两个世界的地形，正是
    `UltiKits/UltiWorlds#22` 造成的。不应用任何维度。无论移出哪一个目录，都请**移动**而不要删除：两个
    目录里都可能有玩家建造的地形。
  - **形态 6 —— 有维度目录且没有顶层 `region`** —— 普通的下界（或末地）世界，也是唯一会应用维度的形态。

  各形态的结果见上方英文表格，而不是散在正文里：有一项测试会读取那张表，一旦表与代码不一致即失败
  （UltiKits/UltiWorlds#22）。
- `/world unload` and `/world delete` now compare the name you typed against `default_world`
  without regard to letter case. With `default_world: lobby`, `/world unload LOBBY` used to miss
  the "Cannot unload the default world!" refusal and unload the lobby anyway, after which players
  ejected from other worlds landed somewhere else; and `/world delete WORLD` could be told it was
  "listed in protected_worlds" when that list was empty (UltiKits/UltiWorlds#20).
- `/world unload` 与 `/world delete` 现在在与 `default_world` 比对时忽略字母大小写。此前在
  `default_world: lobby` 下，`/world unload LOBBY` 不会触发"无法卸载默认世界！"的拒绝，仍会把
  lobby 卸载，随后从其他世界被移出的玩家会落到别处；`/world delete WORLD` 也可能被告知它"已列入
  protected_worlds"，而那份列表其实是空的（UltiKits/UltiWorlds#20）。
- `/world delete` now refuses a world listed in `protected_worlds`, as that key's own comment
  ("Worlds that cannot be auto-unloaded or deleted") always promised. The sender is told
  "World `<name>` is listed in protected_worlds and cannot be deleted!" and nothing is removed —
  neither the world folder nor its stored settings. With the shipped defaults this means
  `/world delete world_nether` and `/world delete world_the_end` no longer permanently delete those
  worlds. The refusal lives in the service rather than in the command, so any future caller
  inherits it (UltiKits/UltiWorlds#20).
- `/world delete` 现在会拒绝删除列入 `protected_worlds` 的世界，兑现该配置项自身注释
  （"Worlds that cannot be auto-unloaded or deleted"）一直以来的承诺。执行者会收到
  "World `<名称>` is listed in protected_worlds and cannot be deleted!"，并且不会移除任何内容——
  世界文件夹和已保存的设置都会保留。按出厂默认配置，这意味着 `/world delete world_nether` 与
  `/world delete world_the_end` 不再永久删除这两个世界。该拒绝逻辑位于服务层而非命令层，因此今后
  新增的调用方也会自动受到同一保护（UltiKits/UltiWorlds#20）。
- `/world delete` no longer deletes through a symbolic link. A world folder that is itself a link
  had that link followed: everything under the directory it pointed at was deleted, and only the
  link entry was removed, so the command reported success for data that lived somewhere else
  entirely. The module already held that a linked directory is not part of a world folder and that
  only the link entry is removed — that rule covered a link found inside a world folder and not one
  standing in the world folder's own position, and it now covers both. A link whose own name is not
  in `protected_worlds` is therefore not a route to a protected world's data. The console says when
  the thing named is a link, and says it as a statement of what the command can reach rather than of
  what it has already done, so the line stays true even when the link cannot be removed; a link that
  could not be removed is reported as a link left in place, not as files left in a folder
  (UltiKits/UltiWorlds#20).
- `/world delete` 不再沿符号链接删除。当世界文件夹本身就是一个链接时，该链接此前会被跟随：链接指向的
  目录下的全部内容都会被删除，而被移除的只有链接本身，于是命令为一份存放在别处的数据报告了成功。本模块
  一向认为链接目录不属于世界文件夹、只移除链接条目——此前该规则只覆盖世界文件夹内部的链接，不覆盖处于
  世界文件夹自身位置的链接，现在两者都覆盖。因此，名称本身不在 `protected_worlds` 中的链接，也不再是
  通往受保护世界数据的通路。当目标是链接时，控制台会说明这一点，并且以「本命令能触及什么」而非
  「已经做了什么」的方式陈述，因此即使链接删除失败，该行依然成立；删除失败时报告的是「链接仍留在世界
  容器中」，而不是「文件夹中还有文件残留」（UltiKits/UltiWorlds#20）。
- `protected_worlds` is now matched without regard to letter case, both when refusing a deletion and
  when the empty-world auto-unload task skips a world. A world listed as `MyWorld` while the server
  calls it `myworld` is now covered by both; previously only an exact spelling matched
  (UltiKits/UltiWorlds#20).
- `protected_worlds` 现在在两处读取时都忽略字母大小写：拒绝删除时，以及空世界自动卸载任务跳过世界时。
  若配置写作 `MyWorld` 而服务器中的世界名为 `myworld`，现在两处都会生效；此前只有完全一致的拼写才匹配
  （UltiKits/UltiWorlds#20）。
- After `/upm uninstall UltiWorlds`, this module's commands are now really removed and its
  listeners stop firing. Previously this module's unload method replaced the framework's and only
  logged a line, so both stayed active until the server restarted (UltiKits/UltiWorlds#27).
- 执行 `/upm uninstall UltiWorlds` 后，本模块的命令现在会被真正移除，其监听器也不再触发。此前本模块的卸载
  方法替换了框架的卸载方法且只输出一行日志，因此两者都会一直保持生效，直到服务器重启
  （UltiKits/UltiWorlds#27）。

### Removed

- The `/w` alias of `/world`. `w` is a vanilla command label (`/msg`'s alias, with `/tell`), so
  `/w <player> <message>` could reach this module instead of a private message. Use `/world` or
  `/worlds` (UltiKits/UltiWorlds#45).
- 移除 `/world` 的别名 `/w`。`w` 是原版命令标签（`/msg` 的别名，与 `/tell` 相同），因此 `/w <玩家> <消息>`
  可能被本模块接收，而不是发送私聊。请使用 `/world` 或 `/worlds`（UltiKits/UltiWorlds#45）。

- Six `config/worlds.yml` keys that no code ever read: `gui_title` and `messages.world_teleport`,
  `messages.world_not_found`, `messages.no_permission`, `messages.world_created`,
  `messages.world_deleted`. Changing any of them never changed anything: the world list's title and
  every world message come from the language files (`lang/en.yml`, `lang/zh.yml`); to customise them, copy
  the official language file to one whose name starts with its language code and a hyphen (for example
  `lang/en-myserver.yml`), edit the entries there and set `language: en-myserver` in
  `plugins/UltiTools/config.yml` (an edit made in the official file itself is restored at the next start or module reload,
  UltiKits/UltiTools-Reborn#616). They are gone from the shipped `config/worlds.yml` too, so a new server's file no
  longer carries them. A leftover key in an existing file is reported at startup and on reload (see
  Added) (part of UltiKits/UltiWorlds#38).
- Two deprecated `config/worlds.yml` keys that no code read: `unload_empty_worlds` (the key that
  decides is `auto_unload.enabled`) and `unload_delay` (`auto_unload.unload_after`). They are gone
  from the shipped file, and a leftover in an existing file is reported like the six above
  (UltiKits/UltiWorlds#38).
- 移除 `config/worlds.yml` 中两个从未被任何代码读取的已弃用键：`unload_empty_worlds`（起作用的是 `auto_unload.enabled`）
  与 `unload_delay`（起作用的是 `auto_unload.unload_after`）。它们已从出厂文件中删除，已有文件中残留的这两个键会像上面六个键一样被提示
  （UltiKits/UltiWorlds#38）。
- 38 language-file entries that no code displayed, from `lang/en.yml` and `lang/zh.yml`: the older
  `command.help.*` help lines (other than `unprotect`, `unblock`, `difficulty` and `postcmd`, which
  `/world help` shows), `command.usage`, `command.set_options`, the unused `common` words for on and
  off, the `error.*` and `success.*` lines whose messages come from other entries, the
  `gui.delete.confirm`, `gui.delete.cancel` and `gui.delete.warning` lines (the confirmation window's
  buttons come from UltiTools itself), and the four `inventory.*` lines.
- 移除 `config/worlds.yml` 中从未被任何代码读取的六个键：`gui_title` 以及 `messages.world_teleport`、
  `messages.world_not_found`、`messages.no_permission`、`messages.world_created`、`messages.world_deleted`。
  修改其中任何一个都从未改变任何东西：世界列表的标题和所有世界相关消息都来自语言文件（`lang/en.yml`、`lang/zh.yml`），
  要自定义，请把官方语言文件复制为以其语言代码加连字符开头的文件（例如 `lang/zh-myserver.yml`），在副本中修改，并在
  `plugins/UltiTools/config.yml` 中设置 `language: zh-myserver`（直接修改官方文件的改动会在下次启动或模块重载时被恢复，
  UltiKits/UltiTools-Reborn#616）。随插件分发的 `config/worlds.yml` 中也已删除它们，新服务器的文件不再包含这些键。已有文件中残留的键会在启动和
  重载时报告（见 Added）（UltiKits/UltiWorlds#38 的一部分）。
- 从 `lang/en.yml` 与 `lang/zh.yml` 中移除 38 条从未被任何代码显示的条目：旧的 `command.help.*` 帮助行（`unprotect`、
  `unblock`、`difficulty`、`postcmd` 除外，`/world help` 会显示它们）、`command.usage`、`command.set_options`、
  `common` 中未使用的「开」「关」、其消息改由其他条目提供的 `error.*` 与 `success.*` 行、`gui.delete.confirm`、
  `gui.delete.cancel`、`gui.delete.warning`（确认窗口的按钮由 UltiTools 自身提供），以及四条 `inventory.*`。

- The module's own console lines "UltiWorlds has been disabled!" on unload (and its
  `worlds_disabled` language key in `lang/en.yml` and `lang/zh.yml`) and
  "UltiWorlds configuration reloaded!" on `/ul reload UltiWorlds` (printed in English under either
  `language` setting). UltiTools 6.3.0 logs one reload line per module
  (`Module 'UltiWorlds' reloaded.`); reloading still re-reads `config/worlds.yml` and reports
  `@ConditionalOnConfig` drift, because the framework's reload method does both
  (UltiKits/UltiWorlds#27).
- 移除本模块在卸载时输出的"UltiWorlds 已禁用！"控制台行（及 `lang/en.yml`、`lang/zh.yml` 中的
  `worlds_disabled` 语言键），以及在 `/ul reload UltiWorlds` 时输出的"UltiWorlds configuration
  reloaded!"控制台行（无论 `language` 设置如何均以英文输出）。UltiTools 6.3.0 会为每个模块输出一行重载日志；
  重载仍会重新读取 `config/worlds.yml` 并报告 `@ConditionalOnConfig` 漂移，因为框架的重载方法会完成这两步
  （UltiKits/UltiWorlds#27）。
