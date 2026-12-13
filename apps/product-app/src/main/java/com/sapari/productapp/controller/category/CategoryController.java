package com.sapari.productapp.controller.category;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.sapari.common.response.ResponseEnvelope;
import com.sapari.product.port.GetCategoryTreeUseCase;
import com.sapari.product.view.CategoryNodeView;

import lombok.RequiredArgsConstructor;

/**
 * 구매자용 카테고리 공개 조회 컨트롤러. 인증이 필요 없다. 비활성 카테고리를 숨기는 규칙은 {@link GetCategoryTreeUseCase}가 강제한다.
 */
@RestController
@RequestMapping("/api/v1/categories")
@RequiredArgsConstructor
public class CategoryController {

    private final GetCategoryTreeUseCase getCategoryTreeUseCase;

    /**
     * 활성 카테고리 트리를 조회한다.
     *
     * @return 200 OK + 최상위 카테고리 노드 목록 성공 봉투
     */
    @GetMapping
    public ResponseEnvelope<List<CategoryNodeView>> getTree() {
        return ResponseEnvelope.success(getCategoryTreeUseCase.getTree());
    }
}
