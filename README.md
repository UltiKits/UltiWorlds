# UltiWorlds

<div align="center">

[![UltiTools-API](https://img.shields.io/badge/UltiTools--API-7.15.0%2B-blue)](https://github.com/UltiKits/UltiTools-Reborn)
[![License](https://img.shields.io/badge/license-MIT-yellow.svg)](LICENSE)

**UltiWorlds** 是 UltiTools-API 框架下的多世界管理模块，提供完整的世界创建、传送、保护和背包隔离功能。

Requires UltiTools-API 7.15.0 or later; an older framework refuses to load this module. /
需要 UltiTools-API 7.15.0 或更高版本；更早的框架会拒绝加载本模块。

[English](#english) | [简体中文](#简体中文)

</div>

---

## 简体中文

### 从 6.x 升级

- 旧 `lang/` 自定义文案不会自动导入。按[文案对照表](docs/migration-6x-to-7x.md)把自定义值抄进
  `plugins/UltiTools/pluginConfig/UltiWorlds/messages/<locale>.yml`，改用 MiniMessage 标签和命名参数，再运行 `/ul reload UltiWorlds`。
- `load_worlds_on_start` 和 `/world load <name>` 可让 Paper 26.3 导入主存档同级的 6.x 存档。必须有有效的 `uid.dat`、能明确辨认维度类型，且 `dimensions/` 下无同名条目。Paper 负责迁移；模块验证迁移后的目录和 UUID 后才记录。请先停服[备份](#备份)，再按[旧世界迁移步骤](docs/migration-6x-to-7x.md#legacy-world-saves)在副本上验证。
- **7.x 的 `/world delete` 不再删除存档。** 玩家在 30 秒内点击对话框中的「确认移出」（普通版为「确认移出 <世界名>」），或本机控制台在 30 秒内重复命令后，Paper 保存并卸载世界；UltiWorlds 清除启动加载项和世界设置，保留位置记录。成功提示和控制台日志会给出 Paper 报告的实际目录。可在游戏内用 `/world load <名称>` 核对存档的 UUID 和环境后重新加载，但不会恢复旧设置或启动加载项。服务端没有删除世界的 API，递归删除不可撤回；若确需彻底删除，请先停服并[备份](#备份)，再手动删除报告的目录。
- 若模块确认位置记录指向的目录已不在，`/world load <名称>` 会提示可用 `/world create <名称>` 新建；新建成功后以新 UUID 覆盖旧位置记录。若目录仍在但 UUID 不符或路径被重定向，加载和同名创建都会拒绝。若 `/world create` 打开了已验证的现有存档，回复会说明种子和世界类型参数未生效。
- `/world create` 和 `/world delete` 都不会代替导入。新旧布局同名或环境不明确时，请离线检查备份，不要绕过拒绝。
- 升级前请停服[备份](#备份)隔离背包数据库。7.x 写出的物品数据不能由 6.x 读取，回退时需要升级前的备份。
- 启用 `world_isolation.separate_effects` 时，新版可读取旧记录，但每个药水效果会写入六个字段。只支持五个字段的旧版读取这些记录时会拒绝整次背包切换。升级前请停服[备份](#备份)隔离背包数据库，所有共享该库的服务器都升级后再恢复运行。回退时恢复升级前的备份，这会丢失备份后的背包变更。

### 从 3.0.0 或更早版本升级（已开启背包隔离）

只在 `world_isolation.enabled` 开启时需要。3.0.0 及更早版本没有记下玩家身上的背包属于哪一组，所以玩家第一次用新版进服时，他下线的那个世界必须
已经加载；否则主世界组保存的背包之后可能被替换。与主世界同组的世界不受影响。

1. 第一次启动新版之前，停服并[备份](#备份)背包数据库、玩家数据和 `worlds.yml`，三样一起备份。
2. 把玩家可能下线的世界都写进 `load_worlds_on_start`。启动后查看控制台，不应有提到 `load_worlds_on_start` 的加载失败警告。由别的插件在玩家
   进服前加载好的世界不用写。
3. 在此期间不要开启 `auto_unload.enabled`，否则空的世界会再次被卸载。
4. 一直保持这样，直到升级前的老玩家都用新版进过一次服，而不只是第一次启动时。

### ✨ 功能特性

#### 🌍 世界管理

- **世界创建** - 支持多种环境类型（主世界/下界/末地）和地形类型（标准/超平坦/放大化/巨型生物群系）
- **创建向导** - 交互式对话引导，60秒超时保护
- **世界加载/卸载** - 动态加载和卸载世界，节省服务器资源
- **移出世界管理** - 经确认后保存并卸载，保留存档
- **自动卸载** - 空世界自动卸载，可配置等待时间；检查间隔 `auto_unload.check_interval`（秒）可取 1 到 107374182，建议至少 10 秒，`/ul reload` 即可生效

#### 🚀 传送系统

- **快速传送** - 支持GUI界面和命令行传送
- **传送冷却** - 可配置的传送冷却时间，剩余秒数向上取整，冷却中至少显示 1 秒
- **出生点管理** - 每个世界独立的出生点设置
- **安全落点** - 世界自身的出生点会伤到玩家时（岩浆、火、卡在方块里、高处坠落），改到附近 16 格内最近的安全位置；找不到就不传送并说明原因。
  用 `/world setspawn` 保存的出生点按原样使用，创造和旁观模式的玩家直接传送到出生点
- **权限控制** - 每个世界可单独设置访问权限

#### 🛡️ 世界保护

**已知限制** 火焰箭可在载具受伤事件触发前引爆 TNT 矿车，爆炸仍可能伤害附近生物。玩家也可以在受保护的世界放置和破坏坐垫（`Cushion`）。开启交互保护时，水桶对准栅栏可能把水倒在旁边，潜行也无法避免。若拿桶或船点击箱子、炼药锅时没有反应或提示，请按住潜行键，选有足够空间的有效位置重试。

- **破坏与放置保护** - 保护方块、桶操作、装饰、载具与非怪物生物
- **交互保护** - 禁止与方块交互、向展示框放入或转动物品、给盔甲架换装备
- **爆炸保护** - 防止爆炸破坏地形
- **PVP 控制** - 每个世界独立的 PVP 开关
- **生物控制** - 独立控制怪物/动物生成
- **天气控制** - 锁定世界天气

#### 📦 背包隔离
- **独立背包** - 每个世界（组）独立的背包
- **末影箱隔离** - 每个世界独立的末影箱
- **经验隔离** - 可选的经验等级隔离
- **状态隔离** - 可选的生命值/饥饿度/药水效果隔离
- **世界分组** - 支持多个世界共享同一背包组

#### 🔒 访问控制

- **世界锁定** - 临时锁定世界入口
- **世界封禁** - 完全禁止进入世界
- **隐藏世界** - 从列表中隐藏世界

### 📋 命令列表

| 命令 | 权限 | 描述 |
|------|------|------|
| `/world` | `ultiworlds.use` | 打开世界列表对话框，每页 8 个世界，点击传送。悬停时，已封禁世界默认显示亮红色的“⛔ 已禁止” |
| `/world list` | `ultiworlds.use` | 列出所有世界 |
| `/world tp <世界>` | `ultiworlds.use` | 传送到指定世界 |
| `/world info [世界]` | `ultiworlds.use` | 查看世界的全部设置（省略时为当前世界） |
| `/world wizard` | `ultiworlds.admin.create` | 启动创建向导 |
| `/world create <名称> [类型]` | `ultiworlds.admin.create` | 创建世界 |
| `/world delete <世界>` | `ultiworlds.admin.delete` | 保存、卸载并移出管理；保留存档和位置记录 |
| `/world load <世界>` | `ultiworlds.admin.load` | 加载世界 |
| `/world unload <世界>` | `ultiworlds.admin.unload` | 卸载世界 |
| `/world setspawn` | `ultiworlds.admin.setspawn` | 设置世界出生点 |
| `/world set <世界> <选项> <值>` | `ultiworlds.admin.settings` | 修改世界设置 |
| `/world protect <世界>` | `ultiworlds.admin.protect` | 启用完整保护 |
| `/world unprotect <世界>` | `ultiworlds.admin.protect` | 禁用所有保护 |
| `/world block <世界>` | `ultiworlds.admin.block` | 禁止进入世界 |
| `/world unblock <世界>` | `ultiworlds.admin.block` | 允许进入世界 |

### 🔧 可设置选项

通过 `/world set <世界> <选项> <值>` 命令可以修改以下选项：

| 选项 | 值类型 | 描述 |
|------|--------|------|
| `pvp` | true/false | PVP 开关 |
| `monsters` | true/false | 怪物生成 |
| `animals` | true/false | 动物生成 |
| `weather` | true/false | 天气变化 |
| `hidden` | true/false | 从列表隐藏 |
| `locked` | true/false | 锁定世界 |
| `blocked` | true/false | 禁止进入 |
| `autoUnload` | true/false | 无人时自动卸载 |
| `protectBreak` | true/false | 独立控制挖掘和舀取。开启后禁止破坏方块、用桶舀取液体或水生生物（挤奶除外）、取出展示框物品、近战或用弹射物破坏画、展示框、盔甲架、船、矿车（火焰箭引爆 TNT 矿车除外）或伤害动物、村民等非怪物生物。也拦截玩家投出的滞留型伤害药水云对这些生物的伤害。玩家间伤害由 PVP 控制 |
| `protectPlace` | true/false | 禁止放置方块、画、展示框、盔甲架、船、矿车和末影水晶，以及倒出桶中内容物。关闭后，即使开启交互保护也能对着箱子放方块 |
| `protectInteract` | true/false | 禁止开箱、开门、踩压力板、锄地等交互。挖掘、放置和用桶舀取或倒出由上面两项控制。还禁止往展示框放入或转动物品、给盔甲架换装备。交易、骑乘和喂养不受影响 |
| `protectExplosion` | true/false | 禁止爆炸破坏 |
| `displayname` | 文本 | 显示名称，可用 `&` 颜色代码 |
| `description` | 文本 | 世界描述 |
| `icon` | Material | GUI 图标。部分立体物品在面板中会显示替代图标或留空，可改用平面物品（如 `EMERALD`）。 |

#### PvP 设置怎么生效

- `/world set <世界> pvp true|false` 保存设置，并立即修改该世界自身的 PvP 规则（`/gamerule pvp` 看到的那一项）。
- 设置为关时，每当有玩家从别的世界进入，模块都会把规则关掉，并记为由模块关闭。
- 用 `/gamerule` 或其他插件关掉的 PvP，玩家进入后仍保持关闭。要由模块打开，请执行 `/world set <世界> pvp true`。
- `/world info` 和世界列表里的 PVP，只有设置和规则都为开时才显示“已启用”。
- 多台服务器共用数据库时，别的服务器修改的 PvP 设置，在本服下一次修改该世界的任意设置或重启后读入；之后有玩家进入该世界，规则就会跟着设置
  关闭。模块关掉的规则也会这样重新打开，重启后同样有效。
- 从 4.0.3 或更早版本升级：旧版本没有记下规则是由模块关掉的。升级后设置仍为关的世界，有玩家进入时会补上记录。如果在那之前设置已在别的
  服务器改回开，本服的规则不会自动打开，请在本服执行一次 `/world set <世界> pvp true`。

### ⚙️ 配置文件

```yaml
# config/worlds.yml

# 默认世界名称
default_world: "world"

# 受保护的世界（不能自动卸载或删除）
protected_worlds:
  - "world"
  - "world_nether"
  - "world_the_end"

# 服务器启动时自动加载的世界
load_worlds_on_start: []

# 自动卸载配置
auto_unload:
  enabled: false
  check_interval: 60       # 检查间隔（秒，1 到 107374182；建议至少 10）
  unload_after: 300        # 空世界等待时间（秒）

# 传送配置
tp_to_world:
  enabled: true            # 只开关 /world tp 命令，不影响从世界列表传送 / Only /world tp, not the world list
  permission_per_world: false  # 进入世界需要 ultiworlds.world.<世界名>；封锁或卸载世界时移出玩家不受此限 / Entering needs ultiworlds.world.<name>; moving players out of a blocked or unloaded world does not
  cooldown: 10

# 背包隔离配置
world_isolation:
  enabled: false
  separate_inventory: true
  separate_ender_chest: true
  separate_experience: false
  separate_health: false
  separate_hunger: false
  separate_effects: false
  shared_world_ids_migrated: false   # 由模块自动设置，请勿修改 / Set by the module, do not change
  # 首次启用隔离启动后，每组前面会写入标识，例如 "group_0=world,world_nether,world_the_end"。
  # 标识要跟着原来的组；新增的组使用从未用过的标识。
  # The first start with isolation on puts an ID before each group, as shown above. Keep each ID with
  # its group and give a new group an ID that was never used.
  shared_worlds:
    - "world,world_nether,world_the_end"
```

### 🔑 权限节点

| 权限 | 描述 |
|------|------|
| `ultiworlds.use` | 基础使用权限 |
| `ultiworlds.admin` | 管理员权限（包含所有子权限） |
| `ultiworlds.admin.create` | 创建世界 |
| `ultiworlds.admin.delete` | 保存、卸载并移出管理（不删存档） |
| `ultiworlds.admin.load` | 加载世界 |
| `ultiworlds.admin.unload` | 卸载世界 |
| `ultiworlds.admin.setspawn` | 设置出生点 |
| `ultiworlds.admin.settings` | 修改世界设置 |
| `ultiworlds.admin.protect` | 管理世界保护 |
| `ultiworlds.admin.block` | 管理世界访问 |
| `ultiworlds.bypass.locked` | 绕过世界锁定 |
| `ultiworlds.bypass.blocked` | 绕过世界封禁 |
| `ultiworlds.bypass.protection` | 绕过世界保护 |
| `ultiworlds.world.*` | 访问所有世界 |
| `ultiworlds.world.<世界名>` | 访问指定世界 |

### 备份

先停止服务器，再复制文件；多台服务器共用数据库时，全部停止后再备份。

- 世界：完整复制主世界文件夹，以及与它同级的其他世界文件夹。主世界文件夹里的 `dimensions/` 存放其他世界，`players/data`
  （旧布局为 `playerdata`）存放玩家数据。
- 模块文件：完整复制 `plugins/UltiTools/pluginConfig/UltiWorlds/`，其中有 `config/worlds.yml`、世界位置记录
  `world-locations.properties` 和自定义文案。
- 世界设置和隔离背包存放在 `plugins/UltiTools/config.yml` 中 `datasource.type` 指定的存储里：
  - SQLite（默认）：复制 `plugins/UltiTools/sqliteDB/UltiWorlds.db`。停服后如果仍有 `UltiWorlds.db-wal`，要和数据库文件一起复制。
  - MySQL：用 `mysqldump` 等 MySQL 工具另外导出；复制服务器文件夹不包含这些数据。
  - JSON：完整复制 `plugins/UltiTools/data/UltiWorlds/`，包括隐藏文件。

无论使用哪种存储，只要 `plugins/UltiTools/data/UltiWorlds/` 存在，就一起复制：UltiTools 退回 JSON 存储期间写入的数据在这里。

还原时同样先停服，先把现有的 `UltiWorlds.db`、`UltiWorlds.db-wal` 和 `UltiWorlds.db-shm` 移到别处，再放回同一次备份的全部内容。
否则留下的旧 `-wal` 会改动还原后的数据库。文件夹要整个替换，不要合并覆盖。

### ⚠️ 已知限制

- **已迁移但未记录的世界不会自动重试。** 若日志提示既没有可验证的位置记录，也没有旧版同级存档，请停服并保留当前存档及升级前的备份。用升级前的完整世界容器和对应的模块数据备份新建隔离副本，排除第一次失败的原因后，在副本上按[旧世界迁移步骤](docs/migration-6x-to-7x.md#legacy-world-saves)重试并核对 UUID 与地形。不要把旧目录混放进已迁移的世界容器，也不要用 `/world create` 或 `/world delete` 修复。
- **短暂关闭 `auto_unload.enabled` 可能不会重新计时。** 如果在两次检查之间关闭又重新打开，关闭期间仍算空置时间，最多多算一个
  `auto_unload.check_interval`。要重新计时，请让该选项至少关满一个检查间隔（#135）。
- **安全落点可能在封闭的小洞里。** 出生点会伤人时，模块选最近的安全位置，不检查能不能走出去；玩家可能要挖开方块或再传送一次。管理员可以用 `/world setspawn` 指定更合适的出生点。
- **请从真实路径运行服务器。** 创建、加载或导入存档时，若存档路径或上级目录经符号链接或 Windows junction（目录联接）重定向，模块的存档身份检查会拒绝，即使末级目录已不存在。控制台会写明原因和路径。移出已加载世界不遍历存档目录。
- **旧版本留下的偏高的最大生命不会自动变回。** 仅在开启 `world_isolation.separate_health` 时可能遇到。用
  `/attribute <玩家> minecraft:max_health base get` 查看当前基础值。要改回来，请让玩家在线，并在每个受影响的组的世界里各执行一次
  `/attribute <玩家> minecraft:max_health base set 20`（20 是原版默认值，服务器用别的数值就填那个）。每个组各存一份，离开该组时保存。
- **首次创建世界设置时，新版本用稳定 ID 防止同名重复记录；已有记录不迁移。** 已有记录的 ID 和设置会被保留。
  升级前已经存在的同名重复行不会自动合并或删除，模块仍读取存储返回的第一行；请停服[备份](#备份)数据库并人工核对这些记录，不要假定升级会修复它们。
  共享数据库的服务器应全部升级后再并发初始化此前没有设置行的世界；旧版本仍可能用随机 ID 插入重复行。
  该保证针对完全相同的世界名，不合并仅大小写不同的名称，也不提供多进程共享 JSON 目录的协调（#57）。
- **归还恢复副本中的物品前，先和该玩家的所有存档行比对。** 恢复副本（`recovery/<UUID>`）保存玩家当时携带的内容，
  `ulti_world_inventory` 中该玩家任何一组的行，或其他恢复副本，都可能有同样的物品。只归还其他行都没有的部分，整份归还会让物品变多。
- **重新打开 `separate_*` 选项后，玩家身上的内容要到下次换组时才归位。** 届时会存回选项关闭前所属的组。这依赖选项开启期间留下的记录：
  如果玩家在选项关闭前没有用本版本进过服，物品仍可能重复或被覆盖，请先停服[备份](#备份)背包数据库（#133）。
  如果所属的组已经进不去（世界已删除，或分组已改掉），这些内容会存成恢复副本，并把恢复键告知玩家和控制台。
- **回退到 3.0.0 玩过再升级，会覆盖某一组的存档。** 3.0.0 不更新玩家数据里的背包归属记录，再次升级后模块会按旧记录把玩家身上的内容
  存进错误的组。升级前请停服，同时[备份](#备份)背包数据库、玩家数据（主世界文件夹下的 `players/data`，旧布局为 `playerdata`；两个都在就都备份）和
  `plugins/UltiTools/pluginConfig/UltiWorlds/config/worlds.yml`，回退时三者一起恢复，不要只换 JAR（#133）。启用隔离的 4.0.0 会改写
  `worlds.yml`，给每组加上 `group_0=` 这样的标识；3.0.0 读取改写后的文件时，会把每组的第一个世界排除在该组之外。
- **隔离背包中已有的重复行不会自动合并。** 新行使用由玩家和组推出的稳定 ID，已有的行保留原 ID。如果同一玩家的同一组以前已留下两行，
  模块仍读取存储返回的第一行；请先停服[备份](#备份)数据库，再人工核对（#132）。

- **手工编辑共享 SQLite 数据库中的布尔设置时，只能写 `0` 或 `1`。** 修改世界设置时，模块会把该世界存储的每个值与读取时的值比较，
  只在记录未被改动时才写入（见 `FEATURES.md` 的 `ultiworlds.settings.shared-db-external-change-kept`）。SQLite 把布尔设置存为文本，
  如果手工写入其他拼写，例如 `UPDATE world_settings SET pvp_enabled = 'false' …`，之后对该世界设置的每一次修改都会被当作冲突拒绝，
  控制台记录“更新世界设置失败”，直到该值被改回 `0` 或 `1`。MySQL 按数值比较，不受其他拼写影响。无论 SQLite 还是 MySQL，
  都不要手工把开关类或数值类设置写成 `NULL`：模块会把它读成 `false` 或 `0`，与存储的 `NULL` 永远不相等，于是之后对该世界设置的每一次修改
  都会同样被拒绝，直到重新写入一个值——开关类设置写 `0` 或 `1`，数值类设置写一个数字。
- **多台服务器共用同一个 SQLite 文件时，并发写入可能让一次设置修改失败。** 如果另一台服务器正在写同一个 SQLite 文件，
  而这时 `/world set` 正在修改设置，SQLite 会直接拒绝本服务器的写入，而不是等待对方完成，于是这次修改失败：玩家看到框架的通用红字
  “Command execution failed: Failed to conditionally update entity”，设置没有改变。另一台服务器写入的值会被保留，数据不会损坏。
  重新执行一次命令即可。SQLite 并不适合多台服务器同时写同一个文件；多台服务器共享数据请使用 MySQL。

---

## English

### Upgrading from 3.0.0 or earlier with inventory isolation on

Only needed while `world_isolation.enabled` is on. 3.0.0 and earlier did not record which group a player's inventory belongs to, so
the world in which a player logged out must be loaded when that player first joins with the new version. Otherwise the inventory
saved for the main world's group may be replaced later. Worlds in the same group as the main world are not affected.

1. Before the first start of the new version, stop the server and [back up](#backup) the inventory database, the player data and
   `worlds.yml` together.
2. List every world in which players may have logged out in `load_worlds_on_start`. After the start, the console must not show a
   warning that an entry of `load_worlds_on_start` could not be loaded. Worlds that another plugin loads before players join need no entry.
3. Keep `auto_unload.enabled` off during this time, or empty worlds are unloaded again.
4. Keep it this way until every player from before the update has joined once with the new version, not only for the first start.

### ✨ Features

#### 🌍 World Management

- **World Creation** - Multiple environment types (Normal/Nether/End) and terrain types (Normal/Flat/Amplified/Large Biomes)
- **Creation Wizard** - Interactive dialog with 60-second timeout protection
- **Load/Unload** - Dynamic world loading/unloading to save server resources
- **World Removal** - Save and unload with confirmation; keep the save on disk
- **Auto-Unload** - Automatic unloading of empty worlds with configurable delay; the check interval `auto_unload.check_interval` (seconds) accepts 1 to 107374182, at least 10 seconds is recommended, and `/ul reload` applies a change

#### 🚀 Teleportation System

- **Quick Teleport** - GUI and command-line teleportation
- **Teleport Cooldown** - Configurable cooldown between teleports. While blocked, the wait rounds up to at least one second.
- **Spawn Management** - Independent spawn points per world
- **Safe Arrival** - If a world's own spawn point would hurt the player (lava, fire, inside blocks, a deep fall), the player
  arrives at the nearest safe place within 16 blocks instead; without one, the player is not teleported and is told why.
  A spawn saved with `/world setspawn` is used as it is, and players in creative or spectator mode go straight to the spawn point
- **Permission Control** - Per-world access permissions

#### 🛡️ World Protection

**Known limits** A flaming arrow can detonate a TNT minecart before the vehicle damage event fires. The explosion can hurt nearby mobs. Players can also place and break cushions (`Cushion`) in protected worlds. With interaction protection on, water aimed at a fence may land beside it even when sneaking. If a bucket or boat does nothing against a chest or cauldron, sneak and try again with a valid target and enough space.
- **`protectBreak`** prevents breaking blocks, filling buckets with fluids or aquatic creatures, and removing items from frames. It blocks melee attacks and player projectiles against paintings, frames, armor stands, boats, minecarts (except flaming-arrow detonations of TNT minecarts) and non-enemy mobs such as animals and villagers. It also blocks damage to those mobs from lingering potion clouds created by players. This setting controls mining and collection even when interaction protection is on. Milking remains available. PvP has its own setting.
- **`protectPlace`** prevents emptying buckets and placing blocks, paintings, frames, armor stands, boats, minecarts and end crystals. With placement allowed and interaction protected, players can place a block against a chest without opening it.
- **`protectInteract`** blocks opening chests and doors, triggering pressure plates, tilling soil, inserting or rotating items in frames and changing armor stand equipment. Mining, placement and bucket use follow the two settings above. Trading, riding and feeding remain available.
- **Explosion Protection** - Prevent explosion damage
- **PVP Control** - Per-world PVP toggle
- **Mob Control** - Independent monster/animal spawn control
- **Weather Control** - Lock world weather

#### 📦 Inventory Isolation
- **Separate Inventory** - Independent inventory per world (group)
- **Ender Chest Isolation** - Per-world ender chest
- **Experience Isolation** - Optional XP level isolation
- **Status Isolation** - Optional health/hunger/potion effect isolation
- **World Groups** - Multiple worlds can share the same inventory group

#### 🔒 Access Control

- **World Lock** - Temporarily lock world entrance
- **World Block** - Completely block world access
- **Hidden Worlds** - Hide worlds from the list

### 📋 Commands

| Command | Permission | Description |
|---------|------------|-------------|
| `/world` | `ultiworlds.use` | Open the world dialog (8 worlds per page). Select a world to teleport. Hover over a blocked world to see “⛔ Blocked” in bright red by default |
| `/world list` | `ultiworlds.use` | List all worlds |
| `/world tp <world>` | `ultiworlds.use` | Teleport to world |
| `/world info [world]` | `ultiworlds.use` | View all of a world's settings (the current world when omitted) |
| `/world wizard` | `ultiworlds.admin.create` | Start creation wizard |
| `/world create <name> [type]` | `ultiworlds.admin.create` | Create world |
| `/world delete <world>` | `ultiworlds.admin.delete` | Save, unload and remove from management; keep the save and its location record |
| `/world load <world>` | `ultiworlds.admin.load` | Load world |
| `/world unload <world>` | `ultiworlds.admin.unload` | Unload world |
| `/world setspawn` | `ultiworlds.admin.setspawn` | Set world spawn |
| `/world set <world> <option> <value>` | `ultiworlds.admin.settings` | Modify world settings |
| `/world protect <world>` | `ultiworlds.admin.protect` | Enable full protection |
| `/world unprotect <world>` | `ultiworlds.admin.protect` | Disable all protection |
| `/world block <world>` | `ultiworlds.admin.block` | Block world access |
| `/world unblock <world>` | `ultiworlds.admin.block` | Unblock world access |

#### How the PvP setting works

- `/world set <world> pvp true|false` saves the setting and changes the world's own PvP rule (the one `/gamerule pvp` shows) at once.
- While the setting is off, the module turns the rule off whenever a player enters from another world, and records that it did.
- PvP that you turn off with `/gamerule` or another plugin stays off when players enter the world. To turn it on through the module,
  run `/world set <world> pvp true`.
- `/world info` and the world list show PVP as "Enabled" only when both the setting and the rule are on.
- With several servers on one database, this server reads a PvP setting changed on another server after its own next change to
  any setting of that world, or after a restart. The next time a player enters the world, the rule is turned off to match. A
  rule that the module turned off is turned on again the same way, also after a restart.
- When updating from 4.0.3 or earlier: older versions did not record that the module had turned a rule off. For a world whose
  setting is still off, the record is added when a player enters it. If the setting was turned back on from another server
  before that, the rule here does not turn on by itself; run `/world set <world> pvp true` once on this server.

### 📦 Installation

1. Install [UltiTools-API](https://github.com/UltiKits/UltiTools-Reborn) 7.15.0 or later (required)
2. Download UltiWorlds module
3. Place in `plugins/UltiTools/plugins/` directory
4. Restart server
5. Configure `config/worlds.yml` as needed

### Backup

Stop the server before you copy any files. If several servers share a database, stop all of them first.

- Worlds: copy the whole main world folder and any other world folders beside it. In the main world folder, `dimensions/`
  holds the other worlds, and `players/data` (`playerdata` in the older layout) holds the player data.
- Module files: copy the whole `plugins/UltiTools/pluginConfig/UltiWorlds/` folder. It holds `config/worlds.yml`, the world
  location records in `world-locations.properties` and your custom messages.
- World settings and isolated inventories are in the storage that `datasource.type` in `plugins/UltiTools/config.yml` names:
  - SQLite (default): copy `plugins/UltiTools/sqliteDB/UltiWorlds.db`. If `UltiWorlds.db-wal` is still there after the server
    has stopped, copy it together with the database.
  - MySQL: export the database with a MySQL tool such as `mysqldump`; copying the server folder does not include it.
  - JSON: copy the whole `plugins/UltiTools/data/UltiWorlds/` folder, including hidden files.

Whichever storage you use, if `plugins/UltiTools/data/UltiWorlds/` exists, copy it too: it holds what was written while
UltiTools had fallen back to JSON storage.

To restore, stop the server and first move the current `UltiWorlds.db`, `UltiWorlds.db-wal` and `UltiWorlds.db-shm` elsewhere.
Then put back everything from the same backup. An old `-wal` left behind would change the restored database. Replace each
folder as a whole; do not merge it into the current one.

### ⚠️ Known limitations

- Old `lang/` overrides are not imported. Use the [migration table](docs/migration-6x-to-7x.md) to copy your overrides to
  `plugins/UltiTools/pluginConfig/UltiWorlds/messages/<locale>.yml` with MiniMessage tags and named arguments, then run `/ul reload UltiWorlds`.
- **In 7.x, `/world delete` does not delete save files.** After the player clicks `Remove world` (`Remove <world>` in the plain dialog) in the dialog within 30 seconds or the local console repeats the command within 30 seconds, Paper saves and unloads the world. UltiWorlds removes the startup entry and world settings but keeps the location record. The reply and server log give Paper's actual save path. Run `/world load <name>` in game to reopen the save with the same UUID and environment; this does not restore old settings or the startup entry. Paper has no API to delete a world, and recursive deletion cannot be undone. For permanent deletion, stop the server, take a [backup](#backup) and remove the reported directory manually.
- Once UltiWorlds confirms the recorded directory is gone, `/world load <name>` points you to `/world create <name>`. Successful creation replaces the location record with the new UUID. A mismatched UUID or redirected path still prevents loading or creating under that name, even if the final directory under a redirected parent is missing. If `/world create` opens a verified existing save, it tells you that seed and world type options did not take effect.
- `load_worlds_on_start` and `/world load <name>` can ask Paper 26.3 to import an unrecorded legacy sibling folder, but only with a valid `uid.dat`, a clear environment and no matching entry in `dimensions/`. Stop the server and take a [backup](#backup) first, then follow the [legacy world migration steps](docs/migration-6x-to-7x.md#legacy-world-saves).
- **A migrated world without a location record cannot be retried automatically.** If the log reports neither a verified record nor a legacy sibling save, stop the server and keep both the current save and your pre-upgrade backup. Restore the complete pre-upgrade world container and corresponding module data into a separate test copy. Resolve the first failure there, then follow the [legacy world migration steps](docs/migration-6x-to-7x.md#legacy-world-saves) and verify the UUID and terrain. Do not mix an old sibling folder into the migrated container or use `/world create` or `/world delete` as a repair.
- A safe arrival place may be in a small closed cave. When the spawn point would hurt the player, the module picks the nearest safe place and does not check for a way out, so the player may have to dig or teleport again. An administrator can choose a better spawn with `/world setspawn`.
- Turning `auto_unload.enabled` off and on again between two checks does not restart the empty time, so the time spent switched off still counts, by at most one `auto_unload.check_interval`. To restart the empty time, leave the option off for at least one full check interval (#135).
- `/world create` also refuses an old-layout directory with the requested name; it is not an upgrade tool.
- Run the server from its real path. Storage identity checks for world creation, loading and import refuse paths redirected through a symbolic link or Windows junction. The console logs the reason and the path. Removing an already loaded world does not traverse its directory.
- A recovery copy (`recovery/<UUID>`) holds what the player carried. Any other row of that player in `ulti_world_inventory`, for any group or another recovery copy, can hold the same items. Compare all of them before returning anything, and give back only what no other row holds.
- After a `separate_*` option is turned on again, players keep what they carry until they next change groups. It is then saved to the group it belonged to before the option was turned off. This needs a record made while the option is on: for players who have not joined with this version before the option is turned off, stop the server and [back up](#backup) the inventory database first, because items can still be duplicated or overwritten (#133). If nobody can enter that group any more, because its world was deleted or the groups were changed, the contents become a recovery copy and the player and the console are given its key.
- Rolling back to 3.0.0, playing, and upgrading again overwrites the saved inventory of a group. 3.0.0 does not update the ownership records in the player data, so after the second upgrade the module saves what the player carries to the wrong group. Before upgrading, stop the server and [back up](#backup) the inventory database, the player data (`players/data` in the main world folder, or `playerdata` in the older layout; if both exist, back up both) and `plugins/UltiTools/pluginConfig/UltiWorlds/config/worlds.yml` together, and restore all three when you roll back. Do not only swap the JAR (#133). With isolation on, 4.0.0 rewrites `worlds.yml` and puts an ID such as `group_0=` before each group; with the rewritten file, 3.0.0 takes the first world of each group out of the group.
- A maximum health that an earlier version left too high does not go back by itself. This concerns only servers with `world_isolation.separate_health` on. `/attribute <player> minecraft:max_health base get` shows the current base value. To repair it, run `/attribute <player> minecraft:max_health base set 20` while the player is online, once in a world of each affected group (20 is the vanilla default; use your server's value if it differs). Each group keeps its own value, saved when the player leaves the group.
- Duplicate rows already stored for one player and inventory group are not merged. New rows use a stable ID derived from the player and group, and existing rows keep theirs. If a duplicate exists, the module still reads the first row the storage returns; stop the server, [back up](#backup) the database and compare the rows by hand (#132).
- Stop the server and [back up](#backup) the isolated inventory database before upgrading. The item data written by 7.x cannot be read by 6.x; restore the pre-upgrade backup if you roll back.
- With `world_isolation.separate_effects` enabled, this build reads older records and writes six fields per potion effect. When older builds that accept at most five fields read these records, the entire inventory swap fails. Stop the servers and [back up](#backup) the isolated inventory database before upgrading, and upgrade all servers sharing it before resuming play. For rollback, restore the pre-upgrade backup. This discards inventory changes made since the backup.

- **First creation of world settings uses a stable ID to prevent same-name duplicate rows; existing rows are not migrated.**
  Existing row IDs and settings are retained. Same-name duplicates created before upgrading are not merged or deleted;
  the module still reads the first row the store returns. Stop the server, [back up](#backup) the database and inspect those rows manually rather
  than assuming an upgrade repairs them. Upgrade every server sharing the database before concurrently initializing
  a world that has no settings row: an older version can still insert a random-ID duplicate. The new-row guarantee is
  for the exact same world name; it does not merge case variants or coordinate processes sharing a JSON directory (#57).

- **When editing a boolean setting by hand in a shared SQLite database, write only `0` or `1`.** A world-settings
  change compares every stored value of that world with what it read and writes only if the row is unchanged (see
  `ultiworlds.settings.shared-db-external-change-kept` in `FEATURES.md`). SQLite stores boolean settings as text, so a
  hand edit that writes another spelling, such as `UPDATE world_settings SET pvp_enabled = 'false' ...`, makes every
  later change of that world's settings be refused as contended, and the console logs "Failed to update world
  settings", until the value is set back to `0` or `1`. MySQL compares numerically and is not affected by other
  spellings. On SQLite and MySQL alike, never write `NULL` by hand into a true/false or number setting: it is read back
  as `false` or `0`, which never compares equal to the stored `NULL`, so every later change of that world's settings is
  refused the same way until a value is written back -- `0` or `1` for a true/false setting, a number for a number setting.
- **Several servers sharing one SQLite file: a concurrent write can make one settings change fail.** If another server
  is writing to the same SQLite file while `/world set` changes a setting, SQLite refuses this server's write instead of
  waiting for the other writer, so that change fails: the player sees the framework's generic red "Command execution
  failed: Failed to conditionally update entity" and the setting is not changed. The other server's value is kept and
  nothing is corrupted. Run the command again. SQLite is not built for several servers writing one file; to share world
  settings between servers, use MySQL.

### 🔄 Migration from UltiTools 5.x

UltiWorlds 2.0 is the successor to the multi-world functionality in UltiTools 5.x. Key improvements:

| Feature | UltiTools 5.x | UltiWorlds 2.0 |
|---------|---------------|----------------|
| Framework | Manual registration | Annotation-driven |
| Command System | AbstractTabExecutor | BaseCommandExecutor |
| Data Storage | AbstractDataEntity | BaseDataEntity<Integer> |
| GUI | Manual InventoryHolder | BasePaginationPage |
| World Protection | Basic | Full (break/place/interact/explosion) |
| Inventory Isolation | None | Full with groups |
| Creation Wizard | None | Conversation API |

### 📝 License

This project is licensed under the MIT License - see the [LICENSE](LICENSE) file for details.

### 🤝 Contributing

Contributions are welcome! Please feel free to submit a Pull Request.

### 📧 Support

- GitHub Issues: [Report a bug](https://github.com/UltiKits/UltiTools-Reborn/issues)
- Discord: [UltiKits Community](https://discord.gg/ultikits)
