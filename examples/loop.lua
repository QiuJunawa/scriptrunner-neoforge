-- 循环与条件演示：全部用原生 Lua 写法，没有自定义循环语法。

-- for：每 10 tick 向右转 10 度，转一整圈
for i = 1, 36 do
    rot(10, 0)
    wait(10)
end

-- while + 局部变量：重复发三条聊天
local n = 0
while n < 3 do
    chat("loop " .. n)
    n = n + 1
    wait(20)
end

-- 函数：封装一段重复动作
function punch()
    left()
    wait(5)
end

for i = 1, 3 do
    punch()
end
