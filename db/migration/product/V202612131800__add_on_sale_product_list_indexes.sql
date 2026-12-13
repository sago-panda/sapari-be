-- 구매자 상품 목록(GET /api/v1/products) keyset 페이지네이션용 부분 인덱스. 판매 중·미삭제 상품만 담는다.
-- 정렬마다 ORDER BY 두 키(tie-break 포함)를 같은 방향·같은 NULLS 위치로 담아 정렬 없이 인덱스 순서대로 읽고 LIMIT 에서 멈춘다.
-- 가격 내림차순은 품절(min_price NULL)을 맨 뒤로 보내는데, 오름차순 인덱스를 거꾸로 읽으면 NULL 이 맨 앞이라 따로 둔다.
-- 쿼리: ProductQueryDslRepository.findOnSaleCards

-- 최신순: ORDER BY created_at DESC, id DESC
CREATE INDEX ON product_schema.products (created_at DESC, id DESC)
    WHERE status = 'ON_SALE' AND deleted_at IS NULL;

-- 가격 오름차순: ORDER BY min_price ASC NULLS LAST, id ASC
CREATE INDEX ON product_schema.products (min_price ASC NULLS LAST, id ASC)
    WHERE status = 'ON_SALE' AND deleted_at IS NULL;

-- 가격 내림차순: ORDER BY min_price DESC NULLS LAST, id DESC
CREATE INDEX ON product_schema.products (min_price DESC NULLS LAST, id DESC)
    WHERE status = 'ON_SALE' AND deleted_at IS NULL;
