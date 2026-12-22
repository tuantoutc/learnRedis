package com.example.testredis.service;

import java.util.Map;

public interface InventoryService {

    void decreaseStockBatch(Map<Long, Integer> productQtyMap);
}
