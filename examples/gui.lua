-- GUI / 窗口级操作演示：打开背包后点击槽位与按钮。
-- 注意：槽位/按钮坐标是动作执行那一刻从当前屏幕读取的，
-- 所以这类动作要等相应屏幕已经打开后再入队。

-- 打开背包（无屏幕时走游戏按键映射）
key("inventory")
wait(10)

-- 调试：此时屏幕槽位数量（查询读的是脚本启动瞬间状态，仅供参考）
local slots = guiSlots()
log("slots visible:", #slots)

-- 点击第 1 个槽位（左键，左上 → 右下排序）
guiSlot(1)
wait(5)

-- 右键点击第 2 个槽位
guiSlot(2, 1)
wait(5)

-- 点击文字包含 "Close" 的按钮（如关闭按钮）
guiButton("Close")
wait(5)

-- 绝对坐标点击 GUI 上的某个位置（0=左键，1=右键）
-- guiClick(100, 200, 0)

-- 向当前屏幕注入一个回车按键
guiKey("enter")
