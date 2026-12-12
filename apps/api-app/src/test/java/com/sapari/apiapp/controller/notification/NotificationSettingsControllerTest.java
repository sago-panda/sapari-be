package com.sapari.apiapp.controller.notification;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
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
import com.sapari.notification.command.ChangeNotificationSettingsCommand;
import com.sapari.notification.port.NotificationSettingsUseCase;
import com.sapari.notification.view.NotificationSettingsView;

class NotificationSettingsControllerTest {

    static final UUID USER_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");
    static final Instant CONSENTED = Instant.parse("2026-12-09T03:00:00Z");

    final NotificationSettingsUseCase useCase = mock(NotificationSettingsUseCase.class);
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        TimeProvider timeProvider = mock(TimeProvider.class);
        given(timeProvider.now()).willReturn(Instant.parse("2026-12-09T00:00:00Z"));
        mvc = MockMvcBuilders.standaloneSetup(new NotificationSettingsController(useCase))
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
    void 조회는_봉투에_담아_200() throws Exception {
        given(useCase.get(USER_ID)).willReturn(new NotificationSettingsView(true, true, true, false, null));

        mvc.perform(get("/api/v1/notifications/settings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.restockEnabled").value(true))
                .andExpect(jsonPath("$.data.marketingEnabled").value(false))
                .andExpect(jsonPath("$.data.marketingConsentedAt").doesNotExist());
    }

    @Test
    void 변경은_네_값을_넘기고_바뀐_설정을_200() throws Exception {
        given(useCase.change(new ChangeNotificationSettingsCommand(USER_ID, false, true, true, true)))
                .willReturn(new NotificationSettingsView(false, true, true, true, CONSENTED));

        mvc.perform(put("/api/v1/notifications/settings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"restockEnabled": false, "couponExpiryEnabled": true,
                                 "gradeChangeEnabled": true, "marketingEnabled": true}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.restockEnabled").value(false))
                .andExpect(jsonPath("$.data.marketingConsentedAt").exists());
    }

    /** 부분 변경이 아니다 — 빠진 값을 false 로 읽으면 사용자가 모르는 사이 수신이 꺼진다. */
    @Test
    void 값이_하나라도_빠지면_400() throws Exception {
        mvc.perform(put("/api/v1/notifications/settings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"restockEnabled": false, "couponExpiryEnabled": true, "gradeChangeEnabled": true}
                                """))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(useCase);
    }
}
