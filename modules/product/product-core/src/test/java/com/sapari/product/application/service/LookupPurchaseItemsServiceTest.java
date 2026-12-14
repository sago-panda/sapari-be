package com.sapari.product.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import com.sapari.product.command.LookupPurchaseItemsCommand;
import com.sapari.product.domain.model.combination.CombinationKey;
import com.sapari.product.domain.model.combination.ProductOptionCombination;
import com.sapari.product.domain.model.combination.Stock;
import com.sapari.product.domain.model.product.OptionValueLabel;
import com.sapari.product.domain.model.product.ProductPurchaseInfo;
import com.sapari.product.domain.model.product.ProductStatus;
import com.sapari.product.domain.repository.combination.ProductOptionCombinationRepository;
import com.sapari.product.domain.repository.product.ProductRepository;
import com.sapari.product.view.PurchaseItemView;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
@DisplayName("LookupPurchaseItemsService")
class LookupPurchaseItemsServiceTest {

    private static final UUID PRODUCT_ID = UUID.fromString("00000000-0000-0000-0000-0000000000ff");
    private static final UUID SELLER_ID = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID COMBO_ID = UUID.fromString("00000000-0000-0000-0000-0000000000d1");
    private static final UUID COLOR_RED = UUID.fromString("00000000-0000-0000-0000-000000000021");
    private static final UUID SIZE_M = UUID.fromString("00000000-0000-0000-0000-000000000012");

    @Mock
    private ProductRepository productRepository;

    @Mock
    private ProductOptionCombinationRepository combinationRepository;

    @InjectMocks
    private LookupPurchaseItemsService service;

    @Test
    @DisplayName("판매 중인 상품의 조합은 현재 가격·가용 재고·옵션 표시와 함께 구매 가능으로 돌려준다")
    void onSaleCombination() {
        // 옵션값 순서는 사이즈 → 색상이지만, 표시는 옵션 타입 순서(색상 0, 사이즈 1)를 따른다
        given(combinationRepository.findAllById(List.of(COMBO_ID)))
                .willReturn(List.of(combination(true, 10, 3, List.of(SIZE_M, COLOR_RED))));
        given(productRepository.findPurchaseInfos(List.of(PRODUCT_ID)))
                .willReturn(List.of(info(ProductStatus.ON_SALE, false)));
        given(productRepository.findOptionValueLabels(List.of(SIZE_M, COLOR_RED)))
                .willReturn(List.of(
                        new OptionValueLabel(SIZE_M, "사이즈", 1, "M"),
                        new OptionValueLabel(COLOR_RED, "색상", 0, "빨강")));

        List<PurchaseItemView> views = service.lookup(new LookupPurchaseItemsCommand(List.of(COMBO_ID)));

        assertThat(views).containsExactly(new PurchaseItemView(
                COMBO_ID, PRODUCT_ID, SELLER_ID, "반팔 티셔츠", "thumb.jpg", "색상:빨강/사이즈:M",
                25000, 7, true));
    }

    @Test
    @DisplayName("옵션이 없는 상품의 기본 조합은 옵션 표시가 빈 문자열이다")
    void defaultCombination() {
        given(combinationRepository.findAllById(List.of(COMBO_ID)))
                .willReturn(List.of(combination(true, 5, 0, List.of())));
        given(productRepository.findPurchaseInfos(List.of(PRODUCT_ID)))
                .willReturn(List.of(info(ProductStatus.ON_SALE, false)));
        given(productRepository.findOptionValueLabels(List.of())).willReturn(List.of());

        List<PurchaseItemView> views = service.lookup(new LookupPurchaseItemsCommand(List.of(COMBO_ID)));

        assertThat(views).singleElement()
                .satisfies(view -> assertThat(view.optionLabel()).isEmpty());
    }

    @ParameterizedTest
    @EnumSource(value = ProductStatus.class, names = "ON_SALE", mode = EnumSource.Mode.EXCLUDE)
    @DisplayName("판매 중이 아닌 상품의 조합은 구매 불가다")
    void notOnSale(ProductStatus status) {
        given(combinationRepository.findAllById(List.of(COMBO_ID)))
                .willReturn(List.of(combination(true, 5, 0, List.of())));
        given(productRepository.findPurchaseInfos(List.of(PRODUCT_ID)))
                .willReturn(List.of(info(status, false)));
        given(productRepository.findOptionValueLabels(List.of())).willReturn(List.of());

        assertThat(service.lookup(new LookupPurchaseItemsCommand(List.of(COMBO_ID))))
                .singleElement()
                .satisfies(view -> assertThat(view.purchasable()).isFalse());
    }

    @Test
    @DisplayName("삭제된 상품의 조합은 구매 불가다")
    void deletedProduct() {
        given(combinationRepository.findAllById(List.of(COMBO_ID)))
                .willReturn(List.of(combination(true, 5, 0, List.of())));
        given(productRepository.findPurchaseInfos(List.of(PRODUCT_ID)))
                .willReturn(List.of(info(ProductStatus.ON_SALE, true)));
        given(productRepository.findOptionValueLabels(List.of())).willReturn(List.of());

        assertThat(service.lookup(new LookupPurchaseItemsCommand(List.of(COMBO_ID))))
                .singleElement()
                .satisfies(view -> assertThat(view.purchasable()).isFalse());
    }

    @Test
    @DisplayName("단종된 조합은 구매 불가다")
    void discontinuedCombination() {
        given(combinationRepository.findAllById(List.of(COMBO_ID)))
                .willReturn(List.of(combination(false, 5, 0, List.of())));
        given(productRepository.findPurchaseInfos(List.of(PRODUCT_ID)))
                .willReturn(List.of(info(ProductStatus.ON_SALE, false)));
        given(productRepository.findOptionValueLabels(List.of())).willReturn(List.of());

        assertThat(service.lookup(new LookupPurchaseItemsCommand(List.of(COMBO_ID))))
                .singleElement()
                .satisfies(view -> assertThat(view.purchasable()).isFalse());
    }

    @Test
    @DisplayName("없는 조합 id는 응답에서 빠진다")
    void unknownCombination() {
        UUID unknown = UUID.fromString("00000000-0000-0000-0000-0000000000d9");
        given(combinationRepository.findAllById(List.of(unknown))).willReturn(List.of());
        given(productRepository.findPurchaseInfos(List.of())).willReturn(List.of());
        given(productRepository.findOptionValueLabels(List.of())).willReturn(List.of());

        assertThat(service.lookup(new LookupPurchaseItemsCommand(List.of(unknown)))).isEmpty();
    }

    private static ProductOptionCombination combination(boolean available, int stock, int reserved,
                                                        List<UUID> optionValueIds) {
        return ProductOptionCombination.builder()
                .id(COMBO_ID)
                .productId(PRODUCT_ID)
                .combinationKey(CombinationKey.of(optionValueIds.isEmpty() ? CombinationKey.DEFAULT : "k"))
                .price(25000)
                .stock(Stock.of(stock, reserved))
                .isAvailable(available)
                .optionValueIds(optionValueIds)
                .build();
    }

    private static ProductPurchaseInfo info(ProductStatus status, boolean deleted) {
        return new ProductPurchaseInfo(PRODUCT_ID, SELLER_ID, "반팔 티셔츠", status, deleted, "thumb.jpg");
    }
}
