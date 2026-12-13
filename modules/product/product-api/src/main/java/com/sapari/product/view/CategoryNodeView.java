package com.sapari.product.view;

import java.util.List;

/**
 * 카테고리 트리의 노드 하나와 그 하위 노드들.
 *
 * @param categoryId 카테고리 id
 * @param name       카테고리명
 * @param depth      트리 깊이(최상위 = 1)
 * @param sortOrder  같은 부모 안에서의 노출 순서
 * @param children   하위 카테고리(노출 순서대로, 없으면 빈 목록)
 */
public record CategoryNodeView(
        Long categoryId,
        String name,
        Short depth,
        Integer sortOrder,
        List<CategoryNodeView> children
) {
}
