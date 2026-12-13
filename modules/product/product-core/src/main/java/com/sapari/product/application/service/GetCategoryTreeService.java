package com.sapari.product.application.service;

import com.sapari.product.domain.model.category.Category;
import com.sapari.product.domain.repository.category.CategoryRepository;
import com.sapari.product.port.GetCategoryTreeUseCase;
import com.sapari.product.view.CategoryNodeView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 구매자용 카테고리 트리 조회 유스케이스. 활성 카테고리를 한 번에 읽어 메모리에서 트리로 조립한다 — 카테고리는 수백 건 규모라
 * 계층마다 쿼리하는 것보다 싸다.
 */
@Service
@RequiredArgsConstructor
public class GetCategoryTreeService implements GetCategoryTreeUseCase {

    private final CategoryRepository categoryRepository;

    /**
     * 활성 카테고리 트리를 조립한다. 저장소가 깊이 → 노출 순서 → id 순으로 주므로, 부모는 항상 자식보다 먼저 온다.
     * 그래서 부모가 맵에 없는 노드(부모가 비활성)는 버리기만 하면 그 아래 서브트리 전체가 함께 빠진다.
     */
    @Override
    @Transactional(readOnly = true)
    public List<CategoryNodeView> getTree() {
        Map<Long, List<CategoryNodeView>> childrenById = new HashMap<>();
        List<CategoryNodeView> roots = new ArrayList<>();

        for (Category category : categoryRepository.findAllActive()) {
            List<CategoryNodeView> siblings = category.parentId() == null
                    ? roots
                    : childrenById.get(category.parentId());
            if (siblings == null) {
                continue; // 부모가 비활성(또는 없음) — 닿을 수 없는 노드라 숨긴다
            }
            List<CategoryNodeView> children = new ArrayList<>();
            childrenById.put(category.id(), children);
            siblings.add(new CategoryNodeView(
                    category.id(), category.name(), category.depth(), category.sortOrder(), children));
        }
        return roots;
    }
}
