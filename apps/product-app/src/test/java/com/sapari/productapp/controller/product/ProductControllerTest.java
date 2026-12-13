package com.sapari.productapp.controller.product;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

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

import com.navercorp.fixturemonkey.FixtureMonkey;
import com.navercorp.fixturemonkey.api.introspector.ConstructorPropertiesArbitraryIntrospector;
import com.sapari.common.securityjwt.jwt.JwtTokenProvider;
import com.sapari.common.securityjwt.store.AccessTokenRevocationChecker;
import com.sapari.common.securityjwt.store.SessionRevocationChecker;
import com.sapari.common.web.config.CommonWebMvcConfig;
import com.sapari.common.web.exception.GlobalExceptionHandler;
import com.sapari.global.time.TimeProvider;
import com.sapari.common.page.CursorPage;
import com.sapari.product.command.GetOnSaleProductsCommand;
import com.sapari.product.command.GetProductDetailCommand;
import com.sapari.product.command.ProductSort;
import com.sapari.product.port.GetOnSaleProductsUseCase;
import com.sapari.product.view.ProductCardView;
import java.util.List;
import com.sapari.product.domain.exception.ProductNotFoundException;
import com.sapari.product.port.GetProductDetailUseCase;
import com.sapari.product.view.ProductDetailView;
import com.sapari.productapp.config.SecurityConfig;

/**
 * 공개 상품 상세 컨트롤러 슬라이스 테스트. 성공은 200 + 성공 봉투, 유스케이스가 숨긴 상품(미존재·삭제·비공개)은 404 fail 봉투로
 * 나가는지 고정한다. 비공개 상태를 숨기는 규칙 자체는 유스케이스({@code GetProductDetailServiceTest})가 검증한다.
 */
@WebMvcTest(controllers = ProductController.class)
@Import({
        ProductController.class,
        SecurityConfig.class,
        CommonWebMvcConfig.class,
        GlobalExceptionHandler.class,
        TimeProvider.class,
        ProductControllerTest.FixedClockConfig.class
})
@DisplayName("공개 상품 상세 컨트롤러 응답 계약")
class ProductControllerTest {

    private static final FixtureMonkey FM = FixtureMonkey.builder()
            .objectIntrospector(ConstructorPropertiesArbitraryIntrospector.INSTANCE)
            .defaultNotNull(true)
            .build();

    private static final UUID PRODUCT_ID = UUID.fromString("00000000-0000-0000-0000-0000000000f1");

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
    private GetProductDetailUseCase getProductDetailUseCase;

    @MockitoBean
    private GetOnSaleProductsUseCase getOnSaleProductsUseCase;

    /**
     * 인증 없이 조회하면 200 + 성공 봉투로 유스케이스 결과를 그대로 담고, 경로의 productId로 조회한다.
     *
     * @throws Exception MockMvc 수행 실패 시
     */
    @Test
    @DisplayName("200 + 성공 봉투(data=상세), 경로 productId로 조회한다")
    void okWithEnvelope() throws Exception {
        ProductDetailView view = FM.giveMeBuilder(ProductDetailView.class)
                .set("productId", PRODUCT_ID)
                .set("status", "ON_SALE")
                .set("name", "베이직 티셔츠")
                .sample();
        given(getProductDetailUseCase.get(any())).willReturn(view);

        mockMvc.perform(get("/api/v1/products/{id}", PRODUCT_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.productId").value(PRODUCT_ID.toString()))
                .andExpect(jsonPath("$.data.status").value("ON_SALE"))
                .andExpect(jsonPath("$.data.name").value("베이직 티셔츠"))
                .andExpect(jsonPath("$.error").isEmpty());

        then(getProductDetailUseCase).should().get(new GetProductDetailCommand(PRODUCT_ID));
    }

    /**
     * 유스케이스가 숨긴 상품은 404 fail 봉투(PRODUCT-001)이며, 응답 메시지는 카탈로그 문구라 내부 id를 노출하지 않는다.
     *
     * @throws Exception MockMvc 수행 실패 시
     */
    @Test
    @DisplayName("숨겨진 상품은 404 fail 봉투(PRODUCT-001), 메시지에 상품 id가 없다")
    void hiddenIsNotFound() throws Exception {
        given(getProductDetailUseCase.get(any()))
                .willThrow(new ProductNotFoundException("상품을 찾을 수 없습니다: " + PRODUCT_ID));

        mockMvc.perform(get("/api/v1/products/{id}", PRODUCT_ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data").isEmpty())
                .andExpect(jsonPath("$.error.code").value("PRODUCT-001"))
                .andExpect(jsonPath("$.error.message").value("상품을 찾을 수 없습니다."));
    }

    /**
     * 목록은 인증 없이 200 + 성공 봉투(커서 페이지)이고, 쿼리 파라미터를 그대로 명령으로 넘긴다.
     *
     * @throws Exception MockMvc 수행 실패 시
     */
    @Test
    @DisplayName("목록: 인증 없이 200 + 커서 페이지 봉투, 쿼리 파라미터를 명령으로 넘긴다")
    void listOkWithEnvelope() throws Exception {
        ProductCardView soldOut = new ProductCardView(PRODUCT_ID, PRODUCT_ID, "베이직 티셔츠", 19_000, null, false,
                null, 0, null);
        given(getOnSaleProductsUseCase.get(any()))
                .willReturn(new CursorPage<>(List.of(soldOut), "next-cursor", true));

        mockMvc.perform(get("/api/v1/products")
                        .param("categoryId", "10")
                        .param("sort", "PRICE_ASC")
                        .param("cursor", "prev-cursor")
                        .param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.content[0].productId").value(PRODUCT_ID.toString()))
                .andExpect(jsonPath("$.data.content[0].basePrice").value(19_000))
                .andExpect(jsonPath("$.data.content[0].hasStock").value(false))
                .andExpect(jsonPath("$.data.nextCursor").value("next-cursor"))
                .andExpect(jsonPath("$.data.hasNext").value(true));

        then(getOnSaleProductsUseCase).should()
                .get(new GetOnSaleProductsCommand(10L, ProductSort.PRICE_ASC, "prev-cursor", 20));
    }

    /**
     * 정의되지 않은 정렬 값은 유스케이스에 닿기 전에 400 fail 봉투다.
     *
     * @throws Exception MockMvc 수행 실패 시
     */
    @Test
    @DisplayName("목록: 정의되지 않은 sort 는 400 fail 봉투이고 유스케이스를 부르지 않는다")
    void listUnknownSortIsBadRequest() throws Exception {
        mockMvc.perform(get("/api/v1/products").param("sort", "POPULAR"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));

        then(getOnSaleProductsUseCase).shouldHaveNoInteractions();
    }

    /**
     * 목록 경로를 공개해도 쓰기 메서드와 더 깊은 하위 경로는 공개되지 않는다.
     *
     * @throws Exception MockMvc 수행 실패 시
     */
    @Test
    @DisplayName("목록 공개는 GET /api/v1/products 하나뿐 — POST 와 두 단계 하위 경로는 401")
    void listPublicOnlyForGet() throws Exception {
        mockMvc.perform(post("/api/v1/products"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/products/{id}/internal", PRODUCT_ID))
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
