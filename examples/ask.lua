-- 阻塞式询问：脚本暂停，弹出输入框；回车后答案作为返回值继续执行。
-- ask() 始终返回字符串；需要数字时用 tonumber() 转换。Esc 取消返回空串。

local name = ask("你叫什么名字？")
info("你输入的名字：", name)

local count = tonumber(ask("挖几个原木？")) or 1
info("数量 =", count)

for i = 1, count do
    log("第", i, "次")
    wait(5)
end

ask() -- 也可以不带问题文本，仅弹出输入框
