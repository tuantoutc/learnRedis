package com.example.testredis.service.impl;

import com.example.testredis.domain.dto.request.OrderItemRequest;
import com.example.testredis.domain.dto.request.OrderRequest;
import com.example.testredis.domain.dto.response.SaleOrderSimpleResponse;
import com.example.testredis.domain.entity.ProductEntity;
import com.example.testredis.repository.ProductRepository;
import com.example.testredis.service.FlashSaleService;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;


@Service
@RequiredArgsConstructor
@Slf4j
public class FlashSaleServiceImpl implements FlashSaleService {

    public static final String STOCK_KEY_PREFIX = "flash_sale:stock:";
    public static final String ORDER_STREAM_KEY = "flash_sale:orders:stream";

    // Khai báo prefix key Idempotency
    private static final String IDEM_KEY_PREFIX = "flash_sale:idem:";

    private final ProductRepository productRepository;
    private final StringRedisTemplate stringRedisTemplate;

    // Lớp 1 (Local Cache): Đánh dấu sản phẩm đã hết hàng ngay trên RAM để chặn request thừa
    private final Map<Long, Boolean> soldOutMap = new ConcurrentHashMap<>();

    // Đối tượng chứa Lua Script, Spring sẽ tự cache bằng mã SHA1 (chạy EVALSHA rất nhanh)
    private DefaultRedisScript<Long> flashSaleStreamScript;

    @PostConstruct
    public void initScript() {
        flashSaleStreamScript = new DefaultRedisScript<>();
        flashSaleStreamScript.setLocation(new ClassPathResource("scripts/flash_sale_stream.lua"));
        flashSaleStreamScript.setResultType(Long.class);
    }

//    @Override
//    public FlashSaleResponse sale(FlashSaleRequest request) {
//
//        // Set key lock different lock read cache ProductServiceImpl ("lock:product:" vs "lock:flash-sale")
//        String lockKey = "lock:flash-sale:product" + request.productId();
//        RLock lock = redissonClient.getLock(lockKey);
//        boolean isLocked = false;
//        try{
//            // wait max 5 seconds to get lock
//            // note: Dont send leaseTime ( or sent -1) to active Watchdog auto reset lock if db low processing
//            isLocked = lock.tryLock(5, TimeUnit.SECONDS);
//            if(!isLocked){
//                return new FlashSaleResponse(
//                        request,
//                        "Hệ thống đang bận xử lý đơn hàng khác, vui lòng thử lại sau",
//                        LocalDateTime.now()
//                );
//            }
//            // 2.Open Transaction in LOCK
//            FlashSaleResponse flashSaleResponse = transactionTemplate.execute(status -> {
//                // read latest stock vale  from db
//                ProductEntity productEntity = productRepository.findById(request.productId())
//                        .orElse(null);
//                if(productEntity == null){
//                    return new FlashSaleResponse(request, "Không có sản phẩm này trong dữ liệu", LocalDateTime.now());
//                }
//                if(productEntity.getStock() <= 0) {
//                    return new FlashSaleResponse(request, "Không mua được gì cả do hết hàng", LocalDateTime.now());
//                }
//                // send notify when stock <  request quantity
//                if(request.quantity() > productEntity.getStock()) {
//                    return new FlashSaleResponse(
//                            request,
//                            "Kho chỉ còn" + productEntity.getStock() + " sản phẩm, không đủ số lượng bạn đặt",
//                            LocalDateTime.now());
//                }
//                long newStock = productEntity.getStock() - request.quantity();
//                productEntity.setStock(newStock);
//                productRepository.save(productEntity);
//                return new FlashSaleResponse(
//                        request,
//                        "Da mua thanh cong",
//                        LocalDateTime.now()
//                );
//            });
//
//            //3 Transaction had committed -> process clean cache ( safe because get lock all time)
//            evictProductCache(request.productId());
//            return flashSaleResponse;
//        } catch (InterruptedException e) {
//            Thread.currentThread().interrupt();
//            log.error("Luồng mua hàng bị ngắt quãng cho productId={}", request.productId(), e);
//            return new FlashSaleResponse(request, "Lỗi hệ thống khi xử lý giao dịch", LocalDateTime.now());
//        }
//        finally {
//            // 4. Chỉ nhả lock sau khi DB đã commit và Cache đã được dọn dẹp
//            if (isLocked && lock.isHeldByCurrentThread()) {
//                lock.unlock();
//            }
//        }
//
//    }

    @Override
    public SaleOrderSimpleResponse sale(OrderRequest request, String idempotencyKey) {

        // Dùng luôn idempotencyKey làm orderId (mã đơn hàng duy nhất)
        String orderId = idempotencyKey;
        String idemKey = IDEM_KEY_PREFIX + orderId;

        // 1. Chặn bấm đúp trên Redis (tốn 1 byte giá trị "1", tự xóa sau 10 phút)
        Boolean isFirst = stringRedisTemplate.opsForValue()
                .setIfAbsent(idemKey, "1", Duration.ofMinutes(10));
        if (Boolean.FALSE.equals(isFirst)) {
            return new SaleOrderSimpleResponse(
                    request.customerName(),
                    "Yêu cầu đã được ghi nhận (Mã đơn: " + orderId + "), vui lòng đợi kết quả",
                    LocalDateTime.now()
            );
        }

        // 2. Gom nhóm các dòng sản phẩm trùng nhau (VD: dòng 1 mua SP A sl 1, dòng 2 mua SP A sl 2 -> SP A sl 3)
        Map<Long, Integer> productQtyMap = request.items().stream()
                .collect(Collectors.toMap(
                        OrderItemRequest::productId,
                        OrderItemRequest::quantity,
                        Integer::sum
                ));

        // 3. Chặn nhanh trên RAM nếu bất kỳ sản phẩm nào trong đơn đã hết sạch hàng
        for (Long productId : productQtyMap.keySet()) {
            if (Boolean.TRUE.equals(soldOutMap.get(productId))) {
                stringRedisTemplate.delete(idemKey); // Xóa idemKey để user chọn SP khác hoặc thử lại được
                return new SaleOrderSimpleResponse(
                        request.customerName(),
                        "Sản phẩm ID " + productId + " đã hết hàng",
                        LocalDateTime.now()
                );
            }
        }

        // 4. Chuẩn bị KEYS và ARGV khớp với flash_sale_stream.lua
        // KEYS[1]: ORDER_STREAM_KEY
        // KEYS[2..N]: flash_sale:stock:{productId}
        List<String> keys = new ArrayList<>();
        keys.add(ORDER_STREAM_KEY);

        // ARGV[1]: orderId, ARGV[2]: userId (nếu OrderRequest chưa có userId thì tạm dùng customerName hoặc thêm field userId vào OrderRequest)
        // ARGV[3]: items chuỗi gọn "1:2,5:1"
        // ARGV[4..M]: quantity tương ứng từng productId
        List<String> args = new ArrayList<>();
        args.add(orderId);
        args.add(String.valueOf(request.userId())); // Đổi thành request.customerPhone() hoặc thêm field userId vào OrderRequest nếu báo lỗi

        List<String> itemPairs = new ArrayList<>();
        List<String> qtyArgs = new ArrayList<>();

        for (Map.Entry<Long, Integer> entry : productQtyMap.entrySet()) {
            Long productId = entry.getKey();
            Integer qty = entry.getValue();

            keys.add(STOCK_KEY_PREFIX + productId);
            itemPairs.add(productId + ":" + qty);
            qtyArgs.add(String.valueOf(qty));
        }

        String itemsPayload = String.join(",", itemPairs);
        args.add(itemsPayload);
        args.addAll(qtyArgs);

        // 5. Thực thi Lua Script nguyên tử
        long result = stringRedisTemplate.execute(
                flashSaleStreamScript,
                keys,
                args.toArray()
        );

        // 6. Xử lý mã trả về từ Lua Script
        if (result == -1L) {
            stringRedisTemplate.delete(idemKey);
            return new SaleOrderSimpleResponse(request.customerName(), "Có sản phẩm chưa mở bán Flash Sale", LocalDateTime.now());
        }
        if (result == -2L) {
            stringRedisTemplate.delete(idemKey);
            return new SaleOrderSimpleResponse(request.customerName(), "Có sản phẩm đã hết sạch hàng", LocalDateTime.now());
        }
        if (result == -3L) {
            stringRedisTemplate.delete(idemKey);
            return new SaleOrderSimpleResponse(request.customerName(), "Kho không đủ số lượng bạn đặt", LocalDateTime.now());
        }

        // 7. Sửa lại đúng kiểu trả về SaleOrderSimpleResponse
        return new SaleOrderSimpleResponse(
                request.customerName(),
                "Đặt hàng thành công (Mã đơn: " + orderId + "), đang xử lý",
                LocalDateTime.now()
        );
    }

    /**
     * Gọi API này trước khi bắt đầu Flash Sale để nạp tồn kho từ DB lên Redis
     */
    @Override
    public String resetStockFlashSale(Long productId) {
        ProductEntity product = productRepository.findById(productId)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy sản phẩm ID: " + productId));

        stringRedisTemplate.opsForValue().set(
                STOCK_KEY_PREFIX + productId,
                String.valueOf(product.getStock()),
                Duration.ofHours(2) // Hoặc Duration.ofMinutes(30), tùy thời lượng Flash Sale)
        );

        // Xóa cờ hết hàng trên RAM để mở bán lại
        soldOutMap.remove(productId);

        log.info("[FlashSale] Đã nạp tồn kho productId={} với stock={} lên Redis", productId, product.getStock());
        return "Đã nạp " + product.getStock() + " sản phẩm lên Redis";
    }
}
