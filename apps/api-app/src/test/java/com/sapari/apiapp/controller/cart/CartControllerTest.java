package com.sapari.apiapp.controller.cart;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.sapari.apiapp.config.ApiSecurityConfig;
import com.sapari.common.securityjwt.jwt.JwtTokenProvider;
import com.sapari.common.securityjwt.store.AccessTokenRevocationChecker;
import com.sapari.common.securityjwt.store.SessionRevocationChecker;
import com.sapari.common.web.exception.GlobalExceptionHandler;
import com.sapari.customer.infrastructure.oauth.CookieOAuth2AuthorizationRequestRepository;
import com.sapari.customer.infrastructure.oauth.CustomerOAuth2FailureHandler;
import com.sapari.customer.infrastructure.oauth.CustomerOAuth2SuccessHandler;
import com.sapari.customer.infrastructure.oauth.CustomerOAuth2UserService;
import com.sapari.global.time.TimeProvider;
import com.sapari.order.command.AddCartItemCommand;
import com.sapari.order.command.ChangeCartItemQuantityCommand;
import com.sapari.order.command.RemoveCartItemsCommand;
import com.sapari.order.port.AddCartItemUseCase;
import com.sapari.order.port.ChangeCartItemQuantityUseCase;
import com.sapari.order.port.GetCartUseCase;
import com.sapari.order.port.RemoveCartItemsUseCase;
import com.sapari.order.view.CartItemQuantityView;
import com.sapari.order.view.CartItemView;
import com.sapari.order.view.CartSellerGroupView;
import com.sapari.order.view.CartSummaryView;
import com.sapari.order.view.CartView;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = CartController.class)
@Import({
        CartController.class,
        ApiSecurityConfig.class,
        com.sapari.common.web.config.CommonWebMvcConfig.class,
        GlobalExceptionHandler.class,
        TimeProvider.class,
        CartControllerTest.FixedClockConfig.class
})
@TestPropertySource(properties = "jwt.refresh-token-expiration-seconds=1209600")
@DisplayName("장바구니 컨트롤러")
class CartControllerTest {

    private static final String USER_ID = "019e6e30-ea61-7392-8123-1047154d4660";
    private static final UUID USER = UUID.fromString(USER_ID);
    private static final UUID PRODUCT = UUID.fromString("00000000-0000-0000-0000-0000000000f1");
    private static final UUID COMBO = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    private static final UUID LINE = UUID.fromString("00000000-0000-0000-0000-0000000000e1");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean private GetCartUseCase getCart;
    @MockitoBean private AddCartItemUseCase addCartItem;
    @MockitoBean private ChangeCartItemQuantityUseCase changeQuantity;
    @MockitoBean private RemoveCartItemsUseCase removeCartItems;

    @MockitoBean private JwtTokenProvider jwtTokenProvider;
    @MockitoBean private UserDetailsService userDetailsService;
    @MockitoBean private AccessTokenRevocationChecker accessTokenRevocationChecker;
    @MockitoBean private SessionRevocationChecker sessionRevocationChecker;
    @MockitoBean private CustomerOAuth2UserService customerOAuth2UserService;
    @MockitoBean private CustomerOAuth2SuccessHandler customerOAuth2SuccessHandler;
    @MockitoBean private CustomerOAuth2FailureHandler customerOAuth2FailureHandler;
    @MockitoBean private CookieOAuth2AuthorizationRequestRepository cookieOAuth2AuthorizationRequestRepository;
    @MockitoBean private ClientRegistrationRepository clientRegistrationRepository;

    @Test
    @DisplayName("비로그인 요청은 401")
    void unauthenticated() throws Exception {
        mockMvc.perform(get("/api/v1/customers/me/cart"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));
        verifyNoInteractions(getCart);
    }

    @Test
    @DisplayName("판매자 계정은 403")
    void sellerForbidden() throws Exception {
        mockMvc.perform(get("/api/v1/customers/me/cart").with(user(USER_ID).roles("SELLER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false));
        verifyNoInteractions(getCart);
    }

    @Test
    @DisplayName("조회는 본인 장바구니를 envelope 로 돌려준다")
    void getsCart() throws Exception {
        UUID seller = UUID.randomUUID();
        given(getCart.get(USER)).willReturn(new CartView(
                List.of(new CartSellerGroupView(seller, List.of(new CartItemView(
                        LINE, PRODUCT, "반팔 티셔츠", null, COMBO, "색상:빨강", true, false, 25000, 2, 50000)))),
                new CartSummaryView(50000), 1));

        mockMvc.perform(get("/api/v1/customers/me/cart").with(user(USER_ID).roles("USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.groups[0].sellerId").value(seller.toString()))
                .andExpect(jsonPath("$.data.groups[0].items[0].subtotal").value(50000))
                .andExpect(jsonPath("$.data.summary.totalProductAmount").value(50000))
                .andExpect(jsonPath("$.data.totalLineCount").value(1));
    }

    @Test
    @DisplayName("담기는 본인 id 로 명령을 만들고 반영된 수량을 돌려준다")
    void addsItem() throws Exception {
        given(addCartItem.add(new AddCartItemCommand(USER, PRODUCT, COMBO, 2)))
                .willReturn(new CartItemQuantityView(LINE, 2));

        mockMvc.perform(post("/api/v1/customers/me/cart").with(user(USER_ID).roles("USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId":"%s","combinationId":"%s","quantity":2}
                                """.formatted(PRODUCT, COMBO)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cartItemId").value(LINE.toString()))
                .andExpect(jsonPath("$.data.quantity").value(2));
    }

    @Test
    @DisplayName("수량 0 담기는 400 이고 유스케이스를 부르지 않는다")
    void rejectsZeroQuantity() throws Exception {
        mockMvc.perform(post("/api/v1/customers/me/cart").with(user(USER_ID).roles("USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId":"%s","combinationId":"%s","quantity":0}
                                """.formatted(PRODUCT, COMBO)))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(addCartItem);
    }

    @Test
    @DisplayName("조합 id 가 빠진 담기는 400")
    void rejectsMissingCombination() throws Exception {
        mockMvc.perform(post("/api/v1/customers/me/cart").with(user(USER_ID).roles("USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId":"%s","quantity":1}
                                """.formatted(PRODUCT)))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(addCartItem);
    }

    @Test
    @DisplayName("수량 변경은 경로의 라인 id 로 명령을 만든다")
    void changesQuantity() throws Exception {
        given(changeQuantity.change(new ChangeCartItemQuantityCommand(USER, LINE, 3)))
                .willReturn(new CartItemQuantityView(LINE, 3));

        mockMvc.perform(patch("/api/v1/customers/me/cart/{id}", LINE).with(user(USER_ID).roles("USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.quantity").value(3));
    }

    @Test
    @DisplayName("라인 하나 삭제는 204")
    void removesOne() throws Exception {
        mockMvc.perform(delete("/api/v1/customers/me/cart/{id}", LINE).with(user(USER_ID).roles("USER")))
                .andExpect(status().isNoContent());
        verify(removeCartItems).remove(new RemoveCartItemsCommand(USER, List.of(LINE)));
    }

    @Test
    @DisplayName("선택 삭제는 본문의 id 들로 지우고 204")
    void removesSelected() throws Exception {
        UUID other = UUID.randomUUID();
        mockMvc.perform(delete("/api/v1/customers/me/cart").with(user(USER_ID).roles("USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cartItemIds\":[\"%s\",\"%s\"]}".formatted(LINE, other)))
                .andExpect(status().isNoContent());
        verify(removeCartItems).remove(new RemoveCartItemsCommand(USER, List.of(LINE, other)));
    }

    @Test
    @DisplayName("빈 선택 삭제는 400")
    void rejectsEmptySelection() throws Exception {
        mockMvc.perform(delete("/api/v1/customers/me/cart").with(user(USER_ID).roles("USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cartItemIds\":[]}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(removeCartItems);
    }

    @Test
    @DisplayName("전체 삭제는 204")
    void removesAll() throws Exception {
        mockMvc.perform(delete("/api/v1/customers/me/cart/all").with(user(USER_ID).roles("USER")))
                .andExpect(status().isNoContent());
        verify(removeCartItems).removeAll(USER);
    }

    @TestConfiguration
    static class FixedClockConfig {

        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse("2026-12-14T00:00:00Z"), ZoneOffset.UTC);
        }
    }

    @SpringBootConfiguration
    static class TestApplication {
    }
}
