-- 森罗物语：批量右键面前的一锅锅。
-- 顺序：槽位在外层批量处理 —— 先切到某个槽位，对所有锅各右键一次，
--       再切下一个槽位，重复同一套锅。
--
-- 用法：
--   1. 把 POTS 里的坐标换成你面前每个锅的实际 x y z（手写列表，不做方块识别）。
--   2. SLOTS 是快捷栏槽位顺序（1..9 对应游戏里第 1..9 格），按你的需求改。
--   3. 锅里若是顶面交互，把 lookBlock 最后一个参数改成 "up"。

-- 槽位顺序：1, 2, 3, 3, 3, 3, 3, 4（脚本内部会转成 0..8）
local SLOTS = { 1, 2, 3, 3, 3, 3, 3, 4 }

-- 锅的坐标列表：一行一个 {x=..., y=..., z=...}
local POTS = {
    { x = 0, y = 0, z = 0 },  -- 示例：第 1 个锅，换成实际坐标
    { x = 1, y = 0, z = 0 },  -- 示例：第 2 个锅
    -- { x = 2, y = 0, z = 0 },
}

-- 每个槽位：先选中，再逐个锅看向并右键
for si = 1, #SLOTS do
    local slotNo = SLOTS[si]
    slot(slotNo - 1)          -- 表内 1..9 习惯写法，API 槽位索引是 0..8
    wait(2)                   -- 等槽位切换落定

    for pi = 1, #POTS do
        local pot = POTS[pi]
        lookBlock(pot.x, pot.y, pot.z)   -- 看向锅；顶面交互可写 lookBlock(pot.x, pot.y, pot.z, "up")
        wait(2)
        right()                            -- 右键锅
        wait(5)                            -- 等交互响应，按需调大
    end
end

command("say pots done")
