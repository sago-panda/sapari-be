package com.sapari.apiapp.controller.notification;

import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.sapari.common.web.exception.GlobalExceptionHandler;
import com.sapari.common.web.security.CurrentUserIdArgumentResolver;
import com.sapari.global.time.TimeProvider;
import com.sapari.notification.command.DevicePlatform;
import com.sapari.notification.command.RegisterDeviceTokenCommand;
import com.sapari.notification.command.UnregisterDeviceTokenCommand;
import com.sapari.notification.port.DeviceTokenUseCase;

class NotificationDeviceTokenControllerTest {

    static final UUID USER_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");

    final DeviceTokenUseCase useCase = mock(DeviceTokenUseCase.class);
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        TimeProvider timeProvider = mock(TimeProvider.class);
        org.mockito.BDDMockito.given(timeProvider.now()).willReturn(Instant.parse("2026-12-09T00:00:00Z"));
        mvc = MockMvcBuilders.standaloneSetup(new NotificationDeviceTokenController(useCase))
                .setCustomArgumentResolvers(new CurrentUserIdArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler(timeProvider))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                USER_ID.toString(), null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
    }

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void 등록은_로그인_사용자의_토큰으로_넘기고_204() throws Exception {
        mvc.perform(post("/api/v1/notifications/device-tokens")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"token": "fcm-token", "platform": "IOS", "deviceName": "iphone"}
                                """))
                .andExpect(status().isNoContent());

        then(useCase).should().register(
                new RegisterDeviceTokenCommand(USER_ID, "fcm-token", DevicePlatform.IOS, "iphone"));
    }

    @Test
    void 해제는_로그인_사용자의_토큰으로_넘기고_204() throws Exception {
        mvc.perform(post("/api/v1/notifications/device-tokens/unregister")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"token": "fcm-token"}
                                """))
                .andExpect(status().isNoContent());

        then(useCase).should().unregister(new UnregisterDeviceTokenCommand(USER_ID, "fcm-token"));
    }

    @Test
    void 빈_토큰은_400() throws Exception {
        mvc.perform(post("/api/v1/notifications/device-tokens")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"token": " ", "platform": "IOS"}
                                """))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(useCase);
    }

    @Test
    void 모르는_플랫폼은_400() throws Exception {
        mvc.perform(post("/api/v1/notifications/device-tokens")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"token": "fcm-token", "platform": "BLACKBERRY"}
                                """))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(useCase);
    }

    @Test
    void 토큰_길이가_컬럼을_넘으면_400() throws Exception {
        mvc.perform(post("/api/v1/notifications/device-tokens")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\": \"" + "a".repeat(256) + "\", \"platform\": \"WEB\"}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(useCase);
    }
}
