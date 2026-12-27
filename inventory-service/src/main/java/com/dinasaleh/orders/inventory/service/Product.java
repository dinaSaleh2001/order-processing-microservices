package com.dinasaleh.orders.inventory.service;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** The stock of one product: what can still be sold, and what is held for unpaid orders. */
@Entity
@Table(name = "products")
public class Product {

    @Id
    private String sku;

    @Column(nullable = false, updatable = false)
    private String name;

    @Column(nullable = false)
    private int available;

    @Column(nullable = false)
    private int reserved;

    /** For JPA only. */
    protected Product() {
    }

    public Product(String sku, String name, int available) {
        this.sku = sku;
        this.name = name;
        this.available = available;
    }

    public boolean canReserve(int quantity) {
        return quantity <= available;
    }

    public void reserve(int quantity) {
        if (!canReserve(quantity)) {
            throw new IllegalStateException("Not enough stock for " + sku);
        }
        available -= quantity;
        reserved += quantity;
    }

    /** The order was not paid: the stock can be sold again. */
    public void release(int quantity) {
        takeFromReserved(quantity);
        available += quantity;
    }

    /** The order was paid: the stock leaves the warehouse. */
    public void commit(int quantity) {
        takeFromReserved(quantity);
    }

    private void takeFromReserved(int quantity) {
        if (quantity > reserved) {
            throw new IllegalStateException("Only " + reserved + " reserved for " + sku);
        }
        reserved -= quantity;
    }

    public String getSku() {
        return sku;
    }

    public String getName() {
        return name;
    }

    public int getAvailable() {
        return available;
    }

    public int getReserved() {
        return reserved;
    }
}
