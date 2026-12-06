-- 基础演示：进游戏后 /sr run demo.lua
-- 脚本只负责编排动作，动作由客户端逐 tick 执行，不会卡死游戏。

chat("hello from lua")
command("say script started")

slot(0)                 -- 选中快捷栏第 1 格（0..8）
look(0, 0)              -- 绝对转向：yaw=0, pitch=0
wait(10)                -- 等待 10 tick（20 tick = 1 秒）

right()                 -- 右键：交互 / 使用物品
left()                  -- 左键：攻击准星目标或挥砍
sleep(0.5)              -- 等待 0.5 秒

local p = player()
log("position", p.x, p.y, p.z, "health", p.health)

info("本地提示，不会发给服务器", p.health)   -- info(...): 仅显示在本地聊天框

local answer = ask("准备开始下一步？")      -- ask(...): 阻塞弹窗输入，回车返回字符串
info("你回答：", answer)
local n = tonumber(ask("输入一个数字：")) or 0  -- 数字用 tonumber() 转换
info("数字 =", n)
