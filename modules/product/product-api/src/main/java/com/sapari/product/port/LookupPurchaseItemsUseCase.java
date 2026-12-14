package com.sapari.product.port;

import com.sapari.product.command.LookupPurchaseItemsCommand;
import com.sapari.product.view.PurchaseItemView;
import java.util.List;

/**
 * 구매 대상 조합 일괄 조회 인바운드 포트. 다른 도메인(장바구니·주문)이 조합 id로 현재 가격·재고·판매 여부를 확인한다.
 */
public interface LookupPurchaseItemsUseCase {

    /**
     * 조합들의 현재 상태를 돌려준다. 판매 중이 아니거나 삭제된 상품의 조합도 {@code purchasable=false}로 포함한다 — 호출측이
     * 판매 불가로 보여 줄 수 있게. 존재하지 않는 조합 id는 응답에서 빠진다. 순서는 보장하지 않는다.
     */
    List<PurchaseItemView> lookup(LookupPurchaseItemsCommand command);
}
