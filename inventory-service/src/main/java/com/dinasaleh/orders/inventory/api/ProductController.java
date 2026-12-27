package com.dinasaleh.orders.inventory.api;

import java.util.List;

import com.dinasaleh.orders.inventory.service.InventoryService;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/products")
public class ProductController {

    private final InventoryService inventoryService;

    public ProductController(InventoryService inventoryService) {
        this.inventoryService = inventoryService;
    }

    @GetMapping
    public List<ProductView> list() {
        return inventoryService.findAll().stream().map(ProductView::of).toList();
    }
}
