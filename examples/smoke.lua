-- 冒烟测试：依次触发各类 API，观察聊天框消息、音效与询问弹窗。
-- 运行：/sr run smoke.lua
-- 说明：移动/跳跃时长很短，左右键只是空挥，不会主动破坏方块或乱点界面。

info("=== smoke 开始 ===")

-- 查询玩家状态
local p = player()
log("player", p.x, p.y, p.z, "health", p.health, "level", p.level)
info("血量", p.health, "等级", p.level, "快捷槽", p.slot)

-- 音效：别名、注册表键名、自定义音调
sound("xp")
sleep(0.25)
sound("levelup")
sleep(0.25)
sound("entity.experience_orb.pickup", 1.0, 1.5)
sleep(0.25)

-- 槽位与视角
slot(0)
look(p.yaw, p.pitch)
rot(0, 0)
wait(2)

-- 按键 / 移动 / 跳跃（短时长，避免走远）
key("sneak")
wait(2)
move("forward", 0.2)
jump(0.2)
wait(2)

-- 世界动作（空挥，不保证命中目标）
left()
right()
wait(2)

-- 世界查询
local blocks = findBlocks(4)
info("附近方块", #blocks)
local ents = findEntities(8)
info("附近实体", #ents)

-- 界面状态与背包（背包写日志）
info("当前界面", hasScreen() and screenTitle() or "无")
log("inventory", inventory())

-- 阻塞询问：回车返回字符串，Esc 返回空串
local ans = ask("[点此作答] smoke：随便输入一点东西")
info("你回答：", ans)

sound("pickup")
info("=== smoke 结束 ===")
