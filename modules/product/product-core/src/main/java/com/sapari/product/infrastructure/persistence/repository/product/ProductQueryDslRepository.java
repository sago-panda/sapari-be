package com.sapari.product.infrastructure.persistence.repository.product;

import com.querydsl.core.Tuple;
import com.querydsl.core.types.OrderSpecifier;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.jpa.impl.JPAQueryFactory;
import com.sapari.product.domain.model.product.ImageRole;
import com.sapari.product.domain.model.product.OptionValueLabel;
import com.sapari.product.domain.model.product.ProductCard;
import com.sapari.product.domain.model.product.ProductListOrder;
import com.sapari.product.domain.model.product.ProductListPosition;
import com.sapari.product.domain.model.product.ProductListQuery;
import com.sapari.product.domain.model.product.ProductPurchaseInfo;
import com.sapari.product.domain.model.product.ProductStatus;
import com.sapari.product.domain.model.product.ProductSummary;
import com.sapari.product.infrastructure.persistence.entity.product.QProductEntity;
import com.sapari.product.infrastructure.persistence.entity.product.QProductImageEntity;
import com.sapari.product.infrastructure.persistence.entity.product.option.QProductOptionTypeEntity;
import com.sapari.product.infrastructure.persistence.entity.product.option.QProductOptionValueEntity;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

/**
 * 상품 애그리거트의 QueryDSL 조회 전용 어댑터. 복잡 프로젝션·동적 조회를 여기에 모은다
 * (Spring Data CRUD 래핑·자식 조립은 {@code ProductRepositoryImpl} 담당). {@code ProductRepositoryImpl}이 위임해 사용한다.
 */
@Repository
@RequiredArgsConstructor
public class ProductQueryDslRepository {

    private final JPAQueryFactory queryFactory;

    /**
     * 판매자의 삭제되지 않은 상품 요약 한 페이지를 프로젝션으로 조회한다(자식 미로딩). 스칼라 1쿼리 + 대표 이미지 배치 1쿼리로 N+1 없이 조립한다.
     *
     * <p>정렬 {@code created_at DESC, id DESC}와 keyset 조건 {@code created_at < :c OR (created_at = :c AND id < :id)}는 같은 두 키를
     * 같은 방향으로 쓴다 — 어긋나면 등록 일시가 같은 행이 페이지 경계에서 중복되거나 빠진다.
     *
     * @param sellerId       판매자 id
     * @param afterCreatedAt 이전 페이지 마지막 행의 등록 일시, 첫 페이지면 null
     * @param afterId        이전 페이지 마지막 행의 상품 id, 첫 페이지면 null
     * @param limit          최대 행 수
     * @return 정렬된 요약 목록(최대 limit개)
     */
    public List<ProductSummary> findActiveSellerProductSummaries(UUID sellerId, Instant afterCreatedAt, UUID afterId,
                                                                 int limit) {
        QProductEntity product = QProductEntity.productEntity;
        // 1) 요약 스칼라만 프로젝션 — 자식(옵션·조합·config) 미로딩, deleted_at IS NULL
        List<Tuple> rows = queryFactory
                .select(product.id, product.name, product.status, product.minPrice,
                        product.hasStock, product.reviewCount, product.avgRating, product.version, product.createdAt)
                .from(product)
                .where(product.sellerId.eq(sellerId), product.deletedAt.isNull(),
                        after(product, afterCreatedAt, afterId))
                .orderBy(product.createdAt.desc(), product.id.desc())   // 최신순, id로 tie-break(전순서)
                .limit(limit)
                .fetch();
        if (rows.isEmpty()) {
            return List.of();
        }
        // 2) 대표 이미지 키를 상품 id IN 한 쿼리로 모아 조합(N+1 없이)
        List<UUID> productIds = rows.stream()
                .map(row -> row.get(product.id))
                .toList();
        Map<UUID, String> thumbnailByProduct = thumbnailKeysByProduct(productIds);
        return rows.stream()
                .map(row -> new ProductSummary(
                        row.get(product.id),
                        row.get(product.name),
                        row.get(product.status),
                        row.get(product.minPrice),
                        row.get(product.hasStock),
                        row.get(product.reviewCount),
                        row.get(product.avgRating),
                        thumbnailByProduct.get(row.get(product.id)),
                        row.get(product.version),
                        row.get(product.createdAt)))
                .toList();
    }

    /**
     * keyset 다음 위치 조건. 첫 페이지(위치 없음)면 null을 돌려 QueryDSL이 조건을 생략하게 한다.
     */
    private static BooleanExpression after(QProductEntity product, Instant afterCreatedAt, UUID afterId) {
        if (afterCreatedAt == null || afterId == null) {
            return null;
        }
        return product.createdAt.lt(afterCreatedAt)
                .or(product.createdAt.eq(afterCreatedAt).and(product.id.lt(afterId)));
    }

    /**
     * 구매자 목록용 판매 중·미삭제 상품 카드를 프로젝션으로 조회한다. 스칼라 조회 + 대표 이미지 배치 1쿼리.
     *
     * <p>keyset 조건은 정렬 첫 키의 범위 조건({@code <=}/{@code >=})을 AND 로 앞세워 부분 인덱스의 탐색 조건(Index Cond)이 되게 한다 —
     * {@code a < x OR (a = x AND id < y)} 만 두면 PG 가 인덱스를 처음부터 읽으며 걸러 내 뒤 페이지일수록 느려진다.
     * 가격순은 품절({@code min_price} NULL)이 OR 에 섞이면 같은 문제가 남아, 가격 구간과 품절 구간을 나눠 이어 조회한다.
     */
    public List<ProductCard> findOnSaleCards(ProductListQuery query) {
        QProductEntity product = QProductEntity.productEntity;
        List<Tuple> rows = switch (query.order()) {
            case LATEST -> fetchCards(query, afterLatest(product, query.after()),
                    new OrderSpecifier<?>[]{product.createdAt.desc(), product.id.desc()}, query.limit());
            case PRICE_ASC, PRICE_DESC -> fetchByPrice(query);
        };
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<UUID, String> thumbnailByProduct = thumbnailKeysByProduct(
                rows.stream().map(row -> row.get(product.id)).toList());
        return rows.stream()
                .map(row -> new ProductCard(
                        row.get(product.id),
                        row.get(product.sellerId),
                        row.get(product.name),
                        row.get(product.basePrice),
                        row.get(product.minPrice),
                        row.get(product.hasStock),
                        row.get(product.reviewCount),
                        row.get(product.avgRating),
                        thumbnailByProduct.get(row.get(product.id)),
                        row.get(product.createdAt)))
                .toList();
    }

    /**
     * 가격순 조회. 품절은 오름·내림 모두 맨 뒤라, 가격 구간을 먼저 읽고 모자란 만큼 품절 구간을 id 순으로 이어 읽는다.
     * 위치가 이미 품절 구간이면 가격 구간은 건너뛴다. 정렬은 마이그레이션의 가격 부분 인덱스와 같은 방향·NULLS 위치다.
     */
    private List<Tuple> fetchByPrice(ProductListQuery query) {
        QProductEntity product = QProductEntity.productEntity;
        boolean asc = query.order() == ProductListOrder.PRICE_ASC;
        ProductListPosition.Price after = query.after() instanceof ProductListPosition.Price price ? price : null;
        List<Tuple> rows = new ArrayList<>();
        if (after == null || after.minPrice() != null) {
            OrderSpecifier<?>[] priced = asc
                    ? new OrderSpecifier<?>[]{product.minPrice.asc().nullsLast(), product.id.asc()}
                    : new OrderSpecifier<?>[]{product.minPrice.desc().nullsLast(), product.id.desc()};
            rows.addAll(fetchCards(query, pricedAfter(product, asc, after), priced, query.limit()));
        }
        if (rows.size() < query.limit()) {
            BooleanExpression soldOut = product.minPrice.isNull();
            if (after != null && after.minPrice() == null) {
                soldOut = soldOut.and(asc ? product.id.gt(after.id()) : product.id.lt(after.id()));
            }
            rows.addAll(fetchCards(query, soldOut,
                    new OrderSpecifier<?>[]{asc ? product.id.asc() : product.id.desc()}, query.limit() - rows.size()));
        }
        return rows;
    }

    /**
     * 판매 중·미삭제·카테고리 조건에 keyset 조건을 더해 카드 스칼라를 정렬 순서대로 최대 {@code limit}행 조회한다.
     */
    private List<Tuple> fetchCards(ProductListQuery query, BooleanExpression keyset, OrderSpecifier<?>[] orderBy,
                                   int limit) {
        QProductEntity product = QProductEntity.productEntity;
        return queryFactory
                .select(product.id, product.sellerId, product.name, product.basePrice, product.minPrice,
                        product.hasStock, product.reviewCount, product.avgRating, product.createdAt)
                .from(product)
                .where(product.status.eq(ProductStatus.ON_SALE), product.deletedAt.isNull(),
                        query.categoryIds() == null ? null : product.categoryId.in(query.categoryIds()),
                        keyset)
                .orderBy(orderBy)
                .limit(limit)
                .fetch();
    }

    /**
     * 가격 구간의 keyset 조건. 첫 페이지면 가격 있는 상품 전체, 아니면 위치 가격을 경계로 범위를 먼저 자르고(탐색 조건) 같은 가격은 id 로 잇는다.
     */
    private static BooleanExpression pricedAfter(QProductEntity product, boolean asc, ProductListPosition.Price after) {
        BooleanExpression priced = product.minPrice.isNotNull();
        if (after == null) {
            return priced;
        }
        int price = after.minPrice();
        return asc
                ? priced.and(product.minPrice.goe(price))
                        .and(product.minPrice.gt(price).or(product.id.gt(after.id())))
                : priced.and(product.minPrice.loe(price))
                        .and(product.minPrice.lt(price).or(product.id.lt(after.id())));
    }

    /**
     * 최신순 keyset 다음 위치 조건 — 정렬 {@code created_at DESC, id DESC}와 같은 두 키·같은 방향. 첫 페이지면 null.
     * {@code created_at <= :c} 를 앞세워 인덱스 탐색 범위를 자른다.
     */
    private static BooleanExpression afterLatest(QProductEntity product, ProductListPosition after) {
        if (!(after instanceof ProductListPosition.Latest latest)) {
            return null;
        }
        return product.createdAt.loe(latest.createdAt())
                .and(product.createdAt.lt(latest.createdAt()).or(product.id.lt(latest.id())));
    }

    /**
     * 구매 대상 조회용 상품 요약. 삭제·비공개 상품도 포함하고, 대표 이미지는 배치 1쿼리로 붙인다.
     */
    public List<ProductPurchaseInfo> findPurchaseInfos(Collection<UUID> productIds) {
        if (productIds.isEmpty()) {
            return List.of();
        }
        QProductEntity product = QProductEntity.productEntity;
        List<Tuple> rows = queryFactory
                .select(product.id, product.sellerId, product.name, product.status, product.deletedAt)
                .from(product)
                .where(product.id.in(productIds))
                .fetch();
        Map<UUID, String> thumbnailByProduct = thumbnailKeysByProduct(
                rows.stream().map(row -> row.get(product.id)).toList());
        return rows.stream()
                .map(row -> new ProductPurchaseInfo(
                        row.get(product.id),
                        row.get(product.sellerId),
                        row.get(product.name),
                        row.get(product.status),
                        row.get(product.deletedAt) != null,
                        thumbnailByProduct.get(row.get(product.id))))
                .toList();
    }

    /**
     * 옵션값 id들의 옵션 타입 이름·정렬 순서와 값을 타입 조인 1쿼리로 모은다.
     */
    public List<OptionValueLabel> findOptionValueLabels(Collection<UUID> optionValueIds) {
        if (optionValueIds.isEmpty()) {
            return List.of();
        }
        QProductOptionValueEntity value = QProductOptionValueEntity.productOptionValueEntity;
        QProductOptionTypeEntity type = QProductOptionTypeEntity.productOptionTypeEntity;
        return queryFactory
                .select(value.id, type.name, type.sortOrder, value.value)
                .from(value)
                .join(type).on(type.id.eq(value.optionTypeId))
                .where(value.id.in(optionValueIds))
                .fetch()
                .stream()
                .map(row -> new OptionValueLabel(
                        row.get(value.id),
                        row.get(type.name),
                        row.get(type.sortOrder),
                        row.get(value.value)))
                .toList();
    }

    /**
     * 상품별 대표 이미지 키(GALLERY 중 sortOrder 최소, 동률은 imageKey 최소)를 한 쿼리로 모아 맵으로 돌려준다.
     * DB에서 정렬해 가져온 뒤 상품별 첫 행을 채택({@code putIfAbsent})하므로 결정적이다. GALLERY가 없으면 맵에 없다(=null).
     */
    private Map<UUID, String> thumbnailKeysByProduct(List<UUID> productIds) {
        QProductImageEntity image = QProductImageEntity.productImageEntity;
        List<Tuple> rows = queryFactory
                .select(image.productId, image.imageKey)
                .from(image)
                .where(image.productId.in(productIds), image.imageRole.eq(ImageRole.GALLERY))
                .orderBy(image.sortOrder.asc(), image.imageKey.asc())
                .fetch();
        Map<UUID, String> thumbnailByProduct = new HashMap<>();
        for (Tuple row : rows) {
            thumbnailByProduct.putIfAbsent(row.get(image.productId), row.get(image.imageKey));
        }
        return thumbnailByProduct;
    }
}
