# Script Runner 脚本编写文档（Lua）

面向脚本作者：怎么写 `.lua` 脚本、引擎按什么规则执行、每个全局函数的签名与返回值。
所有 API 均对照模组源码注册实现，未列出的函数不存在。

- 模组：纯客户端，NeoForge 1.21.1 / Java 21
- 脚本语言：Lua（LuaJ 3.0.1），循环、条件、变量、函数、表均为原生 Lua 写法
- 脚本目录：`<游戏目录>/config/scriptrunner/`，后缀 `.lua`

---

## 一、运行命令

聊天框输入（`/scriptrunner` 与 `/sr` 等价）：

| 命令 | 作用 |
|---|---|
| `/sr run <file>` | 加载 `config/scriptrunner/<file>.lua` 并运行；也接受绝对路径 |
| `/sr stop` | 中止当前脚本，释放所有按住的按键、停止破坏中的方块 |
| `/sr status` | 查看运行进度（idle / running / asking / holding） |
| `/sr list` | 列出脚本目录下的 `.lua` 文件 |
| `/sr execute <action> <json-args>` | 不运行 Lua 脚本，直接执行一个动作；参数为 JSON 对象 |
| `/sr answer` | 打开当前待作答的输入框（也可点聊天里的 `[点此作答]`） |
| `/sr help` | 在聊天里打印 API 速览 |

同一时刻只跑一个脚本；启动新脚本会先中止上一个并释放其占用的按键。

### 1.1 `/sr execute` 单动作直调

`execute` 用于从命令行或桥接端点直接触发一个动作，不需要先加载 `.lua` 文件。第二个参数是 JSON 对象：

```text
/sr execute chat {"message":"hello bridge"}
/sr execute look {"yaw":120,"pitch":30}
/sr execute slot {"slot":2}
/sr execute holdKey {"key":"jump","ticks":20}
/sr execute move {"direction":"forward","seconds":0.5}
```

第一版支持的动作名与 Lua API 对应：`chat`、`command`、`info`、`sound`、`slot`、`look`、`rot`、`left`、`right`、`holdLeft`、`key`、`holdKey`、`releaseKey`、`move`、`jump`、`wait`。GUI 动作、查询动作和 Lua 导出函数调用暂不通过 `execute` 暴露。

---

## 二、执行规则（先读这一节）

### 2.1 协程模型

脚本整体跑在一个 **Lua 协程** 里：

1. 调用任意**动作函数**（如 `right()`、`slot(0)`、`lookBlock(...)`）时，函数只把这条动作的参数记到一个待执行槽里，然后 `yield` 挂起协程，**不在此时改游戏状态**。
2. runner 在**客户端 tick 线程**取出这条动作执行，完成后再 `resume` 协程，取下一条。
3. 因此脚本代码是“按顺序写”的，但每条动作真正生效的时机是在后续 tick 里，而不是函数调用的瞬间。

### 2.2 tick 节奏与持有型动作

游戏按 20 TPS 运行，**1 tick = 0.05 秒，20 tick = 1 秒**。

每个客户端 tick，runner 推进一次：

- **普通动作**（命令、聊天、视角、点击、单次按键、选槽位、GUI 操作、查询等）：一个 tick 执行一条，不额外占 tick。
- **持有型动作**（`wait` / `holdKey` / `holdLeft` / `move` / `jump`）：进入持有状态并占用指定 tick 数；占用期间**不取新动作**，倒计时结束后才恢复推进。
- 单次按键 `key(name)` 在按下的下一个 tick 自动释放，不需要手动 `releaseKey`。

> 想让两次操作之间留出反应时间，必须显式写 `wait(ticks)` 或 `sleep(seconds)`；两个动作紧挨写不会自动停顿。

### 2.3 时间换算

| 写法 | 单位 | 换算 / 钳制 |
|---|---|---|
| `wait(ticks)` | tick | 直接按 tick 等待；参数最小 0，默认 1 |
| `sleep(seconds)` | 秒 | `round(秒 × 20)` 转 tick；结果钳制在 1..200 |
| `move(dir, seconds)` | 秒 | 同上换算成移动 tick；默认 0.25 秒 |
| `jump(seconds)` | 秒 | 同上；默认 0.5 秒 |
| `holdKey(name, ticks)` | tick | 默认 20 tick，最小 1 |
| `holdLeft(ticks)` | tick | 默认 20 tick，最小 1 |

### 2.4 `ask()` 阻塞作答

`ask(...)` 会**挂起协程**等待玩家输入：

- 聊天框显示问题文案，后跟青色可点击 `[点此作答]`；点击打开输入框。
- 回车后，输入内容作为 `ask()` 的**返回值**继续执行；按 Esc 返回**空串** `""`。
- `ask()` 永远返回字符串；取数字用 `tonumber(ask(...))`，解析失败给默认值：
  ```lua
  local n = tonumber(ask("点多少次？")) or 1
  ```
- 问题文案可省略；空问题显示“你有一个待回答的空问题”。
- 等待作答期间 runner 暂停推进，不执行后续动作。

### 2.5 查询是快照

`player()` / `findBlocks()` / `findEntities()` / `inventory()` / `guiSlots()` / `guiButtons()` 等读到的是**该查询动作被执行那一刻**的世界/界面状态。后续动作才逐条生效，所以查询结果反映不了“动作执行之后”的最新状态。需要最新状态时，在动作之后再次查询。

### 2.6 中止与异常

- 调用 `stop()`、玩家退世界、脚本 Lua 报错、或执行 `/sr stop`：脚本中止，仍按住的按键全部松开，破坏中的方块停止。
- Lua 运行时异常会记进日志并中止脚本；常见原因是调用未定义函数、对 `nil` 取字段、参数类型不对。

### 2.7 线程与状态边界

- 游戏状态（视角、槽位、点击、移动、GUI）只在客户端线程的动作执行阶段修改；协程里只做参数记录与 Lua 计算。
- 纯客户端模组，不注册任何服务端内容；`command` / `chat` 才会向服务器发包，其余动作（`info` / `sound` / 视角 / 点击 / GUI / 查询）都只作用于本地客户端。

---

## 三、Lua 基础提示

- 局部变量：`local x = 1`；表：`local t = { 1, 2, 3 }`、`local p = { x = 0, y = 0 }`。
- 循环：`for i = 1, #t do ... end`、`for k, v in pairs(t) do ... end`；也支持 `while` / `repeat`。
- 条件：`if ... then ... elseif ... else ... end`。
- 函数：`local function name(args) ... end`。
- 字符串与数字拼接：`"pos: " .. x .. "," .. y`；数字转字符串用 `tostring`，字符串转数字用 `tonumber`。
- 表长度：`#t`；数组成员从 `1` 开始编号。

---

## 四、动作 API 参考

签名中 `?` 表示可选参数。

### 4.1 消息、交互与音效

| 调用 | 说明 |
|---|---|
| `command(cmd)` | 发送服务器命令，开头 `/` 可有可无 |
| `chat(msg)` | 发送普通聊天消息（**会发给服务器**） |
| `info(...)` | **本地**聊天框显示消息，不发包；多个参数以空格拼接，数字/字符串均可 |
| `ask(...)` | 阻塞作答，返回输入字符串（Esc 返回空串）；详见 2.4 |
| `sound(name, volume?, pitch?)` | 本地播放音效，不发包；`volume` / `pitch` 默认 1.0 |
| `log(...)` | 把参数拼进模组日志，调试用，不显示在聊天框 |

### 4.2 视角

| 调用 | 说明 |
|---|---|
| `look(yaw, pitch?)` | 绝对转向；缺省的俯仰角保持不变（传 `NaN` 等价保留） |
| `rot(dYaw, dPitch?)` | 相对转向增量，在当前视角上叠加 |
| `lookBlock(x, y, z, face?)` | 看向世界绝对坐标的方块中心 |
| `lookBlockRel(dx, dy, dz, face?)` | 相对玩家脚位看向方块 |
| `lookEntity(name?, type?)` | 看向最近的匹配实体；`name` 匹配显示名包含，`type` 匹配实体类型 |

`face` 可选值：`up` / `down` / `north` / `south` / `east` / `west`；传入未知值视为不使用面偏移。

### 4.3 鼠标与槽位

| 调用 | 说明 |
|---|---|
| `slot(0..8)` | 选中快捷栏槽位（**内部索引 0..8**） |
| `left()` | 左键：攻击准星命中实体 → 破坏命中方块 → 空挥 |
| `right()` | 右键：与命中实体交互 / 对命中方块使用 / 空手使用 |
| `holdLeft(ticks)` | 长按左键 N tick（持续破坏/攻击），结束自动松开 |
| `key(name)` | 单次按下按键，下一 tick 自动释放 |
| `holdKey(name, ticks)` | 按住按键 N tick，结束自动释放 |
| `releaseKey(name)` | 立即释放某个按住的按键 |

鼠标按键编号：`0` = 左键，`1` = 右键。

### 4.4 移动与时序

| 调用 | 说明 |
|---|---|
| `move(dir, seconds)` | 朝 `forward` / `back` / `left` / `right` 移动指定秒数 |
| `jump(seconds)` | 按住跳跃指定秒数 |
| `wait(ticks)` | 等待 N tick |
| `sleep(seconds)` | 等待指定秒数，内部换算 tick |
| `stop()` | 立即终止脚本 |

### 4.5 GUI / 窗口级动作

动作执行时从**当前打开的屏幕**实时取坐标；没有屏幕时这些动作被跳过。容器槽位按**左上 → 右下**（先按行、再按列）排序，序号从 **1** 开始。

| 调用 | 说明 |
|---|---|
| `guiSlot(n, button?)` | 点击第 n 个容器槽位；`button` 0=左 1=右，默认 0 |
| `guiHoverSlot(n)` | 仅把鼠标移到第 n 个槽位（高亮） |
| `guiButton(text, button?)` | 点击文字**包含** `text` 的第一个按钮（忽略大小写） |
| `guiHoverButton(text)` | 把鼠标移到匹配按钮上 |
| `guiMove(x, y)` | 鼠标移动到 GUI（缩放后）坐标 |
| `guiClick(x, y, button?)` | 在绝对 GUI 坐标点击 |
| `guiKey(name)` | 向当前屏幕注入一次按键 |

> 两套槽位编号不要混：世界快捷栏用 `slot(0..8)`；容器界面用 `guiSlot(n)`，序号 1..9（内部自动 -1）。
> 没有打开屏幕时，`left()/right()/key()` 走世界内攻击/使用/按键；有屏幕时自动改走屏幕的点击/按键路由，左右键与键盘也能作用于界面。

---

## 五、查询 API

| 调用 | 返回 |
|---|---|
| `player()` | 表：`x, y, z, yaw, pitch, health, maxHealth, food, level, slot` |
| `findBlocks(radius, filter?)` | 数组表，每项 `{x, y, z, name, dist}`；`filter` 匹配方块 id 或显示名；半径钳制 1..12，最多返回 20 个，按距离升序 |
| `findEntities(radius, filter?)` | 数组表，每项 `{name, type, x, y, z, dist}`；半径钳制 1..16，最多 20 个 |
| `inventory()` | 表：槽位号(0..35) → `{name, count}`，空槽位不出现在表里 |
| `hasScreen()` | 布尔，当前是否打开了屏幕 |
| `screenTitle()` | 当前屏幕标题字符串，无屏幕返回空串 |
| `guiSlots()` | 当前容器槽位数组，每项 `{index, x, y, name, count}`（排序后） |
| `guiButtons()` | 当前屏幕按钮数组，每项 `{text, x, y, w, h}` |

示例：

```lua
local me = player()
info("我站在", me.x, me.y, me.z, "血量", me.health)

local logs = findBlocks(10, "log")
for i = 1, #logs do
    lookBlock(logs[i].x, logs[i].y, logs[i].z)
    holdLeft(60)
    wait(5)
end
```

---

## 六、按键名

### 6.1 世界内按键（`key` / `holdKey` / `releaseKey`）

| 标准名 | 别名 | 绑定 |
|---|---|---|
| `attack` | `leftclick` `mouseleft` `lmb` | 攻击键 |
| `use` | `rightclick` `mouseright` `rmb` | 使用键 |
| `jump` | `space` `spacebar` | 跳跃 |
| `sneak` | `shift` `crouch` | 潜行 |
| `sprint` | — | 疾跑 |
| `inventory` | `e` `inv` | 物品栏 |
| `drop` | `q` | 丢弃 |
| `forward` | `w` `up` | 前进 |
| `back` | `s` `down` | 后退 |
| `left` | `a` | 左移 |
| `right` | `d` | 右移 |
| `swapoffhand` | `f` `offhand` | 副手切换 |
| `pickitem` | `middleclick` `mmb` | 拾取方块 |
| `chat` | `t` | 聊天 |

### 6.2 屏幕内按键（`guiKey`）

`esc` / `enter`(return, confirm) / `tab` / `space`(spacebar) / `backspace` / `shift` / `ctrl`(control) / `alt` / 方向键 `left` `right` `up` `down` / 字母 `a`–`z` / 数字 `0`–`9`；也接受单个原始字符。

---

## 七、音效名（`sound`）

先匹配内置别名，再按注册表键名解析：

| 别名 | 对应音效 |
|---|---|
| `xp` `orb` `experience` `experienceorb` | 经验球拾取 |
| `levelup` `level` `level_up` | 升级 |
| `anvil` `anviluse` | 铁砧使用 |
| `pickup` `item` `itempickup` | 物品拾取 |

否则传注册表键名，如 `entity.experience_orb.pickup` 或带命名空间 `minecraft:entity.experience_orb.pickup`；解析不到会记一条警告，不报错。

---

## 八、编写注意事项

1. **停顿要显式写**：动作之间不会自动等待；需要反应/动画时间就补 `wait`。
2. **查询别指望动作后的结果**：快照在查询那一刻定型（见 2.5）。
3. **槽位编号分清**：`slot` 用 0..8，`guiSlot` 用 1..9。
4. **方向与坐标**：`lookBlock` 用世界绝对坐标，`lookBlockRel` 用相对玩家脚位的偏移；俯视顶面交互时传 `face "up"`。
5. **发包动作**：只有 `command`、`chat` 发给服务器；`info`、`sound` 等均为本地。
6. **资源释放**：脚本结束或中止会自动松开按键、停止破坏；不要依赖手动收尾去释放一直按住的键。
7. **数值兜底**：`ask` 返回字符串，参与计算前先 `tonumber` 并给默认值。

---

## 九、最小示例

```lua
-- 询问挖几个原木，逐个看向并挖掉最近的原木
local count = tonumber(ask("挖几个原木？")) or 3

local logs = findBlocks(10, "log")
for i = 1, math.min(count, #logs) do
    lookBlock(logs[i].x, logs[i].y, logs[i].z)
    holdLeft(60)
    wait(5)
end

sound("levelup")
info("挖完了")
```

更多完整片段见 `examples/` 目录：`demo.lua`、`ask.lua`、`smoke.lua`、`mining.lua`、`loop.lua`、`gui.lua`、`pots.lua`。
