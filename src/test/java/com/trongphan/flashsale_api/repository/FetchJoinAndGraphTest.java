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
        Long orphanId = productRepository.save(orphan).getId();

        List<Product> viaFetchJoin = productRepository.findAllWithCategory();
        List<Product> viaGraph = productRepository.findAllWithCategoryGraph();

        assertThat(viaFetchJoin).extracting(Product::getId)
                .as("JOIN FETCH = inner join -> product khong co category bi DROP")
                .doesNotContain(orphanId);

        assertThat(viaGraph).extracting(Product::getId)
                .as("@EntityGraph = left outer join -> product khong co category duoc GIU")
                .contains(orphanId);

        assertThat(viaGraph).extracting(Product::getId)
                .containsAll(viaFetchJoin.stream().map(Product::getId).toList());
    }
}
