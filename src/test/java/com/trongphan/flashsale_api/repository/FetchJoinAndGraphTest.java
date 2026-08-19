package com.trongphan.flashsale_api.repository;

import com.trongphan.flashsale_api.ContainersConfig;
import com.trongphan.flashsale_api.entity.Product;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.AssertionsForInterfaceTypes.assertThat;

@SpringBootTest
@Import(ContainersConfig.class)
public class FetchJoinAndGraphTest {

    @Autowired
    private ProductRepository productRepository;

    @Test
    @Transactional
    public void fetchJoin_dropsProductWithoutCategory_butEntityGraphKeepsIt() {
        Product orphan = new Product();
        orphan.setName("No Category Product");
        orphan.setPrice(BigDecimal.valueOf(100));
        orphan.setStock(10);
        productRepository.save(orphan);

        List<Product> viaFetchJoin = productRepository.findAllWithCategory();
        List<Product> viaGraph = productRepository.findAllWithCategoryGraph();

        assertThat(viaGraph).hasSize(viaFetchJoin.size() + 1);
    }
}
