package com.sapari.product.command;

import java.util.List;
import java.util.UUID;

/**
 * 구매 대상 조합 일괄 조회 명령.
 *
 * @param combinationIds 조회할 옵션 조합 id들(장바구니 라인 상한 100개 이내로 부른다)
 */
public record LookupPurchaseItemsCommand(List<UUID> combinationIds) {

    public LookupPurchaseItemsCommand {
        combinationIds = combinationIds == null ? List.of() : List.copyOf(combinationIds);
    }
}
