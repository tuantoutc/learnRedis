-- KEYS[1]: Tên Redis Stream (VD: "flash_sale:orders:stream")
-- KEYS[2..N]: Danh sách stock key của từng sản phẩm (VD: "flash_sale:stock:1", "flash_sale:stock:5")
-- ARGV[1]: orderId
-- ARGV[2]: userId
-- ARGV[3]: chuỗi items để đẩy vào Stream (VD: "1:2,5:1")
-- ARGV[4..M]: Danh sách quantity tương ứng với KEYS[2..N]

local itemCount = #KEYS - 1

-- BƯỚC 1: KIỂM TRA TOÀN BỘ (không trừ gì cả ở bước này)
for i = 1, itemCount do
    local stockKey = KEYS[i + 1]
    local qty = tonumber(ARGV[i + 3])
    local stockStr = redis.call('GET', stockKey)

    if not stockStr then
        return -1 -- Có sản phẩm chưa mở bán
    end

    local stock = tonumber(stockStr)
    if stock <= 0 then
        return -2 -- Có sản phẩm đã hết sạch hàng
    end
    if stock < qty then
        return -3 -- Có sản phẩm không đủ số lượng
    end
end

-- BƯỚC 2: KHI TẤT CẢ ĐỀU ĐỦ -> MỚI BẮT ĐẦU TRỪ KHO
for i = 1, itemCount do
    local stockKey = KEYS[i + 1]
    local qty = tonumber(ARGV[i + 3])
    redis.call('DECRBY', stockKey, qty)
end

-- BƯỚC 3: ĐẨY 1 MESSAGE DUY NHẤT VÀO STREAM CHO CẢ ĐƠN HÀNG
redis.call('XADD', KEYS[1], 'MAXLEN', '~', 100000, '*',
        'orderId', ARGV[1],
        'userId', ARGV[2],
        'items', ARGV[3]
)

return 1 -- Thành công
