package com.sapari.product.application.service;

import com.sapari.common.page.Cursor;
import com.sapari.common.page.CursorCodec;
import com.sapari.common.page.CursorPage;
import com.sapari.common.page.InvalidCursorException;
import com.sapari.common.page.PageSupport;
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
import com.sapari.product.port.GetOnSaleProductsUseCase;
import com.sapari.product.view.ProductCardView;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 구매자 상품 목록 조회 유스케이스. 카테고리를 하위 포함 id 목록으로 풀고, 정렬별 커서를 keyset 위치로 바꿔 카드 프로젝션을 조회한다.
 */
@Service
@RequiredArgsConstructor
public class GetOnSaleProductsService implements GetOnSaleProductsUseCase {

    private static final long MAX_CREATED_AT_MICROS =
            ChronoUnit.MICROS.between(Instant.EPOCH, Instant.parse("9999-12-31T23:59:59.999999Z"));

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;

    @Override
    @Transactional(readOnly = true)
    public CursorPage<ProductCardView> get(GetOnSaleProductsCommand command) {
        int size = PageSupport.normalizeSize(command.size());
        ProductListOrder order = orderOf(command.sort());
        ProductListPosition after = command.cursor() == null ? null : decode(order, command.cursor());
        List<Long> categoryIds = command.categoryId() == null ? null : subtreeIds(command.categoryId());

        // size + 1개를 읽어 다음 페이지 존재 여부를 판정한다(CursorPage.of가 잉여 1개를 잘라낸다)
        List<ProductCard> rows = productRepository.findOnSaleCards(
                new ProductListQuery(categoryIds, order, after, size + 1));
        CursorPage<ProductCard> page = CursorPage.of(rows, size, last -> encode(order, last));
        return new CursorPage<>(page.content().stream().map(GetOnSaleProductsService::toView).toList(),
                page.nextCursor(), page.hasNext());
    }

    private static ProductListOrder orderOf(ProductSort sort) {
        if (sort == null) {
            return ProductListOrder.LATEST;
        }
        return switch (sort) {
            case LATEST -> ProductListOrder.LATEST;
            case PRICE_ASC -> ProductListOrder.PRICE_ASC;
            case PRICE_DESC -> ProductListOrder.PRICE_DESC;
        };
    }

    /**
     * 마지막 행을 커서로 인코딩한다. 정렬키 앞에 정렬 태그를 붙인다 — 최신순은 등록 일시 epoch 마이크로초(DB {@code timestamptz} 정밀도),
     * 가격순은 최저가이고 품절(최저가 없음)은 태그만 남긴다.
     */
    private static String encode(ProductListOrder order, ProductCard last) {
        String sortKey = switch (order) {
            case LATEST -> String.valueOf(ChronoUnit.MICROS.between(Instant.EPOCH, last.createdAt()));
            case PRICE_ASC, PRICE_DESC -> last.minPrice() == null ? "" : String.valueOf(last.minPrice());
        };
        return CursorCodec.encode(tagOf(order) + sortKey, last.id().toString());
    }

    /**
     * 커서를 정렬별 keyset 위치로 복원한다. 다른 정렬에서 받은 커서(태그 불일치)와 범위를 넘는 가격은 {@code InvalidCursorException}(400)이다.
     * 숫자 파싱은 {@code Cursor} 접근자에 맡겨 형식 오류도 같은 400 으로 바꾼다.
     */
    private static ProductListPosition decode(ProductListOrder order, String raw) {
        Cursor cursor = CursorCodec.decode(raw);
        if (cursor.sortKey().isEmpty() || cursor.sortKey().charAt(0) != tagOf(order)) {
            throw new InvalidCursorException("다른 정렬의 커서: order=" + order);
        }
        Cursor untagged = new Cursor(cursor.sortKey().substring(1), cursor.id());
        UUID id = cursor.idAsUuid();
        return switch (order) {
            case LATEST -> new ProductListPosition.Latest(createdAt(untagged.sortKeyAsLong()), id);
            case PRICE_ASC, PRICE_DESC -> new ProductListPosition.Price(
                    untagged.sortKey().isEmpty() ? null : price(untagged.sortKeyAsLong()), id);
        };
    }

    /**
     * 등록 일시 epoch 마이크로초를 복원한다. DB {@code timestamptz} 범위를 벗어난 값이 쿼리까지 가면 SQL 오류(500)가 되므로
     * 서버가 만들 수 있는 범위(epoch ~ 9999년 말)만 받는다.
     */
    private static Instant createdAt(long micros) {
        if (micros < 0 || micros > MAX_CREATED_AT_MICROS) {
            throw new InvalidCursorException("커서 등록 일시 범위 밖: " + micros);
        }
        return Instant.EPOCH.plus(micros, ChronoUnit.MICROS);
    }

    private static int price(long value) {
        if (value < 0 || value > Integer.MAX_VALUE) {
            throw new InvalidCursorException("커서 가격 범위 밖: " + value);
        }
        return (int) value;
    }

    private static char tagOf(ProductListOrder order) {
        return switch (order) {
            case LATEST -> 'L';
            case PRICE_ASC -> 'A';
            case PRICE_DESC -> 'D';
        };
    }

    /**
     * 선택한 카테고리와 그 활성 하위 카테고리 id. 활성 노드만 따라 내려가므로 비활성 갈래는 자연히 빠진다.
     *
     * <p>선택한 카테고리는 자신과 조상(ltree path 라벨 = id) 모두가 활성이어야 한다 — 트리 조회({@code GetCategoryTreeService})가 숨기는
     * 카테고리를 목록이 받아 주지 않게 한다.
     */
    private List<Long> subtreeIds(Long categoryId) {
        List<Category> actives = categoryRepository.findAllActive();
        Map<Long, Category> activeById = new HashMap<>();
        actives.forEach(category -> activeById.put(category.id(), category));
        Category selected = activeById.get(categoryId);
        if (selected == null || !allAncestorsActive(selected, activeById)) {
            throw new CategoryNotFoundException("보이지 않는 카테고리: " + categoryId);
        }
        Map<Long, List<Long>> childrenById = new HashMap<>();
        for (Category category : actives) {
            if (category.parentId() != null) {
                childrenById.computeIfAbsent(category.parentId(), k -> new ArrayList<>()).add(category.id());
            }
        }
        List<Long> ids = new ArrayList<>();
        Deque<Long> pending = new ArrayDeque<>(List.of(categoryId));
        while (!pending.isEmpty()) {
            Long id = pending.pop();
            ids.add(id);
            pending.addAll(childrenById.getOrDefault(id, List.of()));
        }
        return ids;
    }

    private static boolean allAncestorsActive(Category category, Map<Long, Category> activeById) {
        return Arrays.stream(category.path().split("\\."))
                .map(Long::valueOf)
                .allMatch(activeById::containsKey);
    }

    private static ProductCardView toView(ProductCard card) {
        return new ProductCardView(card.id(), card.sellerId(), card.name(), card.basePrice(), card.minPrice(),
                card.hasStock(), card.thumbnailKey(), card.reviewCount(), card.avgRating());
    }
}
