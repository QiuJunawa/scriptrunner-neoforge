-- 挖半径 10 格内最近的原木：先查方块表，再逐个看向并长按左键。
-- 注意：查询读到的是脚本启动瞬间的世界状态，动作在之后才逐条执行。

local logs = findBlocks(10, "log")
log("found", #logs, "matching blocks")

for i = 1, #logs do
    local b = logs[i]
    lookBlock(b.x, b.y, b.z)   -- 看向该方块中心
    holdLeft(60)               -- 长按左键最多 60 tick
    wait(5)
end

command("say mining done")
