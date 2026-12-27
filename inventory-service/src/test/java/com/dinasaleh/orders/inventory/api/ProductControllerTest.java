package com.dinasaleh.orders.inventory.api;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import com.dinasaleh.orders.inventory.service.InventoryService;
import com.dinasaleh.orders.inventory.service.Product;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(ProductController.class)
class ProductControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private InventoryService inventoryService;

    @Test
    void listsTheStock() throws Exception {
        when(inventoryService.findAll()).thenReturn(List.of(new Product("MOUSE-001", "Mouse", 100)));

        mockMvc.perform(get("/api/v1/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].sku").value("MOUSE-001"))
                .andExpect(jsonPath("$[0].available").value(100))
                .andExpect(jsonPath("$[0].reserved").value(0));
    }
}
