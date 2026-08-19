package com.trongphan.flashsale_api.repository;


import com.trongphan.flashsale_api.ContainersConfig;
import com.trongphan.flashsale_api.dto.response.ProductResponse;
import com.trongphan.flashsale_api.entity.Product;
import com.trongphan.flashsale_api.service.ProductService;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@SpringBootTest
@Import(ContainersConfig.class)
public class ProductServiceTest {

    @Autowired
    private ProductService productService;

    @Autowired
    private ProductRepository productRepository;

    @Test
    @Transactional
    public void testGetProducts_withFinalSort() {
        for (int i = 0; i < 4; i++) {
            Product saveProduct = new Product();
            saveProduct.setPrice(BigDecimal.ONE);
            saveProduct.setName("Laptop %" + i);
            productRepository.save(saveProduct);
        }

        PageRequest pageRequestOne = PageRequest.of(0, 2, Sort.by(Sort.Direction.DESC, "price"));
        PageRequest pageRequestTwo = PageRequest.of(1, 2, Sort.by(Sort.Direction.DESC, "price"));

        List<Long> listIdInPageOne = productService.getProducts("Laptop", BigDecimal.ONE, BigDecimal.TWO, pageRequestOne).stream().map(ProductResponse::getId).toList();
        List<Long> listIdInPageTwo = productService.getProducts("Laptop", BigDecimal.ONE, BigDecimal.TWO, pageRequestTwo).stream().map(ProductResponse::getId).toList();

        boolean isNotDuplicateRow = listIdInPageOne.stream().anyMatch(listIdInPageTwo::contains);
        Assertions.assertFalse(isNotDuplicateRow);
    }
}
