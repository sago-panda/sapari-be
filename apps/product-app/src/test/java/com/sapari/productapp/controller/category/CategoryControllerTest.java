package com.sapari.productapp.controller.category;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.sapari.common.securityjwt.jwt.JwtTokenProvider;
import com.sapari.common.securityjwt.store.AccessTokenRevocationChecker;
import com.sapari.common.securityjwt.store.SessionRevocationChecker;
import com.sapari.common.web.config.CommonWebMvcConfig;
import com.sapari.common.web.exception.GlobalExceptionHandler;
import com.sapari.global.time.TimeProvider;
import com.sapari.product.port.GetCategoryTreeUseCase;
import com.sapari.product.view.CategoryNodeView;
import com.sapari.productapp.config.SecurityConfig;

/**
 * 공개 카테고리 트리 컨트롤러 슬라이스 테스트. 인증 없이 200 + 중첩 트리 봉투가 나가고, 트리 경로 밖(하위 세그먼트·비-GET)은
 * 공개 체인의 기본 거부에 걸리는지 고정한다. 비활성 숨김 규칙은 {@code GetCategoryTreeServiceTest}가 검증한다.
 */
@WebMvcTest(controllers = CategoryController.class)
@Import({
        CategoryController.class,
        SecurityConfig.class,
        CommonWebMvcConfig.class,
        GlobalExceptionHandler.class,
        TimeProvider.class,
        CategoryControllerTest.FixedClockConfig.class
})
@DisplayName("공개 카테고리 트리 컨트롤러 응답 계약")
class CategoryControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @MockitoBean
    private AccessTokenRevocationChecker accessTokenRevocationChecker;

    @MockitoBean
    private SessionRevocationChecker sessionRevocationChecker;

    @MockitoBean
    private GetCategoryTreeUseCase getCategoryTreeUseCase;

    @Test
    @DisplayName("인증 없이 200 + 성공 봉투(data=중첩 트리)")
    void okWithNestedTree() throws Exception {
        CategoryNodeView laptop = new CategoryNodeView(11L, "노트북", (short) 2, 0, List.of());
        CategoryNodeView electronics = new CategoryNodeView(1L, "전자", (short) 1, 0, List.of(laptop));
        given(getCategoryTreeUseCase.getTree()).willReturn(List.of(electronics));

        mockMvc.perform(get("/api/v1/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].categoryId").value(1))
                .andExpect(jsonPath("$.data[0].name").value("전자"))
                .andExpect(jsonPath("$.data[0].depth").value(1))
                .andExpect(jsonPath("$.data[0].children[0].categoryId").value(11))
                .andExpect(jsonPath("$.data[0].children[0].children").isEmpty())
                .andExpect(jsonPath("$.error").isEmpty());
    }

    @Test
    @DisplayName("카테고리 경로의 POST는 기본 거부된다(401)")
    void nonGetIsDenied() throws Exception {
        mockMvc.perform(post("/api/v1/categories"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("카테고리 하위 세그먼트 GET은 자동 공개되지 않는다(401)")
    void deeperSubpathIsDenied() throws Exception {
        mockMvc.perform(get("/api/v1/categories/{id}", 1))
                .andExpect(status().isUnauthorized());
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClockConfig {

        /**
         * 결정적 응답 타임스탬프를 위한 고정 시계.
         *
         * @return 고정 시계
         */
        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
        }
    }

    @SpringBootConfiguration
    static class TestApplication {
    }
}
