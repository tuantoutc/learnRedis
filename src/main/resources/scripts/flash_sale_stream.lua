-- KEYS[1]: Key lưu tồn kho sản phẩm. VD: "flash_sale:stock:2"
-- KEYS[2]: Key của Redis Stream chứa hàng đợi đơn hàng. VD: "flash_sale:orders:stream"
-- ARGV[1]: quantity (số lượng khách đặt)
-- ARGV[2]: productId
-- ARGV[3]: userId
-- ARGV[4]: orderId (mã đơn duy nhất để chống xử lý trùng lặp ở Consumer)

-- 1. Kiểm tra xem sản phẩm đã được nạp tồn kho lên Redis chưa
local stockStr = redis.call('GET', KEYS[1])
if not stockStr then
    return -1 -- Chưa khởi tạo kho Flash Sale
end

local stock = tonumber(stockStr)
local qty = tonumber(ARGV[1])

-- 2. Kiểm tra trạng thái tồn kho
if stock <= 0 then
    return -2 -- Đã hết sạch hàng
end

if stock < qty then
    return -3 -- Còn hàng nhưng không đủ số lượng khách đặt
end

-- 3. Trừ kho nguyên tử
local remainingStock = redis.call('DECRBY', KEYS[1], qty)

-- 4. Đẩy đơn hàng vào Redis Stream ngay trong cùng 1 transaction Lua
-- MAXLEN ~ 100000: Tự động cắt bớt tin nhắn cũ nếu Stream vượt quá ~100.000 phần tử để chống tràn RAM Redis
-- '*': Để Redis tự sinh Message ID theo timestamp tăng dần
redis.call('XADD', KEYS[2], 'MAXLEN', '~', 100000, '*',
        'orderId', ARGV[4],
        'productId', ARGV[2],
        'userId', ARGV[3],
        'quantity', ARGV[1]
)

-- 5. Trả về số lượng tồn kho còn lại (>= 0)
return remainingStock