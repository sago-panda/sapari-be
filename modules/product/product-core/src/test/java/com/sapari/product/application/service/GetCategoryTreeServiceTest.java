package com.sapari.product.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import com.sapari.product.domain.model.category.Category;
import com.sapari.product.domain.repository.category.CategoryRepository;
import com.sapari.product.view.CategoryNodeView;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
@DisplayName("GetCategoryTreeService")
class GetCategoryTreeServiceTest {

    @Mock
    private CategoryRepository categoryRepository;

    @InjectMocks
    private GetCategoryTreeService service;

    /**
     * 저장소가 주는 활성 카테고리(깊이 → 노출 순서 순). 부모가 비활성이라 목록에 없는 노드는 parentId가 맵에 없다.
     */
    private static Category category(long id, Long parentId, String path, int depth, int sortOrder) {
        return Category.builder()
                .id(id)
                .parentId(parentId)
                .path(path)
                .name("카테고리" + id)
                .depth((short) depth)
                .sortOrder(sortOrder)
                .isActive(true)
                .build();
    }

    @Test
    @DisplayName("부모-자식을 중첩 트리로 조립하고 저장소 순서를 계층마다 유지한다")
    void buildsNestedTreeInRepositoryOrder() {
        given(categoryRepository.findAllActive()).willReturn(List.of(
                category(1, null, "1", 1, 0),
                category(2, null, "2", 1, 1),
                category(11, 1L, "1.11", 2, 0),
                category(12, 1L, "1.12", 2, 1),
                category(111, 11L, "1.11.111", 3, 0)));

        List<CategoryNodeView> tree = service.getTree();

        assertThat(tree).extracting(CategoryNodeView::categoryId).containsExactly(1L, 2L);
        CategoryNodeView first = tree.get(0);
        assertThat(first.children()).extracting(CategoryNodeView::categoryId).containsExactly(11L, 12L);
        assertThat(first.children().get(0).children()).extracting(CategoryNodeView::categoryId)
                .containsExactly(111L);
        assertThat(first.children().get(1).children()).isEmpty();
        assertThat(tree.get(1).children()).isEmpty();
        assertThat(first.depth()).isEqualTo((short) 1);
        assertThat(first.name()).isEqualTo("카테고리1");
    }

    @Test
    @DisplayName("부모가 비활성이면 활성인 자식·손자도 트리에서 빠진다")
    void dropsSubtreeUnderInactiveParent() {
        // 5는 비활성이라 저장소가 주지 않는다 — 51(활성)과 511(활성)은 닿을 수 없다
        given(categoryRepository.findAllActive()).willReturn(List.of(
                category(1, null, "1", 1, 0),
                category(51, 5L, "5.51", 2, 0),
                category(511, 51L, "5.51.511", 3, 0)));

        List<CategoryNodeView> tree = service.getTree();

        assertThat(tree).extracting(CategoryNodeView::categoryId).containsExactly(1L);
        assertThat(tree.get(0).children()).isEmpty();
    }

    @Test
    @DisplayName("카테고리가 없으면 빈 목록")
    void emptyWhenNoCategories() {
        given(categoryRepository.findAllActive()).willReturn(List.of());

        assertThat(service.getTree()).isEmpty();
    }
}
