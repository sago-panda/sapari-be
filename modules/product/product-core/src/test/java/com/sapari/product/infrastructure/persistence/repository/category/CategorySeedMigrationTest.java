package com.sapari.product.infrastructure.persistence.repository.category;

import static org.assertj.core.api.Assertions.assertThat;

import com.sapari.product.support.AbstractRepositoryIntegrationTest;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 초기 카테고리 트리 마이그레이션({@code V202612131500__seed_category_tree.sql}) 검증. id 를 라벨로 쓰는 ltree path 를
 * 행마다 따로 채우므로, path·depth·parent 가 서로 맞는지와 4단계 상한을 실제 Postgres 에서 고정한다.
 */
@DisplayName("초기 카테고리 트리 마이그레이션")
class CategorySeedMigrationTest extends AbstractRepositoryIntegrationTest {

    @PersistenceContext
    EntityManager em;

    private long count(String sql) {
        return ((Number) em.createNativeQuery(sql).getSingleResult()).longValue();
    }

    @Test
    @DisplayName("대분류 10개, 총 190개, 최대 4단계로 들어간다")
    void seedsExpectedShape() {
        assertThat(count("SELECT count(*) FROM product_schema.categories WHERE parent_id IS NULL")).isEqualTo(10);
        assertThat(count("SELECT count(*) FROM product_schema.categories")).isEqualTo(190);
        assertThat(count("SELECT max(depth) FROM product_schema.categories")).isEqualTo(4);
        assertThat(count("SELECT count(*) FROM product_schema.categories WHERE NOT is_active")).isZero();
    }

    @Test
    @DisplayName("path 는 부모 path + 자기 id 이고, depth 는 path 길이와 같다")
    void pathDepthAndParentAgree() {
        assertThat(count("""
                SELECT count(*) FROM product_schema.categories c
                LEFT JOIN product_schema.categories p ON p.id = c.parent_id
                WHERE (c.parent_id IS NULL AND c.path <> text2ltree(c.id::text))
                   OR (c.parent_id IS NOT NULL AND (p.id IS NULL OR c.path <> p.path || c.id::text))
                   OR nlevel(c.path) <> c.depth
                """)).isZero();
    }

    @Test
    @DisplayName("같은 부모 아래 이름이 겹치지 않고, 형제 순서는 1부터 이어진다")
    void siblingsAreUniqueAndOrdered() {
        assertThat(count("""
                SELECT count(*) FROM (
                    SELECT parent_id, name FROM product_schema.categories
                    GROUP BY parent_id, name HAVING count(*) > 1) dup
                """)).isZero();
        @SuppressWarnings("unchecked")
        List<Object[]> gaps = em.createNativeQuery("""
                SELECT parent_id, count(*), max(sort_order) FROM product_schema.categories
                GROUP BY parent_id HAVING count(*) <> max(sort_order) OR min(sort_order) <> 1
                """).getResultList();
        assertThat(gaps).isEmpty();
    }
}
