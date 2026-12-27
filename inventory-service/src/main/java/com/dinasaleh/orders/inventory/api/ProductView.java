package com.dinasaleh.orders.inventory.api;

import com.dinasaleh.orders.inventory.service.Product;

public record ProductView(String sku, String name, int available, int reserved) {

    static ProductView of(Product product) {
        return new ProductView(product.getSku(), product.getName(), product.getAvailable(), product.getReserved());
    }
}
