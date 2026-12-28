# Migrate UltiWorlds from 6.x to 7.x

## Legacy World Saves

Back up the complete world container with the server stopped, including the main save and any
separate world directories, and the module's files and database. The [backup steps](../README.md#backup)
list every location and explain how to restore. Keep the backup until after checking the migrated data.

1. Start the upgraded server with the original `load_worlds_on_start` list, or run `/world load <name>` in game for a world not in that list. Both routes use the same import checks.
2. UltiWorlds accepts an unrecorded 6.x save only if it finds one same-name sibling of the main save with `level.dat`, a valid `uid.dat` and one recognizable region layout: `region/` (overworld), `DIM-1/region/` (Nether) or `DIM1/region/` (End). Mixed layouts or a same-name entry in `dimensions/` are refused. The module asks Paper to load the world; it does not move or delete the old directory itself.
3. UltiWorlds records the migrated location only if Paper reports the original UUID and the expected directory under `dimensions/`. If the loaded world does not match, UltiWorlds asks Paper to unload it without saving and logs the reason. In tests with Paper 26.3 build 258 and Paper 1.21.11 `NORMAL` and `NETHER` saves, Paper moved the sibling directory into `<main-save>/dimensions/minecraft/<world-name>` and preserved the UUID, environment and saved marker block.
4. Verify the UUID, environment and saved terrain in the test copy before upgrading the live server. If import is refused, read the server log and inspect the backup offline. Do not use `/world create` or `/world delete` to import a save.

If Paper already moved the save before the module could record it, the next load will report that
there is neither a verified location record nor a legacy sibling save. The module cannot retry that
import in place. With the server stopped, keep the migrated save and restore the complete pre-upgrade
world container and matching module data into a separate test copy. Fix the cause in the first error
(for example, make the module data directory writable if the index could not be stored), then retry
in that copy and check the UUID and terrain before using it. Do not copy only the old sibling into a
container that already has the migrated dimension.

## World Removal No Longer Deletes Saves

In 7.x, `/world delete <name>` and its confirmation dialog ask Paper to save and unload the world,
then remove its entry in `load_worlds_on_start` and its world settings row. Names, permission,
confirmation rules and built-in or protected-world refusals are unchanged. An already unloaded world
can be reopened for removal only from a verified location record; removal does not trigger legacy import.

The save remains on disk at the path named in the reply and server log. Paper has no API for deleting
worlds, and recursive deletion cannot be undone. If permanent deletion is intended, stop the server,
[back up](../README.md#backup) the world, and manually remove the directory reported by Paper. UltiWorlds keeps the location
record: to reopen the retained save, run `/world load <name>` in game. UltiWorlds checks the recorded
UUID and environment, creates a fresh settings row, and does not put the world back in `load_worlds_on_start`.
If the recorded directory is verifiably gone, `/world load` explains that the save is missing and
suggests `/world create <name>`. Successful recreation replaces the old location record with the new
world's UUID. A UUID mismatch or redirected path still blocks both loading and same-name creation;
inspect the save offline rather than trying to recreate it. If `/world create` opens a verified
existing save instead, it reports that seed and world type options did not take effect. If removal
could not finish, the log identifies which records to check before restarting.

## Custom Messages

Move edited values from the old language catalogue to `plugins/UltiTools/pluginConfig/UltiWorlds/messages/<locale>.yml`.
Use the new key and named arguments shown in `src/main/resources/messages/`, convert styles to MiniMessage, then run `/ul reload UltiWorlds`.
The old `lang/` files are not imported. Stop the server and [back up](../README.md#backup) module and world data
before upgrading.
There are no replacement keys for `log.environment.*` (folder-name inference) or
`log.delete.symbolic_link`, `log.delete.link_remove_failed` and `log.delete.folder_remove_failed`
(the old link-removal diagnostics). Do not copy custom values for those keys. Both senders now use
`worlds.world.delete.success` and `worlds.world.delete.failed`; don't copy the old `command.delete.*`
success or failure overrides. Update any removal text that mentioned deleting files. The success
message takes `<world>` and `<path>` and explains how to reload the retained save or remove it manually.

UltiTools-API 7.x hides named player-only commands such as `world list` from the server console.
Those commands still cannot run from the console. On Paper the framework replies
`Unknown command, please enter /world help for help` and shows delete-only help, rather than the
old in-game-only message. Bare `world` still returns the in-game-only message, and deletion still
requires a repeat from the local console.

| New key | Old Chinese text | Old English text |
| --- | --- | --- |
| `worlds.command.delete.cancelled` | §e已取消删除操作 | §eDelete operation cancelled |
| Removed: `command.delete.failed` (now `worlds.world.delete.failed`) | §c删除世界 %world% 失败 | §cFailed to delete world %world% |
| Removed: `command.delete.success` (now `worlds.world.delete.success`) | §a世界 %world% 已删除 | §aWorld %world% has been deleted |
| `worlds.command.description` | 世界管理系统 | World management |
| `worlds.command.help.difficulty` | §e/world difficulty <世界> <难度> §7- 设置世界难度 | §e/world difficulty <world> <level> §7- Set world difficulty |
| `worlds.command.help.postcmd` | §e/world postcmd <世界> <add\|list\|clear> §7- 管理传送后命令 | §e/world postcmd <world> <add\|list\|clear> §7- Manage post-TP commands |
| `worlds.command.help.unblock` | §e/world unblock <世界> §7- 允许进入世界 | §e/world unblock <world> §7- Unblock world access |
| `worlds.command.help.unprotect` | §e/world unprotect <世界> §7- 禁用所有保护 | §e/world unprotect <world> §7- Disable all protection |
| `worlds.common.disabled` | 已禁用 | Disabled |
| `worlds.common.enabled` | 已启用 | Enabled |
| `worlds.common.no` | 否 | No |
| `worlds.common.random` | 随机 | Random |
| `worlds.common.yes` | 是 | Yes |
| `worlds.environment.nether` | 下界 | Nether |
| `worlds.environment.normal` | 主世界 | Overworld |
| `worlds.environment.the_end` | 末地 | The End |
| `worlds.error.cooldown` | §c传送冷却中！请等待 %time% 秒 | §cTeleport cooldown! Please wait %time% seconds |
| `worlds.error.invalid_difficulty` | §c无效的难度！可用: PEACEFUL, EASY, NORMAL, HARD | §cInvalid difficulty! Use: PEACEFUL, EASY, NORMAL, HARD |
| `worlds.error.invalid_value` | §c无效的值！ | §cInvalid value! |
| `worlds.error.no_permission` | §c你没有权限进入此世界！ | §cYou don't have permission to enter this world! |
| `worlds.error.world_blocked` | §c此世界已被禁止进入！ | §cThis world has been blocked! |
| `worlds.error.world_locked` | §c此世界已被锁定，无法进入！ | §cThis world is locked and cannot be entered! |
| `worlds.error.world_not_found` | §c世界 %world% 不存在！ | §cWorld %world% does not exist! |
| `worlds.gui.blocked` | 已禁止 | Blocked |
| `worlds.gui.click_to_tp` | 点击传送到此世界 | Click to teleport to this world |
| `worlds.gui.delete.title` | §c确认删除: %world% | §cConfirm Delete: %world% |
| `worlds.gui.environment` | §7环境: | §7Environment: |
| `worlds.gui.locked` | 已锁定 | Locked |
| `worlds.gui.monsters` | §7怪物: | §7Monsters: |
| `worlds.gui.players` | §7玩家数: | §7Players: |
| `worlds.gui.protected` | 保护中 | Protected |
| `worlds.gui.pvp` | §7PVP: | §7PVP: |
| `worlds.gui.time` | §7时间: | §7Time: |
| `worlds.gui.title` | §6世界列表 | §6World List |
| `worlds.gui.weather` | §7天气: | §7Weather: |
| `worlds.help.admin_header` | §6========== 管理员命令 ========== | §6========== Admin Commands ========== |
| `worlds.help.block` | §e/world block <世界> §7- 禁止进入世界 | §e/world block <world> §7- Block access to a world |
| `worlds.help.create` | §e/world create <名称> [类型] §7- 创建世界（类型：NORMAL、NETHER、THE_END） | §e/world create <name> [type] §7- Create a world (type: NORMAL, NETHER, THE_END) |
| `worlds.help.delete` | §e/world delete <世界> §7- 删除世界（会先请求确认） | §e/world delete <world> §7- Delete a world (asks for confirmation first) |
| `worlds.help.delete_console` | §e/world delete <世界> §7- 删除世界；请在 {SECONDS} 秒内再次执行同一条命令以确认 | §e/world delete <world> §7- Delete a world; run the same command again within {SECONDS} seconds to confirm |
| `worlds.help.header` | §6========== UltiWorlds 帮助 ========== | §6========== UltiWorlds Help ========== |
| `worlds.help.info` | §e/world info [世界] §7- 查看世界的设置（省略时为当前世界） | §e/world info [world] §7- Show a world's settings (the current world when omitted) |
| `worlds.help.list` | §e/world list §7- 列出所有已加载的世界 | §e/world list §7- List all loaded worlds |
| `worlds.help.load` | §e/world load <世界> §7- 加载世界 | §e/world load <world> §7- Load a world |
| `worlds.help.protect` | §e/world protect <世界> §7- 为世界启用完整保护 | §e/world protect <world> §7- Enable full protection for a world |
| `worlds.help.set` | §e/world set <世界> <选项> <值> §7- 修改世界设置 | §e/world set <world> <option> <value> §7- Modify world settings |
| `worlds.help.setspawn` | §e/world setspawn §7- 设置当前世界的出生点 | §e/world setspawn §7- Set the current world's spawn point |
| `worlds.help.tp` | §e/world tp <世界> §7- 传送到指定世界 | §e/world tp <world> §7- Teleport to a world |
| `worlds.help.unload` | §e/world unload <世界> §7- 卸载世界 | §e/world unload <world> §7- Unload a world |
| `worlds.help.wizard` | §e/world wizard §7- 启动世界创建向导 | §e/world wizard §7- Start the world creation wizard |
| `worlds.log.auto_unload` | 正在自动卸载无人的世界：{WORLD} | Auto-unloading empty world: {WORLD} |
| `worlds.log.default_world_unknown` | config/worlds.yml 将 default_world 设为 '{VALUE}'，但这不是已加载的世界。从被卸载或被禁止进入的世界中移出的玩家会改为前往服务器的第一个世界 '{FALLBACK}'。请更正该值并执行 /ul reload。 | config/worlds.yml sets default_world to '{VALUE}', which is not a loaded world. Players moved out of a world that is unloaded or blocked go to '{FALLBACK}', the server's first world, instead. Correct the value and run /ul reload. |
| Removed: `log.delete.folder_remove_failed` | 未能完整删除世界 {WORLD} 的文件夹；部分文件仍留在磁盘上。已保留此世界的设置。 | Failed to fully delete the folder for world {WORLD}; some files remain on disk. Settings for this world were kept. |
| Removed: `log.delete.link_remove_failed` | 移除世界 {WORLD} 的符号链接失败；该链接仍在世界容器中。已保留此世界的设置。 | Failed to remove the symbolic link for world {WORLD}; the link is still in the world container. Settings for this world were kept. |
| `worlds.log.delete.refused_protected` | 已拒绝删除世界 {WORLD}：它是配置的 default_world，或列在 protected_worlds 中。 | Refused to delete world {WORLD}: it is the configured default_world or is listed in protected_worlds. |
| Removed: `log.delete.symbolic_link` | 世界 '{WORLD}' 是一个符号链接，而不是世界文件夹。本命令只作用于该链接条目本身；它指向的任何内容都不会被读取或删除。 | World '{WORLD}' is a symbolic link, not a world folder. Only the link entry is subject to this command; nothing it points at is read or deleted. |
| Removed: `log.environment.inferred` | 世界 '{WORLD}'：本模块以 {ENVIRONMENT} 作为加载时的环境，因为其文件夹包含顶层 '{ENTRY}' 目录，且没有顶层 'region' 目录。这些文件夹形态各自意味着什么、可以怎么处理，见本模块 CHANGELOG.md 中本版本的变更条目，以及 UltiKits/UltiWorlds#22。 | World '{WORLD}': this module supplies {ENVIRONMENT} as the environment to load with, because its folder contains a top-level '{ENTRY}' directory and no top-level 'region' directory. What each of these folder shapes means, and what can be done about it, is in this module's CHANGELOG.md changelog entry for this version, and in UltiKits/UltiWorlds#22. |
| Removed: `log.environment.none` | 世界 '{WORLD}'：本模块不提供环境，因为{OBSERVATION}。本模块不会猜测无法从文件夹读出的环境，因此使用服务器自身的默认值——与本版本之前相同。这些文件夹形态各自意味着什么、可以怎么处理，见本模块 CHANGELOG.md 中本版本的变更条目，以及 UltiKits/UltiWorlds#22。 | World '{WORLD}': this module supplies no environment, because {OBSERVATION}. It does not guess an environment it cannot read from the folder, so the server's own default applies -- the same as before this version. What each of these folder shapes means, and what can be done about it, is in this module's CHANGELOG.md changelog entry for this version, and in UltiKits/UltiWorlds#22. |
| Removed: `log.environment.observation.both_dimensions` | 其文件夹同时包含顶层 'DIM-1' 目录和顶层 'DIM1' 目录 | its folder contains both a top-level 'DIM-1' directory and a top-level 'DIM1' directory |
| Removed: `log.environment.observation.dangling_link` | 其 '{ENTRY}' 条目是一个不指向目录的符号链接，因此无法把该文件夹读作它可能所属的世界 | its '{ENTRY}' entry is a symbolic link that does not lead to a directory, so the folder cannot be read as the world it may belong to |
| Removed: `log.environment.observation.dimension_and_region` | 其文件夹同时包含顶层 '{ENTRY}' 目录和顶层 'region' 目录，二者各自保存着不同世界的地形 | its folder contains a top-level '{ENTRY}' directory and a top-level 'region' directory, each holding a different world's terrain |
| Removed: `log.environment.observation.dimension_link` | 其维度条目是一个符号链接，而本模块读取世界文件夹时不跟随链接，因此链接所指向的内容没有被读取 | its dimension entry is a symbolic link, and this module does not follow links when reading a world folder, so whatever the link points at was not read |
| `worlds.log.invalid_difficulty` | 世界 {WORLD} 的难度无效：{VALUE} | Invalid difficulty for world {WORLD}: {VALUE} |
| `worlds.log.inventory.load_failed` | 加载 {PLAYER} 的背包失败 | Failed to load inventory for {PLAYER} |
| `worlds.log.inventory.save_failed` | 保存 {PLAYER} 的背包失败 | Failed to save inventory for {PLAYER} |
| `worlds.log.load_on_start_failed` | config/worlds.yml 的 load_worlds_on_start 中列出了 '{WORLD}'，但无法加载这个名字的世界，因此已跳过。请更正或删除该项。 | config/worlds.yml lists '{WORLD}' in load_worlds_on_start, but no world by that name could be loaded, so it was skipped. Correct or remove the entry. |
| `worlds.log.removed_key_check_failed` | 无法检查 {FILE} 中已移除的配置键；模块将跳过这项检查继续运行。 | Could not check {FILE} for removed configuration keys; the module continues without that check. |
| `worlds.log.settings_row_case_mismatch` | world_settings 中有一行名为 '{ROW}'，它只有在忽略大小写时才与已加载的世界 '{WORLD}' 同名。设置一律按世界自己的名字 '{WORLD}' 读写，两行不会被合并。查找 '{WORLD}' 是否仍会读到 '{ROW}' 这一行取决于存储：SQLite 和 JSON 不会，MySQL 可能会，因为它的默认排序规则比较名字时忽略大小写。没有做任何改动。请用 /world info {WORLD} 查看设置，需要保留的用 /world set {WORLD} ... 重新设置；若要删除旧行，请按它的 id 删除，不要按名字删除。 | world_settings holds a row named '{ROW}' that matches the loaded world '{WORLD}' only when letter case is ignored. Settings are read and written under the world's own name '{WORLD}' and the two rows are never merged. Whether a lookup of '{WORLD}' still reaches the '{ROW}' row depends on the storage: it does not on SQLite and JSON, and it can on MySQL, whose default collation compares names ignoring case. Nothing was changed. Check the settings with /world info {WORLD}, re-apply any you still want with /world set {WORLD} ..., and if you remove the old row, remove it by its id, not by its name. |
| `worlds.log.settings_update_failed` | 更新世界设置失败 | Failed to update world settings |
| `worlds.log.shared_world_duplicate` | config/worlds.yml 的 world_isolation.shared_worlds 中列出了世界 '{ENTRY}'，但 '{FIRST}' 已在其中列出，而世界名匹配时不区分大小写。'{ENTRY}' 被忽略：该世界仍属于 '{FIRST}' 所在的组。删除其中一项即可不再提示。 | config/worlds.yml lists world '{ENTRY}' in world_isolation.shared_worlds, but '{FIRST}' is already listed there, and world names are matched ignoring case. '{ENTRY}' is ignored: the world stays in the group of '{FIRST}'. Remove one of the two entries to silence this warning. |
| `worlds.protection.break_denied` | §c此世界已启用方块破坏保护！ | §cBlock breaking is protected in this world! |
| `worlds.protection.interact_denied` | §c此世界已启用交互保护！ | §cInteraction is protected in this world! |
| `worlds.protection.place_denied` | §c此世界已启用方块放置保护！ | §cBlock placing is protected in this world! |
| `worlds.protection.pvp_disabled` | §c此世界已禁用 PVP！ | §cPVP is disabled in this world! |
| `worlds.removed_key_reason_gui_title` | 从未有代码读取它：世界列表的标题来自本模块的语言文件（lang/en.yml、lang/zh.yml 中的 gui.title）；要自定义，请把该文件复制为以其语言代码加连字符开头的文件（例如 lang/zh-myserver.yml），在副本中修改该条目，并在 plugins/UltiTools/config.yml 中设置 language: zh-myserver；直接修改官方文件的改动会在下次启动或模块重载时被恢复。 | Nothing ever read it: the world list's title comes from this module's language file (gui.title in lang/en.yml, lang/zh.yml); to customise it, copy that file to one whose name starts with its language code and a hyphen (for example lang/en-myserver.yml), edit the entry there and set language: en-myserver in plugins/UltiTools/config.yml; an edit made in the official file itself is restored at the next start or module reload. |
| `worlds.removed_key_reason_message` | 从未有代码读取它：所有世界相关消息都来自本模块的语言文件（lang/en.yml、lang/zh.yml）；要自定义，请把该文件复制为以其语言代码加连字符开头的文件（例如 lang/zh-myserver.yml），在副本中修改该条目，并在 plugins/UltiTools/config.yml 中设置 language: zh-myserver；直接修改官方文件的改动会在下次启动或模块重载时被恢复。 | Nothing ever read it: every world message comes from this module's language file (lang/en.yml, lang/zh.yml); to customise it, copy that file to one whose name starts with its language code and a hyphen (for example lang/en-myserver.yml), edit the entry there and set language: en-myserver in plugins/UltiTools/config.yml; an edit made in the official file itself is restored at the next start or module reload. |
| `worlds.removed_key_reason_unload_delay` | 它是已弃用的别名，从未有代码读取：无人的世界在多少秒后卸载由 auto_unload.unload_after 决定，要修改请改那里。 | It was a deprecated alias that nothing read: auto_unload.unload_after decides after how many seconds an empty world is unloaded, which is where to change it. |
| `worlds.removed_key_reason_unload_empty_worlds` | 它是已弃用的别名，从未有代码读取：是否卸载无人的世界由 auto_unload.enabled 决定，要修改请改那里。 | It was a deprecated alias that nothing read: auto_unload.enabled decides whether empty worlds are unloaded, which is where to change it. |
| `worlds.removed_key_warning` | {FILE} 仍包含 '{KEY}'，当前版本的 UltiWorlds 已不再读取该键。{REASON} 从文件中删除该键即可消除此警告。 | {FILE} still contains '{KEY}', which this version of UltiWorlds no longer reads. {REASON} Delete the key from the file to silence this warning. |
| `worlds.success.difficulty_set` | §a已设置世界 %world% 的难度为 %value% | §aDifficulty set to %value% for world %world% |
| `worlds.success.post_cmd_added` | §a已为世界 %world% 添加传送后命令 | §aPost-teleport command added for world %world% |
| `worlds.success.post_cmd_cleared` | §a已清除世界 %world% 的所有传送后命令 | §aAll post-teleport commands cleared for world %world% |
| `worlds.success.post_cmd_empty` | §7未配置传送后命令 | §7No post-teleport commands configured |
| `worlds.success.post_cmd_list_header` | §6世界 %world% 的传送后命令: | §6Post-teleport commands for %world%: |
| `worlds.success.post_cmd_list_item` | §7- §f%command% | §7- §f%command% |
| `worlds.success.teleported` | §a已传送到世界: %world% | §aTeleported to world: %world% |
| `worlds.success.world_unloading_tp` | §e世界正在卸载，你已被传送到主世界 | §eWorld is being unloaded, you have been teleported to the default world |
| `worlds.time.evening` | 傍晚 | Evening |
| `worlds.time.morning` | 早晨 | Morning |
| `worlds.time.night` | 夜晚 | Night |
| `worlds.time.noon` | 正午 | Noon |
| `worlds.type.amplified` | 放大化 | Amplified |
| `worlds.type.flat` | 超平坦 | Flat |
| `worlds.type.large_biomes` | 巨型生物群系 | Large Biomes |
| `worlds.type.normal` | 标准 | Normal |
| `worlds.weather.clear` | 晴朗 | Clear |
| `worlds.weather.rain` | 雨天 | Rain |
| `worlds.weather.thunder` | 雷暴 | Thunder |
| `worlds.wizard.cancel_hint` | §7输入 'cancel' 随时取消 | §7Type 'cancel' to abort at any time |
| `worlds.wizard.cancelled` | §e世界创建已取消 | §eWorld creation cancelled |
| `worlds.wizard.confirm_env` | 环境: | Environment: |
| `worlds.wizard.confirm_header` | §6========== 确认创建 ========== | §6========== Confirm Creation ========== |
| `worlds.wizard.confirm_name` | 世界名称: | World Name: |
| `worlds.wizard.confirm_question` | §e确认创建此世界吗？ | §eConfirm creating this world? |
| `worlds.wizard.confirm_seed` | 种子: | Seed: |
| `worlds.wizard.confirm_structures` | 生成建筑: | Structures: |
| `worlds.wizard.confirm_type` | 类型: | Type: |
| `worlds.wizard.creating` | §6正在创建世界，请稍候... | §6Creating world, please wait... |
| `worlds.wizard.enter_name` | §e请输入新世界的名称 §7(仅限字母、数字、下划线和连字符): | §ePlease enter the new world name §7(letters, numbers, underscore, hyphen only): |
| `worlds.wizard.enter_seed` | §e请输入世界种子 §7(留空或输入 'random' 使用随机种子): | §ePlease enter world seed §7(leave empty or 'random' for random seed): |
| `worlds.wizard.error` | §c创建世界时发生错误: %error% | §cError creating world: %error% |
| `worlds.wizard.failed` | §c✗ 创建世界 %world% 失败 | §c✗ Failed to create world %world% |
| `worlds.wizard.generate_structures` | §e是否生成建筑物（村庄、神殿等）？ | §eGenerate structures (villages, temples, etc.)? |
| `worlds.wizard.header` | §6========== 世界创建向导 ========== | §6========== World Creation Wizard ========== |
| `worlds.wizard.invalid_environment` | §c无效的选择！请输入 1、2 或 3 | §cInvalid choice! Please enter 1, 2, or 3 |
| `worlds.wizard.invalid_name` | §c无效的世界名称！只允许字母、数字、下划线和连字符，长度1-32字符 | §cInvalid world name! Only letters, numbers, underscores and hyphens allowed, 1-32 characters |
| `worlds.wizard.invalid_type` | §c无效的选择！请输入 1-4 | §cInvalid choice! Please enter 1-4 |
| `worlds.wizard.invalid_yn` | §c无效输入！请输入 y(是) 或 n(否) | §cInvalid input! Please enter y(yes) or n(no) |
| `worlds.wizard.select_environment` | §e请选择世界环境: | §ePlease select world environment: |
| `worlds.wizard.select_type` | §e请选择世界类型: | §ePlease select world type: |
| `worlds.wizard.success` | §a✓ 世界 %world% 创建成功！已传送至该世界 | §a✓ World %world% created successfully! Teleporting... |
| `worlds.wizard.timeout` | §c操作超时，世界创建已取消 | §cOperation timed out, world creation cancelled |
| `worlds.wizard.world_exists` | §c同名世界已存在！请使用其他名称 | §cA world with that name already exists! Please use a different name |
| `worlds.world.block.disabled` | §a世界 {WORLD} 已允许进入 | §aWorld {WORLD} has been unblocked |
| `worlds.world.block.enabled` | §c世界 {WORLD} 已被禁止进入 | §cWorld {WORLD} has been blocked |
| `worlds.world.block.kicked` | §c世界 {WORLD} 已被禁止进入，你已被传送出该世界 | §cWorld {WORLD} has been blocked, you have been teleported out |
| `worlds.world.create.creating` | §6正在创建世界 {WORLD}，请稍候... | §6Creating world {WORLD}, please wait... |
| `worlds.world.create.exists` | §c世界 {WORLD} 已存在！ | §cWorld {WORLD} already exists! |
| `worlds.world.create.failed` | §c创建世界失败！ | §cFailed to create the world! |
| `worlds.world.create.invalid_type` | §c无效的世界类型！可用：NORMAL、NETHER、THE_END | §cInvalid world type! Use: NORMAL, NETHER, THE_END |
| `worlds.world.create.success` | §a世界 {WORLD} 已创建！ | §aWorld {WORLD} has been created! |
| `worlds.world.delete.confirm_console` | §e世界 {WORLD} 将被永久删除。请在 {SECONDS} 秒内再次执行 /world delete {WORLD} 以确认。 | §eWorld {WORLD} will be deleted permanently. Run /world delete {WORLD} again within {SECONDS} seconds to confirm. |
| `worlds.world.delete.default` | §c无法删除默认世界！ | §cCannot delete the default world! |
| `worlds.world.delete.deleting` | §6正在删除世界 {WORLD}，请稍候... | §6Deleting world {WORLD}, please wait... |
| `worlds.world.delete.expired` | §c世界 {WORLD} 的删除确认已超过 {SECONDS} 秒失效，因此没有删除任何内容。请重新执行 /world delete {WORLD}。 | §cThis confirmation for world {WORLD} expired after {SECONDS} seconds, so nothing was deleted. Run /world delete {WORLD} again. |
| `worlds.world.delete.failed` | §c删除世界失败！ | §cFailed to delete the world! |
| `worlds.world.delete.invalidated` | §c在请求此确认之后，世界 {WORLD} 已被删除，因此没有删除任何内容。如需删除该名称下现有的世界，请重新执行 /world delete {WORLD}。 | §cWorld {WORLD} was deleted after this confirmation was requested, so nothing was deleted. Run /world delete {WORLD} again to delete what is there now. |
| `worlds.world.delete.protected` | §c世界 {WORLD} 已列入 protected_worlds，无法删除！ | §cWorld {WORLD} is listed in protected_worlds and cannot be deleted! |
| `worlds.world.delete.sender_not_allowed` | §c只有玩家或服务器控制台可以删除世界。 | §cOnly a player or the server console can delete a world. |
| `worlds.world.delete.success` | §c世界 {WORLD} 已删除！ | §cWorld {WORLD} has been deleted! |
| `worlds.world.info.animals` | §7动物: §f{VALUE} | §7Animals: §f{VALUE} |
| `worlds.world.info.auto_unload` | §7无人时自动卸载: §f{VALUE} | §7Auto-unload when empty: §f{VALUE} |
| `worlds.world.info.blocked` | §7已禁止: §f{VALUE} | §7Blocked: §f{VALUE} |
| `worlds.world.info.difficulty` | §7难度: §f{VALUE} | §7Difficulty: §f{VALUE} |
| `worlds.world.info.displayname` | §7显示名称: §f{VALUE} | §7Display Name: §f{VALUE} |
| `worlds.world.info.environment` | §7环境: §f{VALUE} | §7Environment: §f{VALUE} |
| `worlds.world.info.header` | §6========== 世界信息 ========== | §6========== World Info ========== |
| `worlds.world.info.hidden` | §7在列表中隐藏: §f{VALUE} | §7Hidden from the list: §f{VALUE} |
| `worlds.world.info.locked` | §7已锁定: §f{VALUE} | §7Locked: §f{VALUE} |
| `worlds.world.info.monsters` | §7怪物: §f{VALUE} | §7Monsters: §f{VALUE} |
| `worlds.world.info.name` | §7名称: §f{VALUE} | §7Name: §f{VALUE} |
| `worlds.world.info.players` | §7玩家数: §f{VALUE} | §7Players: §f{VALUE} |
| `worlds.world.info.protect_break` | §7禁止破坏方块: §f{VALUE} | §7Block breaking protected: §f{VALUE} |
| `worlds.world.info.protect_explosion` | §7禁止爆炸破坏: §f{VALUE} | §7Explosions protected: §f{VALUE} |
| `worlds.world.info.protect_interact` | §7禁止交互: §f{VALUE} | §7Interaction protected: §f{VALUE} |
| `worlds.world.info.protect_place` | §7禁止放置方块: §f{VALUE} | §7Block placing protected: §f{VALUE} |
| `worlds.world.info.pvp` | §7PVP: §f{VALUE} | §7PVP: §f{VALUE} |
| `worlds.world.info.seed` | §7种子: §f{VALUE} | §7Seed: §f{VALUE} |
| `worlds.world.info.weather` | §7天气: §f{VALUE} | §7Weather: §f{VALUE} |
| `worlds.world.list.header` | §6世界列表（共 {COUNT} 个）： | §6World List ({COUNT} total): |
| `worlds.world.list.item` | §7- §f{NAME} §7（{PLAYERS} 名玩家） | §7- §f{NAME} §7({PLAYERS} players) |
| `worlds.world.load.failed` | §c加载世界失败！ | §cFailed to load the world! |
| `worlds.world.load.success` | §a世界 {WORLD} 已加载！ | §aWorld {WORLD} has been loaded! |
| `worlds.world.not_found` | §c世界 {WORLD} 不存在！ | §cWorld {WORLD} does not exist! |
| `worlds.world.protect.disabled` | §e已禁用世界 {WORLD} 的所有保护 | §eAll protection disabled for world {WORLD} |
| `worlds.world.protect.enabled` | §a已为世界 {WORLD} 启用完整保护 | §aFull protection enabled for world {WORLD} |
| `worlds.world.set.invalid_icon` | §c未知的物品 '{VALUE}'：图标必须是物品名，例如 GRASS_BLOCK。 | §cUnknown item '{VALUE}': the icon must be an item name, such as GRASS_BLOCK. |
| `worlds.world.set.invalid_option` | §c无效的选项！可用：pvp、monsters、animals、weather、hidden、locked、blocked、autoUnload、protectBreak、protectPlace、protectInteract、protectExplosion、displayname、description、icon、difficulty | §cInvalid option! Use: pvp, monsters, animals, weather, hidden, locked, blocked, autoUnload, protectBreak, protectPlace, protectInteract, protectExplosion, displayname, description, icon, difficulty |
| `worlds.world.set.success` | §a已将世界 {WORLD} 的 {OPTION} 设置为 {VALUE} | §aSet {OPTION} = {VALUE} for world {WORLD} |
| `worlds.world.setspawn.success` | §a已设置世界 {WORLD} 的出生点 | §aSpawn point set for world {WORLD} |
| `worlds.world.tp.disabled` | §c此命令的传送功能已被禁用！ | §cTeleporting to worlds via this command is disabled! |
| `worlds.world.unload.default` | §c无法卸载默认世界！ | §cCannot unload the default world! |
| `worlds.world.unload.failed` | §c卸载世界失败！ | §cFailed to unload the world! |
| `worlds.world.unload.success` | §e世界 {WORLD} 已卸载 | §eWorld {WORLD} has been unloaded |
| `worlds.worlds_enabled` | §aUltiWorlds 已启用！ | §aUltiWorlds has been enabled! |
