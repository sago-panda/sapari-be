package com.sapari.product.application.service;

import com.sapari.product.command.LookupPurchaseItemsCommand;
import com.sapari.product.domain.model.combination.ProductOptionCombination;
import com.sapari.product.domain.model.product.OptionValueLabel;
import com.sapari.product.domain.model.product.ProductPurchaseInfo;
import com.sapari.product.domain.model.product.ProductStatus;
import com.sapari.product.domain.repository.combination.ProductOptionCombinationRepository;
import com.sapari.product.domain.repository.product.ProductRepository;
import com.sapari.product.port.LookupPurchaseItemsUseCase;
import com.sapari.product.view.PurchaseItemView;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 구매 대상 조합 일괄 조회. 조합 → 상품 요약 → 옵션값 이름을 각각 한 쿼리로 모아 조립한다(라인 수와 무관하게 쿼리 3개).
 */
@Service
@RequiredArgsConstructor
public class LookupPurchaseItemsService implements LookupPurchaseItemsUseCase {

    private final ProductRepository productRepository;
    private final ProductOptionCombinationRepository combinationRepository;

    @Override
    @Transactional(readOnly = true)
    public List<PurchaseItemView> lookup(LookupPurchaseItemsCommand command) {
        List<ProductOptionCombination> combinations = combinationRepository.findAllById(command.combinationIds());

        Map<UUID, ProductPurchaseInfo> products = productRepository.findPurchaseInfos(
                        combinations.stream().map(ProductOptionCombination::productId).distinct().toList())
                .stream()
                .collect(Collectors.toMap(ProductPurchaseInfo::productId, Function.identity()));
        Map<UUID, OptionValueLabel> labels = productRepository.findOptionValueLabels(
                        combinations.stream().flatMap(c -> c.optionValueIds().stream()).distinct().toList())
                .stream()
                .collect(Collectors.toMap(OptionValueLabel::optionValueId, Function.identity()));

        return combinations.stream()
                .filter(c -> products.containsKey(c.productId()))
                .map(c -> toView(c, products.get(c.productId()), labels))
                .toList();
    }

    private PurchaseItemView toView(ProductOptionCombination combination, ProductPurchaseInfo product,
                                    Map<UUID, OptionValueLabel> labels) {
        boolean purchasable = !product.deleted()
                && product.status() == ProductStatus.ON_SALE
                && Boolean.TRUE.equals(combination.isAvailable());
        return new PurchaseItemView(
                combination.id(),
                product.productId(),
                product.sellerId(),
                product.name(),
                product.thumbnailKey(),
                optionLabel(combination, labels),
                combination.price(),
                combination.stock().availableStock(),
                purchasable);
    }

    /**
     * 옵션 타입 순서대로 {@code 타입:값}을 {@code /}로 잇는다. 옵션 교체로 지워진 옵션값(은퇴 조합)은 이름이 없어 건너뛴다.
     */
    private String optionLabel(ProductOptionCombination combination, Map<UUID, OptionValueLabel> labels) {
        return combination.optionValueIds().stream()
                .map(labels::get)
                .filter(Objects::nonNull)
                .sorted(Comparator.comparingInt(OptionValueLabel::typeSortOrder))
                .map(label -> label.typeName() + ":" + label.value())
                .collect(Collectors.joining("/"));
    }
}
