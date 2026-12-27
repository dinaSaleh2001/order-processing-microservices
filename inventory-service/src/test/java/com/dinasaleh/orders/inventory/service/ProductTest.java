package com.dinasaleh.orders.inventory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class ProductTest {

    private final Product product = new Product("MOUSE-001", "Mouse", 5);

    @Test
    void movesStockToReservedAndBack() {
        product.reserve(5);
        assertThat(product.getAvailable()).isZero();
        assertThat(product.getReserved()).isEqualTo(5);

        product.release(5);
        assertThat(product.getAvailable()).isEqualTo(5);
        assertThat(product.getReserved()).isZero();
    }

    @Test
    void removesCommittedStockForGood() {
        product.reserve(2);
        product.commit(2);

        assertThat(product.getAvailable()).isEqualTo(3);
        assertThat(product.getReserved()).isZero();
    }

    @Test
    void refusesToReserveMoreThanIsAvailable() {
        assertThat(product.canReserve(6)).isFalse();
        assertThatThrownBy(() -> product.reserve(6)).isInstanceOf(IllegalStateException.class);
        assertThat(product.getAvailable()).isEqualTo(5);
    }

    @Test
    void refusesToReleaseWhatWasNeverReserved() {
        assertThatThrownBy(() -> product.release(1)).isInstanceOf(IllegalStateException.class);
    }
}
