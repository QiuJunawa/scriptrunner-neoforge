# Script Runner（NeoForge 1.21.1 · Lua 脚本）

纯客户端模组：运行一个 **Lua 脚本**来驱动 Minecraft 客户端——执行命令、看向方块/实体、左右键、切换快捷槽位、按住按键、移动、跳跃、等待。循环、条件、变量、函数全部用原生 Lua 写法，没有自研指令语言。

> 脚本编写与执行规则详见 [SCRIPTING.md](SCRIPTING.md)。

## 构建

- Minecraft `1.21.1`，NeoForge `21.1.267`，Java `21`，Gradle `8.10+`。
- 脚本引擎：`org.luaj:luaj-jse:3.0.1`（纯 Java 实现，Jar-in-Jar 打进模组 jar）。
- IDEA 导入后执行 `gradlew build`，产物在 `build/libs/`。

## 运行指令

进世界后在聊天框输入（`/scriptrunner` 与 `/sr` 等价）：

| 指令 | 作用 |
|---|---|
| `/sr run <file>` | 加载 `config/scriptrunner/<file>.lua` 并运行（也接受绝对路径） |
| `/sr stop` | 中止当前脚本，释放所有按住的按键/破坏中的方块 |
| `/sr status` | 查看运行进度 |
| `/sr list` | 列出脚本目录下的 `.lua` 文件 |
| `/sr execute <action> <json-args>` | 不运行 Lua 脚本，直接执行一个动作；参数为 JSON 对象 |
| `/sr help` | 在聊天里打印 API 帮助 |

脚本目录：`<游戏目录>/config/scriptrunner/`，把 `.lua` 脚本放进去即可。

## 执行模型

脚本跑在一个 Lua 协程里：调用动作函数会把动作交给 runner 并挂起协程，runner 在客户端 tick 线程逐条执行，完成后再恢复协程取下一条。`wait` / `move` / `jump` / `holdLeft` / `holdKey` 占用指定 tick 数，期间不阻塞主线程。`ask()` 挂起协程等待玩家在输入框里作答，答案回灌后继续。

> 注意：`player()` / `findBlocks()` / `findEntities()` / `inventory()` 读到的是**该查询被执行那一刻**的世界状态；动作在之后才逐条执行，所以拿不到“动作执行之后”的最新结果。

## 动作 API

| Lua 调用 | 说明 |
|---|---|
| `command(cmd)` | 发送服务器命令，开头的 `/` 可有可无 |
| `chat(msg)` | 发送普通聊天消息（**会发给服务器**） |
| `info(...)` | 在**本地**聊天框显示消息，不发给服务器；参数可为数字/字符串，多个参数空格拼接 |
| `ask(...)` | **阻塞**暂停脚本，聊天框出现问题消息与可点击的 `[点此作答]`；点击打开输入框，回车返回输入字符串（Esc 取消返回空串），问题可省略（空问题显示“你有一个待回答的空问题”）；取数字用 `tonumber(ask(...))`；同时播放经验球提示音 |
| `sound(name, volume?, pitch?)` | 本地播放音效，不发服务器；`name` 可用别名（`xp`/`levelup`/`anvil`/`pickup`）或注册表键名（如 `entity.experience_orb.pickup`）；音量、音调可选，默认 1.0 |
| `slot(0..8)` | 选中快捷栏槽位 |
| `look(yaw, pitch?)` | 绝对转向；缺省的俯仰角保持不变 |
| `rot(dYaw, dPitch?)` | 相对转向增量 |
| `lookBlock(x, y, z, face?)` | 看向方块中心；`face` 可选 `up/down/north/south/east/west` |
| `lookBlockRel(dx, dy, dz, face?)` | 相对玩家脚位看向方块 |
| `lookEntity(name?, type?)` | 看向最近的匹配实体；`name` 匹配显示名包含，`type` 如 `zombie`、`cow` |
| `left()` | 左键：攻击准星命中的实体 → 破坏命中的方块 → 空挥 |
| `right()` | 右键：与命中实体交互 / 对命中方块使用 / 空手使用 |
| `holdLeft(ticks)` | 长按左键 N tick（持续破坏/攻击），结束自动松开 |
| `key(name)` | 单次按下，下一 tick 自动释放 |
| `holdKey(name, ticks)` | 按住某个按键 N tick，结束自动释放 |
| `releaseKey(name)` | 立即释放某个按键 |
| `move(dir, seconds)` | 朝 `forward/back/left/right` 移动指定秒数 |
| `jump(seconds)` | 按住跳跃指定秒数 |
| `wait(ticks)` | 等待 N tick（20 tick = 1 秒） |
| `sleep(seconds)` | 等待指定秒数，内部换算成 tick |
| `stop()` | 终止脚本 |

## GUI / 窗口级 API

动作执行时从**当前打开的屏幕**实时取坐标；屏幕没打开时这些动作会被跳过。槽位按左上 → 右下排序，序号从 1 开始。

| Lua 调用 | 说明 |
|---|---|
| `guiSlot(n, button?)` | 点击第 n 个容器槽位；`button` 0=左 1=右，默认 0 |
| `guiHoverSlot(n)` | 仅把鼠标移到第 n 个槽位（高亮） |
| `guiButton(text, button?)` | 点击文字包含 `text` 的第一个按钮（如“回到游戏”） |
| `guiHoverButton(text)` | 把鼠标移到匹配按钮上 |
| `guiMove(x, y)` | 鼠标移动到 GUI 坐标 |
| `guiClick(x, y, button?)` | 在绝对 GUI 坐标点击 |
| `guiKey(name)` | 向当前屏幕注入一次按键（`esc/enter/tab/space/shift/ctrl/alt/方向键/a-z/0-9`） |

无屏幕时，`left()/right()/key()` 走世界内攻击/使用/按键；有屏幕时自动改走 `screen.mouseClicked` / `screen.keyPressed`，即左右键与键盘也能作用于整个游戏窗口的界面。

## 查询 API

| Lua 调用 | 返回 |
|---|---|
| `player()` | 表：`x, y, z, yaw, pitch, health, maxHealth, food, level, slot` |
| `findBlocks(radius, filter?)` | 数组表，每项 `{x, y, z, name, dist}`；`filter` 匹配方块 id 或显示名 |
| `findEntities(radius, filter?)` | 数组表，每项 `{name, type, x, y, z, dist}` |
| `inventory()` | 表：槽位号 → `{name, count}` |
| `hasScreen()` | 当前是否打开了屏幕 |
| `screenTitle()` | 当前屏幕标题，无屏幕返回空串 |
| `guiSlots()` | 当前容器槽位数组，每项 `{index, x, y, name, count}`（排序后） |
| `guiButtons()` | 当前屏幕按钮数组，每项 `{text, x, y, w, h}` |
| `log(...)` | 把参数拼进模组日志（调试用） |

## 按键名

`attack` / `use` / `jump` / `sneak` / `sprint` / `inventory` / `drop` / `forward` / `back` / `left` / `right` / `swapoffhand` / `pickitem` / `chat`；
别名：`w` `a` `s` `d` `space` `shift` `e` `q` `f` `t` `mouseleft` `mouseright` 等（见 `KeyBindings.java`）。

## 示例

见 `examples/demo.lua`、`examples/ask.lua`、`examples/smoke.lua`、`examples/mining.lua`、`examples/loop.lua`、`examples/gui.lua`、`examples/pots.lua`。

```lua
-- 转一整圈，每 10 tick 转 10 度
for i = 1, 36 do
    rot(10, 0)
    wait(10)
end

-- 挖最近的原木
local logs = findBlocks(10, "log")
for i = 1, #logs do
    lookBlock(logs[i].x, logs[i].y, logs[i].z)
    holdLeft(60)
    wait(5)
end
```

## 实现要点

- 动作在客户端 tick 线程执行（`ClientTickEvent.Post`），状态机逐动作推进，持有型动作（等待/移动/跳跃/长按）占用指定 tick 数。
- 右键实体走 `MultiPlayerGameMode#interact`；右键方块走 `useItemOn`；左键走 `attack` / `attackBlock`。
- 移动通过替换玩家输入对象（`AgentInput extends KeyboardInput`）实现，脚本结束后恢复原版输入。
- GUI 操作直接调用当前 `Screen` 的 `mouseMoved` / `mouseClicked` / `keyPressed`；容器槽位从 `menu.slots` 按坐标排序后暴露，按钮遍历 `children()` 按文字匹配。
- 脚本异常、退世界、`/sr stop` 都会释放仍按住的按键并停止破坏方块，避免卡键。
- 纯客户端模组，不注册任何服务端内容。
