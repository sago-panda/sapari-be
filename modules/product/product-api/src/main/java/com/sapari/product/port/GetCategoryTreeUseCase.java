package com.sapari.product.port;

import com.sapari.product.view.CategoryNodeView;
import java.util.List;

/**
 * 구매자용 카테고리 트리 조회 인바운드 포트.
 *
 * <p>활성 카테고리만 노출한다. 비활성 카테고리 아래의 하위 카테고리는 자기가 활성이어도 숨긴다 — 부모를 거치지 않고는
 * 닿을 수 없는 노드가 트리에 떠 있으면 안 된다. 이 규칙은 어느 소비자가 호출하든 지켜지도록 유스케이스가 강제한다.
 */
public interface GetCategoryTreeUseCase {

    /**
     * 활성 카테고리 트리를 최상위 노드 목록으로 돌려준다. 각 계층은 노출 순서대로 정렬된다.
     *
     * @return 최상위 카테고리 노드 목록(카테고리가 없으면 빈 목록)
     */
    List<CategoryNodeView> getTree();
}
