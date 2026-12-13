package com.sapari.product.infrastructure.persistence.repository.product;

import static com.sapari.product.support.ProductFixtures.CATEGORY_1;
import static com.sapari.product.support.ProductFixtures.CATEGORY_2;
import static com.sapari.product.support.ProductFixtures.SELLER_A;
import static org.assertj.core.api.Assertions.assertThat;

import com.sapari.product.domain.model.product.ProductCard;
import com.sapari.product.domain.model.product.ProductListOrder;
import com.sapari.product.domain.model.product.ProductListPosition;
import com.sapari.product.domain.model.product.ProductListQuery;
import com.sapari.product.domain.model.product.ProductStatus;
import com.sapari.product.domain.repository.product.ProductRepository;
import com.sapari.product.support.AbstractRepositoryIntegrationTest;
import com.sapari.product.support.ProductFixtures;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 구매자 상품 목록 조회({@link ProductRepository#findOnSaleCards}) 통합 테스트. 노출 조건·카테고리 필터·정렬별 keyset 이어 읽기를
 * 실제 Postgres 에서 고정한다. 상태·캐시 컬럼은 엔티티로 바꿀 수 없어(updatable=false) 네이티브로 맞춘다.
 */
@DisplayName("구매자 상품 목록 조회 쿼리")
class OnSaleProductCardsQueryTest extends AbstractRepositoryIntegrationTest {

    private static final Long OTHER_CATEGORY = 9999L;
    private static final int MAX_PAGES = 50;
    private static final Instant T0 = Instant.parse("2026-12-01T00:00:00Z");

    @Autowired
    ProductRepository productRepository;

    @PersistenceContext
    EntityManager em;

    /**
     * 상품 하나를 만들고 목록 조건에 걸리는 컬럼을 원하는 값으로 맞춘다. {@code minPrice} null = 품절(캐시 정의 그대로).
     */
    private UUID product(ProductStatus status, Integer minPrice, Instant createdAt) {
        return product(CATEGORY_1, status, minPrice, createdAt);
    }

    private UUID product(Long categoryId, ProductStatus status, Integer minPrice, Instant createdAt) {
        UUID id = productRepository.save(ProductFixtures.minimal(SELLER_A, categoryId)).id();
        em.flush();
        em.createNativeQuery("""
                        UPDATE product_schema.products
                           SET status = :status, min_price = :minPrice, has_stock = :hasStock,
                               created_at = :createdAt, deleted_at = NULL
                         WHERE id = :id""")
                .setParameter("status", status.name())
                .setParameter("minPrice", minPrice)
                .setParameter("hasStock", minPrice != null)
                .setParameter("createdAt", createdAt)
                .setParameter("id", id)
                .executeUpdate();
        return id;
    }

    private void softDelete(UUID id) {
        em.createNativeQuery("UPDATE product_schema.products SET deleted_at = :now WHERE id = :id")
                .setParameter("now", T0)
                .setParameter("id", id)
                .executeUpdate();
    }

    private List<UUID> firstPage(ProductListOrder order) {
        return firstPage(null, order);
    }

    private List<UUID> firstPage(List<Long> categoryIds, ProductListOrder order) {
        em.clear();
        return productRepository.findOnSaleCards(new ProductListQuery(categoryIds, order, null, 100))
                .stream().map(ProductCard::id).toList();
    }

    /**
     * 마지막 행을 다음 위치로 넘기며 pageSize 단위로 끝까지 읽는다(서비스의 size + 1 판정 없이 keyset 만 검증).
     */
    private List<UUID> readAllPages(ProductListOrder order, int pageSize) {
        em.clear();
        List<UUID> collected = new ArrayList<>();
        ProductListPosition after = null;
        for (int guard = 0; guard < MAX_PAGES; guard++) {
            List<ProductCard> page = productRepository.findOnSaleCards(
                    new ProductListQuery(null, order, after, pageSize));
            page.forEach(card -> collected.add(card.id()));
            if (page.size() < pageSize) {
                return collected;
            }
            ProductCard last = page.get(page.size() - 1);
            after = order == ProductListOrder.LATEST
                    ? new ProductListPosition.Latest(last.createdAt(), last.id())
                    : new ProductListPosition.Price(last.minPrice(), last.id());
        }
        throw new AssertionError("페이지가 끝나지 않는다 — keyset 위치가 앞으로 나아가지 않음: " + collected);
    }

    @Test
    @DisplayName("판매 중이고 삭제되지 않은 상품만 최신순으로 나온다")
    void onlyOnSaleNotDeleted_latestFirst() {
        UUID older = product(ProductStatus.ON_SALE, 10_000, T0);
        UUID newer = product(ProductStatus.ON_SALE, 20_000, T0.plusSeconds(60));
        UUID soldOut = product(ProductStatus.ON_SALE, null, T0.plusSeconds(30));
        product(ProductStatus.PENDING_REVIEW, 10_000, T0.plusSeconds(90));
        product(ProductStatus.SUSPENDED, 10_000, T0.plusSeconds(90));
        product(ProductStatus.REJECTED, 10_000, T0.plusSeconds(90));
        softDelete(product(ProductStatus.ON_SALE, 10_000, T0.plusSeconds(90)));

        assertThat(firstPage(ProductListOrder.LATEST)).containsExactly(newer, soldOut, older);
    }

    @Test
    @DisplayName("카테고리를 주면 그 카테고리들에 속한 상품만 나온다")
    void filtersByCategoryIds() {
        UUID inFirst = product(CATEGORY_1, ProductStatus.ON_SALE, 10_000, T0);
        UUID inSecond = product(CATEGORY_2, ProductStatus.ON_SALE, 10_000, T0.plusSeconds(10));
        product(OTHER_CATEGORY, ProductStatus.ON_SALE, 10_000, T0.plusSeconds(20));

        assertThat(firstPage(List.of(CATEGORY_1, CATEGORY_2), ProductListOrder.LATEST))
                .containsExactly(inSecond, inFirst);
    }

    @Test
    @DisplayName("최신순: 등록 시각이 같은 상품이 페이지 경계에 걸려도 빠짐·겹침 없이 이어 읽는다")
    void latest_pagesThroughTies() {
        UUID a = product(ProductStatus.ON_SALE, 10_000, T0);
        UUID b = product(ProductStatus.ON_SALE, 10_000, T0.plusSeconds(10));
        UUID c = product(ProductStatus.ON_SALE, null, T0.plusSeconds(10));
        UUID d = product(ProductStatus.ON_SALE, 10_000, T0.plusSeconds(10));
        UUID e = product(ProductStatus.ON_SALE, 10_000, T0.plusSeconds(20));

        List<UUID> expected = new ArrayList<>(List.of(e));
        expected.addAll(Stream.of(b, c, d).sorted(Comparator.reverseOrder()).toList());   // 동률은 id 내림차순
        expected.add(a);

        assertThat(readAllPages(ProductListOrder.LATEST, 2)).containsExactlyElementsOf(expected);
    }

    @Test
    @DisplayName("가격 오름차순: 최저가 순, 동률은 id 오름차순, 품절은 맨 뒤 — 품절 경계를 넘어도 이어 읽는다")
    void priceAsc_soldOutLast_pagesAcrossBoundary() {
        UUID p30 = product(ProductStatus.ON_SALE, 30_000, T0);
        UUID p10a = product(ProductStatus.ON_SALE, 10_000, T0);
        UUID p10b = product(ProductStatus.ON_SALE, 10_000, T0);
        UUID p20 = product(ProductStatus.ON_SALE, 20_000, T0);
        UUID soldOutA = product(ProductStatus.ON_SALE, null, T0);
        UUID soldOutB = product(ProductStatus.ON_SALE, null, T0);

        List<UUID> expected = new ArrayList<>(Stream.of(p10a, p10b).sorted().toList());
        expected.add(p20);
        expected.add(p30);
        expected.addAll(Stream.of(soldOutA, soldOutB).sorted().toList());

        assertThat(firstPage(ProductListOrder.PRICE_ASC)).containsExactlyElementsOf(expected);
        assertThat(readAllPages(ProductListOrder.PRICE_ASC, 2)).containsExactlyElementsOf(expected);
        assertThat(readAllPages(ProductListOrder.PRICE_ASC, 3)).containsExactlyElementsOf(expected);
    }

    @Test
    @DisplayName("가격 내림차순: 최저가 높은 순, 동률은 id 내림차순, 품절은 맨 뒤 — 품절 경계를 넘어도 이어 읽는다")
    void priceDesc_soldOutLast_pagesAcrossBoundary() {
        UUID p10 = product(ProductStatus.ON_SALE, 10_000, T0);
        UUID p30a = product(ProductStatus.ON_SALE, 30_000, T0);
        UUID p30b = product(ProductStatus.ON_SALE, 30_000, T0);
        UUID p20 = product(ProductStatus.ON_SALE, 20_000, T0);
        UUID soldOutA = product(ProductStatus.ON_SALE, null, T0);
        UUID soldOutB = product(ProductStatus.ON_SALE, null, T0);

        List<UUID> expected = new ArrayList<>(Stream.of(p30a, p30b).sorted(Comparator.reverseOrder()).toList());
        expected.add(p20);
        expected.add(p10);
        expected.addAll(Stream.of(soldOutA, soldOutB).sorted(Comparator.reverseOrder()).toList());

        assertThat(firstPage(ProductListOrder.PRICE_DESC)).containsExactlyElementsOf(expected);
        assertThat(readAllPages(ProductListOrder.PRICE_DESC, 2)).containsExactlyElementsOf(expected);
        assertThat(readAllPages(ProductListOrder.PRICE_DESC, 3)).containsExactlyElementsOf(expected);
    }
}
