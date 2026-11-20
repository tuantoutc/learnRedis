package com.example.testredis.service.impl;

import com.example.testredis.domain.entity.ProductEntity;
import com.example.testredis.domain.record.FlashSaleRequest;
import com.example.testredis.domain.record.FlashSaleResponse;
import com.example.testredis.repository.ProductRepository;
import com.example.testredis.service.FlashSaleService;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;


@Service
@RequiredArgsConstructor
@Slf4j
public class FlashSaleServiceImpl implements FlashSaleService {

    public static final String STOCK_KEY_PREFIX = "flash_sale:stock:";
    public static final String ORDER_STREAM_KEY = "flash_sale:orders:stream";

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
    public FlashSaleResponse sale(FlashSaleRequest request) {
        Long productId = request.productId();

        // 1. Chặn ngay trên RAM nếu sản phẩm đã hết sạch hàng (tốn 0ms mạng)
        if (Boolean.TRUE.equals(soldOutMap.get(productId))) {
            return new FlashSaleResponse(request, "Sản phẩm đã hết hàng", LocalDateTime.now());
        }

        // 2. Tạo mã đơn hàng duy nhất và gọi Lua Script (Trừ kho + XADD vào Stream nguyên tử)
        String orderId = UUID.randomUUID().toString();
        String stockKey = STOCK_KEY_PREFIX + productId;

        long result = stringRedisTemplate.execute(
                flashSaleStreamScript,
                Arrays.asList(stockKey, ORDER_STREAM_KEY), // KEYS[1], KEYS[2]
                String.valueOf(request.quantity()),        // ARGV[1]
                String.valueOf(productId),                 // ARGV[2]
                String.valueOf(request.userId()),          // ARGV[3]
                orderId                                    // ARGV[4]
        );

        // 3. Xử lý mã trả về từ Lua Script
        if (result == -1L) {
            return new FlashSaleResponse(request, "Sản phẩm chưa mở bán Flash Sale", LocalDateTime.now());
        }
        if (result == -2L) {
            soldOutMap.put(productId, true); // Bật cờ hết hàng trên RAM
            return new FlashSaleResponse(request, "Không mua được gì cả do hết hàng", LocalDateTime.now());
        }
        if (result == -3L) {
            // KHÔNG bật soldOutMap ở đây vì kho vẫn còn ít hàng cho người đặt số lượng nhỏ hơn
            return new FlashSaleResponse(request, "Kho không đủ số lượng bạn đặt", LocalDateTime.now());
        }

        // Nếu tồn kho vừa về đúng 0 -> bật cờ hết hàng ngay lập tức
        if (result == 0L) {
            soldOutMap.put(productId, true);
        }

        // 4. Trả kết quả ngay lập tức, việc ghi DB sẽ do Consumer chạy nền xử lý
        return new FlashSaleResponse(
                request,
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
                String.valueOf(product.getStock())
        );

        // Xóa cờ hết hàng trên RAM để mở bán lại
        soldOutMap.remove(productId);

        log.info("[FlashSale] Đã nạp tồn kho productId={} với stock={} lên Redis", productId, product.getStock());
        return "Đã nạp " + product.getStock() + " sản phẩm lên Redis";
    }
}
