package com.sapari.product.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;

import com.sapari.common.page.CursorCodec;
import com.sapari.common.page.CursorPage;
import com.sapari.common.page.InvalidCursorException;
import com.sapari.product.command.GetOnSaleProductsCommand;
import com.sapari.product.command.ProductSort;
import com.sapari.product.domain.exception.CategoryNotFoundException;
import com.sapari.product.domain.model.category.Category;
import com.sapari.product.domain.model.product.ProductCard;
import com.sapari.product.domain.model.product.ProductListOrder;
import com.sapari.product.domain.model.product.ProductListPosition;
import com.sapari.product.domain.model.product.ProductListQuery;
import com.sapari.product.domain.repository.category.CategoryRepository;
import com.sapari.product.domain.repository.product.ProductRepository;
import com.sapari.product.view.ProductCardView;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
@DisplayName("GetOnSaleProductsService")
class GetOnSaleProductsServiceTest {

    private static final UUID SELLER_ID = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID LAST_ID = UUID.fromString("00000000-0000-0000-0000-0000000000f1");
    /** 마이크로초 자릿수까지 있는 등록 일시 — DB timestamptz 정밀도와 같다. */
    private static final Instant CREATED_AT = Instant.parse("2026-12-01T10:15:30.123456Z");

    @Mock
    private ProductRepository productRepository;

    @Mock
    private CategoryRepository categoryRepository;

    @InjectMocks
    private GetOnSaleProductsService service;

    /** 활성 카테고리 노드. path 는 루트부터의 id 라벨(ltree)이다. */
    private static Category active(long id, Long parentId, String path) {
        return Category.builder()
                .id(id).parentId(parentId).path(path).name("c" + id)
                .depth((short) path.split("\\.").length).sortOrder(1).isActive(true)
                .build();
    }

    private static ProductCard card(UUID id, Integer minPrice, Instant createdAt) {
        return new ProductCard(id, SELLER_ID, "p", 50_000, minPrice, minPrice != null, 0, null, null, createdAt);
    }

    private ProductListQuery capturedQuery() {
        ArgumentCaptor<ProductListQuery> captor = ArgumentCaptor.forClass(ProductListQuery.class);
        then(productRepository).should(atLeastOnce()).findOnSaleCards(captor.capture());
        return captor.getValue();
    }

    static Stream<Arguments> sortsAndExpectedPositions() {
        return Stream.of(
                Arguments.of(ProductSort.LATEST, 12_000, ProductListOrder.LATEST,
                        new ProductListPosition.Latest(CREATED_AT, LAST_ID)),
                Arguments.of(ProductSort.PRICE_ASC, 12_000, ProductListOrder.PRICE_ASC,
                        new ProductListPosition.Price(12_000, LAST_ID)),
                Arguments.of(ProductSort.PRICE_ASC, null, ProductListOrder.PRICE_ASC,
                        new ProductListPosition.Price(null, LAST_ID)),
                Arguments.of(ProductSort.PRICE_DESC, 0, ProductListOrder.PRICE_DESC,
                        new ProductListPosition.Price(0, LAST_ID)),
                Arguments.of(ProductSort.PRICE_DESC, null, ProductListOrder.PRICE_DESC,
                        new ProductListPosition.Price(null, LAST_ID)));
    }

    @Test
    @DisplayName("카테고리를 주면 그 카테고리와 활성 하위 카테고리 전부로 조회한다")
    void category_includesActiveDescendants() {
        // 1 ─ 2 ─ 4
        //   └ 3
        // 5 (형제 루트 — 제외)
        given(categoryRepository.findAllActive()).willReturn(List.of(
                active(1, null, "1"), active(5, null, "5"),
                active(2, 1L, "1.2"), active(3, 1L, "1.3"),
                active(4, 2L, "1.2.4")));
        given(productRepository.findOnSaleCards(any())).willReturn(List.of());

        service.get(new GetOnSaleProductsCommand(1L, ProductSort.LATEST, null, null));

        assertThat(capturedQuery().categoryIds()).containsExactlyInAnyOrder(1L, 2L, 3L, 4L);
    }

    @ParameterizedTest(name = "categoryId={0}")
    @ValueSource(longs = {99L, 7L})
    @DisplayName("트리에서 보이지 않는 카테고리(없음·비활성, 비활성 조상 아래)면 404 이고 상품은 조회하지 않는다")
    void hiddenCategory_notFound(long categoryId) {
        // 7 은 활성이지만 조상 6 이 비활성(활성 목록에 없음)이라 트리에서 숨겨진다. 99 는 없거나 비활성이다.
        given(categoryRepository.findAllActive()).willReturn(List.of(
                active(1, null, "1"), active(7, 6L, "1.6.7")));

        assertThatThrownBy(() -> service.get(new GetOnSaleProductsCommand(categoryId, ProductSort.LATEST, null, null)))
                .isInstanceOf(CategoryNotFoundException.class);
        then(productRepository).shouldHaveNoInteractions();
    }

    @ParameterizedTest(name = "{0} 마지막 행 minPrice={1}")
    @MethodSource("sortsAndExpectedPositions")
    @DisplayName("다음 커서를 같은 정렬로 돌려주면 직전 페이지 마지막 행 위치부터 이어 조회한다")
    void nextCursor_resumesAfterLastRow(ProductSort sort, Integer lastMinPrice, ProductListOrder expectedOrder,
                                        ProductListPosition expectedAfter) {
        // size 1 → size + 1 = 2행을 읽어 다음 페이지가 있다고 판정, 첫 행이 마지막 행이 된다
        given(productRepository.findOnSaleCards(any())).willReturn(List.of(
                card(LAST_ID, lastMinPrice, CREATED_AT), card(UUID.randomUUID(), lastMinPrice, CREATED_AT)));
        CursorPage<ProductCardView> first = service.get(new GetOnSaleProductsCommand(null, sort, null, 1));
        assertThat(first.hasNext()).isTrue();

        service.get(new GetOnSaleProductsCommand(null, sort, first.nextCursor(), 1));

        ProductListQuery second = capturedQuery();
        assertThat(second.order()).isEqualTo(expectedOrder);
        assertThat(second.after()).isEqualTo(expectedAfter);
        assertThat(second.limit()).isEqualTo(2);
    }

    @ParameterizedTest(name = "{0} 에 sortKey={1}")
    @CsvSource({
            "PRICE_ASC, L1764584130123456",   // 최신순 커서를 가격순에
            "PRICE_DESC, A12000",             // 오름차순 커서를 내림차순에
            "LATEST, D",                      // 가격 내림차순(품절) 커서를 최신순에
            "PRICE_ASC, A99999999999",        // int 범위를 넘는 가격
            "LATEST, Lnot-a-number",
            "LATEST, L-9223372036854775807",  // DB timestamptz 하한보다 이른 시각
            "LATEST, L-1",                    // epoch 이전 — 서버가 만든 적 없는 위치
            "LATEST, ''"})
    @DisplayName("다른 정렬의 커서나 정렬키가 깨진 커서는 400(InvalidCursorException)이다")
    void foreignOrMalformedCursor_rejected(ProductSort sort, String sortKey) {
        String cursor = CursorCodec.encode(sortKey, LAST_ID.toString());

        assertThatThrownBy(() -> service.get(new GetOnSaleProductsCommand(null, sort, cursor, 10)))
                .isInstanceOf(InvalidCursorException.class);
        then(productRepository).shouldHaveNoInteractions();
    }

    @Test
    @DisplayName("정렬을 생략하면 최신순이고, 품절 카드는 최저가 없이 기본가·품절 표시를 싣는다")
    void defaultLatest_soldOutCardCarriesBasePrice() {
        given(productRepository.findOnSaleCards(any())).willReturn(List.of(card(LAST_ID, null, CREATED_AT)));

        CursorPage<ProductCardView> page = service.get(new GetOnSaleProductsCommand(null, null, null, null));

        assertThat(capturedQuery().order()).isEqualTo(ProductListOrder.LATEST);
        assertThat(capturedQuery().categoryIds()).isNull();
        assertThat(page.hasNext()).isFalse();
        assertThat(page.content()).singleElement().satisfies(view -> {
            assertThat(view.productId()).isEqualTo(LAST_ID);
            assertThat(view.sellerId()).isEqualTo(SELLER_ID);
            assertThat(view.minPrice()).isNull();
            assertThat(view.hasStock()).isFalse();
            assertThat(view.basePrice()).isEqualTo(50_000);
        });
    }
}
