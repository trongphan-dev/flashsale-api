package com.trongphan.flashsale_api.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.trongphan.flashsale_api.dto.request.ProductRequest;
import com.trongphan.flashsale_api.dto.response.ProductResponse;
import com.trongphan.flashsale_api.entity.Product;
import com.trongphan.flashsale_api.exception.ResourceNotFoundException;
import com.trongphan.flashsale_api.service.ProductService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ProductController.class)
public class ProductControllerTest {
    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private ProductService productService;

    @Test
    public void getProduct_whenExits_return200WithName() throws Exception {
        ProductResponse response = ProductResponse.builder()
                .id(1L)
                .name("iPhone")
                .price(new BigDecimal("999"))
                .build();
        when(productService.getProductDetails(1L)).thenReturn(response);

        mockMvc.perform(get("/api/v1/products/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("iPhone"));
    }

    @Test
    public void getProduct_idIsNotExits_throwNotFoundException() throws Exception {
        when(productService.getProductDetails(1L)).thenThrow(ResourceNotFoundException.class);

        mockMvc.perform(get("/api/v1/products/1"))
                .andExpect(status().isNotFound());
    }

    @Test
    void createProduct_whenNameMissing_returns400WithMessage() throws Exception {
        mockMvc.perform(post("/api/v1/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(ProductRequest.builder().name("").build())))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createProduct_whenValid_returns201() throws Exception {
        ProductRequest request = ProductRequest.builder()
                .name("iPhone")
                .price(new BigDecimal("999"))
                .build();

        Product response = new Product();
        response.setId(1L);
        response.setName("iPhone");
        response.setPrice(new BigDecimal("999"));

        when(productService.create(any(Product.class))).thenReturn(response);

        mockMvc.perform(post("/api/v1/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1));
    }
}
