package com.trongphan.flashsale_api.repository;

import com.trongphan.flashsale_api.ContainersConfig;
import com.trongphan.flashsale_api.entity.Category;
import com.trongphan.flashsale_api.entity.Product;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Measures N+1 with Hibernate Statistics instead of eyeballing SQL logs:
 * findAll() + touching the lazy category fires 1 list query + 1 query per distinct category;
 * findAllWithCategory() (JOIN FETCH) fires exactly 1 query.
 */
@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@Import(ContainersConfig.class)
class ProductNPlusOneTest {

    @Autowired
    private ProductRepository productRepository;

    @PersistenceContext
    private EntityManager em;

    @Test
    @Transactional
    void findAll_withLazyCategory_firesNPlusOneQueries_joinFetchFiresOnlyOne() {
        for (int i = 0; i < 20; i++) {
            Category category = new Category();
            category.setName("Category " + i);
            em.persist(category);

            Product product = new Product();
            product.setName("Product " + i);
            product.setPrice(BigDecimal.valueOf(100));
            product.setStock(10);
            product.setCategory(category);
            em.persist(product);
        }
        em.flush();
        em.clear();

        Statistics stats = em.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        var puUtil = em.getEntityManagerFactory().getPersistenceUnitUtil();

        stats.clear();
        List<Product> lazyProducts = productRepository.findAll();
        long distinctCategories = lazyProducts.stream()
                .map(Product::getCategory)
                .filter(Objects::nonNull)
                .map(puUtil::getIdentifier)
                .distinct()
                .count();
        lazyProducts.stream()
                .map(Product::getCategory)
                .filter(Objects::nonNull)
                .forEach(c -> c.getName());
        long queriesLazy = stats.getPrepareStatementCount();

        em.clear();
        stats.clear();
        List<Product> fetchedProducts = productRepository.findAllWithCategory();
        fetchedProducts.forEach(p -> p.getCategory().getName());
        long queriesJoinFetch = stats.getPrepareStatementCount();

        assertThat(queriesLazy).isEqualTo(1 + distinctCategories);
        assertThat(distinctCategories).isGreaterThanOrEqualTo(20);
        assertThat(queriesJoinFetch).isEqualTo(1);
    }
}
