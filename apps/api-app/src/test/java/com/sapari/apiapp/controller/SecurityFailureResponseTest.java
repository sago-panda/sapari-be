package com.sapari.apiapp.controller;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import jakarta.servlet.http.Cookie;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import com.sapari.apiapp.config.ApiSecurityConfig;
import com.sapari.apiapp.controller.customer.CustomerAuthController;
import com.sapari.apiapp.controller.notification.NotificationDeviceTokenController;
import com.sapari.apiapp.controller.notification.NotificationInboxController;
import com.sapari.apiapp.controller.notification.NotificationSettingsController;
import com.sapari.apiapp.controller.seller.SellerAuthController;
import com.sapari.common.securityjwt.store.AccessTokenRevocationChecker;
import com.sapari.common.securityjwt.store.SessionRevocationChecker;
import com.sapari.common.securityjwt.jwt.JwtTokenProvider;
import com.sapari.global.time.TimeProvider;
import com.sapari.customer.infrastructure.oauth.CookieOAuth2AuthorizationRequestRepository;
import com.sapari.customer.infrastructure.oauth.CustomerOAuth2FailureHandler;
import com.sapari.customer.infrastructure.oauth.CustomerOAuth2SuccessHandler;
import com.sapari.customer.infrastructure.oauth.CustomerOAuth2UserService;
import com.sapari.customer.command.CustomerLogoutCommand;
import com.sapari.customer.port.CustomerAuthUseCase;
import com.sapari.seller.command.SellerLogoutCommand;
import com.sapari.seller.port.SellerAuthUseCase;
import com.sapari.notification.port.DeviceTokenUseCase;
import com.sapari.notification.port.InboxUseCase;
import com.sapari.notification.port.NotificationSettingsUseCase;

@WebMvcTest(controllers = {CustomerAuthController.class, SellerAuthController.class, NotificationDeviceTokenController.class,
        NotificationSettingsController.class, NotificationInboxController.class})
@Import({
        // 중첩 TestApplication 은 컴포넌트 스캔을 하지 않아 컨트롤러를 직접 올린다(로그아웃처럼 필터를 통과하는 요청용).
        CustomerAuthController.class,
        SellerAuthController.class,
        NotificationDeviceTokenController.class,
        NotificationSettingsController.class,
        NotificationInboxController.class,
        ApiSecurityConfig.class,
        com.sapari.common.web.config.CommonWebMvcConfig.class,
        TimeProvider.class,
        SecurityFailureResponseTest.FixedClockConfig.class
})
@TestPropertySource(properties = "jwt.refresh-token-expiration-seconds=1209600")
@DisplayName("인증/인가 실패 응답 테스트")
class SecurityFailureResponseTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CustomerAuthUseCase customerAuthUseCase;

    @MockitoBean
    private SellerAuthUseCase sellerAuthUseCase;

    @MockitoBean
    private DeviceTokenUseCase deviceTokenUseCase;

    @MockitoBean
    private NotificationSettingsUseCase notificationSettingsUseCase;

    @MockitoBean
    private InboxUseCase inboxUseCase;

    @MockitoBean
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @MockitoBean
    private AccessTokenRevocationChecker accessTokenRevocationChecker;

    @MockitoBean
    private SessionRevocationChecker sessionRevocationChecker;

    @MockitoBean
    private CustomerOAuth2UserService customerOAuth2UserService;

    @MockitoBean
    private CustomerOAuth2SuccessHandler customerOAuth2SuccessHandler;

    @MockitoBean
    private CustomerOAuth2FailureHandler customerOAuth2FailureHandler;

    @MockitoBean
    private CookieOAuth2AuthorizationRequestRepository cookieOAuth2AuthorizationRequestRepository;

    @MockitoBean
    private ClientRegistrationRepository clientRegistrationRepository;

    @Test
    @DisplayName("미인증 사용자가 고객 보호 API에 접근하면 401 ErrorResponse를 반환한다")
    void unauthenticatedCustomerRequestReturnsUnauthorizedErrorResponse() throws Exception {
        mockMvc.perform(get("/api/v1/customers/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.status").value(401))
                .andExpect(jsonPath("$.error.message").value("인증이 필요합니다."));
    }

    @Test
    @DisplayName("미인증 사용자가 알림 API에 접근하면 401 ErrorResponse를 반환한다")
    void unauthenticatedNotificationRequestReturnsUnauthorized() throws Exception {
        mockMvc.perform(post("/api/v1/notifications/device-tokens")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\": \"fcm-token\", \"platform\": \"IOS\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.status").value(401));
        mockMvc.perform(post("/api/v1/notifications/device-tokens/unregister")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\": \"fcm-token\"}"))
                .andExpect(status().isUnauthorized());
        // 매처 /api/v1/notifications/** 가 뒤 세그먼트 없는 목록 경로도 덮는다(컨트롤러 없이 재면 401, 대조 경로 404).
        mockMvc.perform(get("/api/v1/notifications")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/notifications/settings")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/notifications/unread-count")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/notifications/read-all")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("구매자·판매자 모두 알림 API를 쓴다 — 판매자 알림도 푸시로 간다")
    void bothRolesReachNotificationApi() throws Exception {
        for (String role : new String[]{"USER", "SELLER"}) {
            mockMvc.perform(post("/api/v1/notifications/device-tokens")
                            .with(user("019e6e30-ea61-7392-8123-1047154d4660").roles(role))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"token\": \"fcm-token\", \"platform\": \"IOS\"}"))
                    .andExpect(status().isNoContent());
        }
    }

    @Test
    @DisplayName("USER 권한 사용자가 판매자 보호 API에 접근하면 403 ErrorResponse를 반환한다")
    void userRoleSellerRequestReturnsForbiddenErrorResponse() throws Exception {
        mockMvc.perform(get("/api/v1/sellers/auth/me")
                        .with(user("019e6e30-ea61-7392-8123-1047154d4660").roles("USER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.status").value(403))
                .andExpect(jsonPath("$.error.message").value("접근 권한이 없습니다."));
    }

    @Test
    @DisplayName("미인증 사용자가 고객 프로필 이미지 변경 API에 접근하면 401 ErrorResponse를 반환한다")
    void unauthenticatedCustomerProfileImageUpdateReturnsUnauthorizedErrorResponse() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "profile.png",
                MediaType.IMAGE_PNG_VALUE,
                new byte[] {1, 2, 3}
        );

        mockMvc.perform(multipart("/api/v1/customers/auth/me/profile-image")
                        .file(file)
                        .with(request -> {
                            request.setMethod("PUT");
                            return request;
                        }))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.status").value(401))
                .andExpect(jsonPath("$.error.message").value("인증이 필요합니다."));
    }

    @Test
    @DisplayName("미인증 사용자가 고객 프로필 이미지 삭제 API에 접근하면 401 ErrorResponse를 반환한다")
    void unauthenticatedCustomerProfileImageDeleteReturnsUnauthorizedErrorResponse() throws Exception {
        mockMvc.perform(delete("/api/v1/customers/auth/me/profile-image"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.status").value(401))
                .andExpect(jsonPath("$.error.message").value("인증이 필요합니다."));
    }

    @Test
    @DisplayName("USER 권한 사용자가 판매자 프로필 이미지 변경 API에 접근하면 403 ErrorResponse를 반환한다")
    void userRoleSellerProfileImageUpdateReturnsForbiddenErrorResponse() throws Exception {
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "profile.png",
                MediaType.IMAGE_PNG_VALUE,
                new byte[] {1, 2, 3}
        );

        mockMvc.perform(multipart("/api/v1/sellers/auth/me/profile-image")
                        .file(file)
                        .with(user("019e6e30-ea61-7392-8123-1047154d4660").roles("USER"))
                        .with(request -> {
                            request.setMethod("PUT");
                            return request;
                        }))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.status").value(403))
                .andExpect(jsonPath("$.error.message").value("접근 권한이 없습니다."));
    }

    @Test
    @DisplayName("USER 권한 사용자가 판매자 프로필 이미지 삭제 API에 접근하면 403 ErrorResponse를 반환한다")
    void userRoleSellerProfileImageDeleteReturnsForbiddenErrorResponse() throws Exception {
        mockMvc.perform(delete("/api/v1/sellers/auth/me/profile-image")
                        .with(user("019e6e30-ea61-7392-8123-1047154d4660").roles("USER")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.status").value(403))
                .andExpect(jsonPath("$.error.message").value("접근 권한이 없습니다."));
    }

    @Test
    @DisplayName("고객은 Access Token 없이 refresh 쿠키만으로 로그아웃하고 쿠키가 지워진다")
    void customerLogoutWithRefreshCookieOnly() throws Exception {
        mockMvc.perform(post("/api/v1/customers/auth/logout")
                        .cookie(new Cookie("refresh_token", "refresh-token-value")))
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.SET_COOKIE,
                        org.hamcrest.Matchers.allOf(
                                org.hamcrest.Matchers.startsWith("refresh_token=;"),
                                org.hamcrest.Matchers.containsString("Max-Age=0"))));

        verify(customerAuthUseCase).logout(new CustomerLogoutCommand("refresh-token-value"));
    }

    @Test
    @DisplayName("판매자는 Access Token 없이 refresh 쿠키만으로 로그아웃하고, 쿠키가 없어도 같은 204 를 받는다")
    void sellerLogoutWithRefreshCookieOnlyAndIdempotent() throws Exception {
        mockMvc.perform(post("/api/v1/sellers/auth/logout")
                        .cookie(new Cookie("refresh_token", "refresh-token-value")))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/api/v1/sellers/auth/logout"))
                .andExpect(status().isNoContent())
                .andExpect(header().string(HttpHeaders.SET_COOKIE,
                        org.hamcrest.Matchers.containsString("Max-Age=0")));

        verify(sellerAuthUseCase).logout(new SellerLogoutCommand("refresh-token-value"));
        verify(sellerAuthUseCase).logout(new SellerLogoutCommand(null));
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedClockConfig {

        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse("2025-01-01T00:00:00Z"), ZoneOffset.UTC);
        }
    }

    @SpringBootConfiguration
    static class TestApplication {
    }
}
