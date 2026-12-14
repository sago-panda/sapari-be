package com.sapari.apiapp.controller.customer;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.sapari.apiapp.config.ApiSecurityConfig;
import com.sapari.common.securityjwt.jwt.JwtTokenProvider;
import com.sapari.common.securityjwt.store.AccessTokenRevocationChecker;
import com.sapari.common.securityjwt.store.SessionRevocationChecker;
import com.sapari.customer.command.CustomerAddressCommand;
import com.sapari.customer.infrastructure.oauth.CookieOAuth2AuthorizationRequestRepository;
import com.sapari.customer.infrastructure.oauth.CustomerOAuth2FailureHandler;
import com.sapari.customer.infrastructure.oauth.CustomerOAuth2SuccessHandler;
import com.sapari.customer.infrastructure.oauth.CustomerOAuth2UserService;
import com.sapari.customer.port.CustomerAddressUseCase;
import com.sapari.customer.view.CustomerAddressView;
import com.sapari.global.time.TimeProvider;
import com.sapari.seller.port.SellerAuthUseCase;

@WebMvcTest(controllers = CustomerAddressController.class)
@Import({
        CustomerAddressController.class,
        ApiSecurityConfig.class,
        com.sapari.common.web.config.CommonWebMvcConfig.class,
        TimeProvider.class,
        CustomerAddressControllerTest.FixedClockConfig.class
})
@TestPropertySource(properties = "jwt.refresh-token-expiration-seconds=1209600")
@DisplayName("배송지 API 테스트")
class CustomerAddressControllerTest {

    private static final String USER_ID = "019e6e30-ea61-7392-8123-1047154d4660";
    private static final UUID ADDRESS_ID = UUID.fromString("019e6e30-ea61-7392-8123-000000000001");
    private static final String BASE = "/api/v1/customers/me/addresses";
    private static final String VALID_BODY = """
            {"alias":"집","recipientName":"홍길동","phone":"010-1234-5678","postalCode":"12345",
             "address":"서울시 강남구 테헤란로 1","addressDetail":"101호","isDefault":true}
            """;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean private CustomerAddressUseCase customerAddressUseCase;
    @MockitoBean private SellerAuthUseCase sellerAuthUseCase;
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
    @DisplayName("토큰 없이는 배송지 API 다섯 개 모두 401 이고 유스케이스에 닿지 않는다")
    void unauthenticated() throws Exception {
        List<MockHttpServletRequestBuilder> requests = List.of(
                get(BASE),
                post(BASE).contentType(MediaType.APPLICATION_JSON).content(VALID_BODY),
                put(BASE + "/" + ADDRESS_ID).contentType(MediaType.APPLICATION_JSON).content(VALID_BODY),
                delete(BASE + "/" + ADDRESS_ID),
                patch(BASE + "/" + ADDRESS_ID + "/default"));

        for (MockHttpServletRequestBuilder request : requests) {
            mockMvc.perform(request)
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.success").value(false));
        }
        verifyNoInteractions(customerAddressUseCase);
    }

    @Test
    @DisplayName("보안 필터가 컨트롤러보다 먼저 막는다 — 매핑 없는 메서드도 405 가 아니라 401 이다")
    void filterLevelProtection() throws Exception {
        // @CurrentUserId 리졸버도 미인증이면 401 을 내서, 위 테스트만으로는 보호 매처 누락을 잡지 못한다.
        mockMvc.perform(post(BASE + "/" + ADDRESS_ID))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post(BASE + "/" + ADDRESS_ID + "/default"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("목록은 로그인한 사용자 것을 envelope 로 준다")
    void list() throws Exception {
        given(customerAddressUseCase.getAddresses(UUID.fromString(USER_ID))).willReturn(List.of(
                new CustomerAddressView(ADDRESS_ID, "집", "홍길동", "010-1234-5678", "12345",
                        "서울시 강남구 테헤란로 1", "101호", true)));

        mockMvc.perform(get(BASE).with(user(USER_ID).roles("USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].id").value(ADDRESS_ID.toString()))
                .andExpect(jsonPath("$.data[0].recipientName").value("홍길동"))
                .andExpect(jsonPath("$.data[0].isDefault").value(true));
    }

    @Test
    @DisplayName("추가는 201 과 새 id 를 준다")
    void add() throws Exception {
        given(customerAddressUseCase.addAddress(eq(UUID.fromString(USER_ID)), any())).willReturn(ADDRESS_ID);

        mockMvc.perform(post(BASE).with(user(USER_ID).roles("USER"))
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id").value(ADDRESS_ID.toString()));

        verify(customerAddressUseCase).addAddress(UUID.fromString(USER_ID), new CustomerAddressCommand(
                "집", "홍길동", "010-1234-5678", "12345", "서울시 강남구 테헤란로 1", "101호", true));
    }

    @Test
    @DisplayName("수정·삭제·기본 지정은 204 이고 경로의 배송지 id 와 로그인 사용자로 부른다")
    void updateDeleteChangeDefault() throws Exception {
        UUID userId = UUID.fromString(USER_ID);

        mockMvc.perform(put(BASE + "/" + ADDRESS_ID).with(user(USER_ID).roles("USER"))
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isNoContent());
        mockMvc.perform(delete(BASE + "/" + ADDRESS_ID).with(user(USER_ID).roles("USER")))
                .andExpect(status().isNoContent());
        mockMvc.perform(patch(BASE + "/" + ADDRESS_ID + "/default").with(user(USER_ID).roles("USER")))
                .andExpect(status().isNoContent());

        verify(customerAddressUseCase).updateAddress(eq(userId), eq(ADDRESS_ID), any());
        verify(customerAddressUseCase).deleteAddress(userId, ADDRESS_ID);
        verify(customerAddressUseCase).changeDefaultAddress(userId, ADDRESS_ID);
    }

    @Test
    @DisplayName("필수값이 빠지거나 형식이 틀리면 400 이고 유스케이스에 닿지 않는다")
    void invalidBody() throws Exception {
        String missingRecipient = """
                {"phone":"010-1234-5678","postalCode":"12345","address":"서울시"}
                """;
        String badPhone = """
                {"recipientName":"홍길동","phone":"전화","postalCode":"12345","address":"서울시"}
                """;

        for (String body : List.of(missingRecipient, badPhone)) {
            mockMvc.perform(post(BASE).with(user(USER_ID).roles("USER"))
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(customerAddressUseCase);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClockConfig {

        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse("2026-12-14T00:00:00Z"), ZoneOffset.UTC);
        }
    }

    // 중첩 부트스트랩 — 컴포넌트 스캔을 하지 않아 위 @Import 만 올라간다.
    @SpringBootConfiguration
    static class TestApplication {
    }
}
