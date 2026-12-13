package com.sapari.product.port;

import com.sapari.common.page.CursorPage;
import com.sapari.product.command.GetOnSaleProductsCommand;
import com.sapari.product.view.ProductCardView;

/**
 * 구매자 상품 목록 조회 인바운드 포트. 판매 중({@code ON_SALE})·미삭제 상품만 보이고, 품절 상품은 남겨 표시한다.
 */
public interface GetOnSaleProductsUseCase {

    /**
     * 판매 중 상품 카드를 정렬·카테고리 조건으로 한 페이지 조회한다.
     *
     * <p>카테고리를 주면 그 카테고리와 활성 하위 카테고리의 상품을 모은다. 카테고리 트리 조회에서 보이지 않는 카테고리(없음·비활성·비활성 조상)는
     * {@code CategoryNotFoundException}(404)이다.
     *
     * @param command 카테고리·정렬·커서·페이지 크기
     * @return 상품 카드 페이지(다음 커서 포함)
     */
    CursorPage<ProductCardView> get(GetOnSaleProductsCommand command);
}
