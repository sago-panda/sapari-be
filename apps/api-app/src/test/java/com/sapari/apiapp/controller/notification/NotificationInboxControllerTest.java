package com.sapari.apiapp.controller.notification;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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

import com.sapari.common.page.CursorPage;
import com.sapari.common.page.InvalidCursorException;
import com.sapari.common.web.exception.GlobalExceptionHandler;
import com.sapari.common.web.security.CurrentUserIdArgumentResolver;
import com.sapari.global.time.TimeProvider;
import com.sapari.notification.command.InboxQuery;
import com.sapari.notification.command.ReadNotificationCommand;
import com.sapari.notification.port.InboxUseCase;
import com.sapari.notification.view.InboxItemView;
import com.sapari.notification.view.InboxSource;
import com.sapari.notification.view.UnreadCountView;

class NotificationInboxControllerTest {

    static final UUID USER_ID = UUID.fromString("55555555-5555-5555-5555-555555555555");

    final InboxUseCase useCase = mock(InboxUseCase.class);
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        TimeProvider timeProvider = mock(TimeProvider.class);
        given(timeProvider.now()).willReturn(Instant.parse("2026-12-09T00:00:00Z"));
        mvc = MockMvcBuilders.standaloneSetup(new NotificationInboxController(useCase))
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
    void 커서와_크기를_넘기고_페이지를_봉투에_담아_200() throws Exception {
        UUID id = UUID.randomUUID();
        given(useCase.list(new InboxQuery(USER_ID, "abc", 10))).willReturn(new CursorPage<>(List.of(
                new InboxItemView(InboxSource.BROADCAST, id, "LIVE_STARTED", "t", "m", null, null,
                        Instant.parse("2026-12-08T00:00:00Z"), false)), "next", true));

        mvc.perform(get("/api/v1/notifications").param("cursor", "abc").param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].id").value(id.toString()))
                .andExpect(jsonPath("$.data.content[0].source").value("BROADCAST"))
                .andExpect(jsonPath("$.data.content[0].read").value(false))
                .andExpect(jsonPath("$.data.nextCursor").value("next"))
                .andExpect(jsonPath("$.data.hasNext").value(true));
    }

    @Test
    void 커서가_없으면_첫_페이지다() throws Exception {
        given(useCase.list(new InboxQuery(USER_ID, null, null))).willReturn(new CursorPage<>(List.of(), null, false));

        mvc.perform(get("/api/v1/notifications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hasNext").value(false));
    }

    @Test
    void 깨진_커서는_400() throws Exception {
        given(useCase.list(any())).willThrow(new InvalidCursorException("커서 형식 오류"));

        mvc.perform(get("/api/v1/notifications").param("cursor", "%%%"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 안_읽은_수는_봉투에_담아_200() throws Exception {
        given(useCase.unreadCount(USER_ID)).willReturn(new UnreadCountView(100));

        mvc.perform(get("/api/v1/notifications/unread-count"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.count").value(100));
    }

    @Test
    void 하나_읽음은_출처와_id_를_넘기고_204() throws Exception {
        UUID id = UUID.randomUUID();

        mvc.perform(post("/api/v1/notifications/read")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"source\": \"BROADCAST\", \"id\": \"" + id
                                + "\", \"createdAt\": \"2026-12-08T00:00:00.123456Z\"}"))
                .andExpect(status().isNoContent());

        verify(useCase).read(new ReadNotificationCommand(USER_ID, InboxSource.BROADCAST, id,
                Instant.parse("2026-12-08T00:00:00.123456Z")));
    }

    @Test
    void 출처나_id_나_생성_시각이_없거나_모르는_출처면_400() throws Exception {
        for (String body : new String[]{
                "{\"id\": \"" + UUID.randomUUID() + "\"}",
                "{\"source\": \"PERSONAL\"}",
                "{\"source\": \"SOMETHING\", \"id\": \"" + UUID.randomUUID() + "\"}",
                "{\"source\": \"PERSONAL\", \"id\": \"" + UUID.randomUUID() + "\"}"}) {
            mvc.perform(post("/api/v1/notifications/read").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }

        verifyNoInteractions(useCase);
    }

    @Test
    void 전체_읽음은_204() throws Exception {
        mvc.perform(post("/api/v1/notifications/read-all"))
                .andExpect(status().isNoContent());

        verify(useCase).readAll(USER_ID);
    }
}
