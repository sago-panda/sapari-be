package com.sapari.apiapp.controller.seller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.sapari.common.web.exception.GlobalExceptionHandler;
import com.sapari.common.web.security.CurrentUserIdArgumentResolver;
import com.sapari.global.time.TimeProvider;
import com.sapari.seller.command.CreateShippingPolicyCommand;
import com.sapari.seller.model.ShippingPolicyType;
import com.sapari.seller.port.SellerShippingPolicyUseCase;
import com.sapari.seller.view.ShippingPolicyView;

@DisplayName("판매자 배송비 정책 컨트롤러 테스트")
class SellerShippingPolicyControllerTest {

    private static final UUID SELLER_ID = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID POLICY_ID = UUID.fromString("00000000-0000-0000-0000-0000000000b1");

    private final SellerShippingPolicyUseCase useCase = mock(SellerShippingPolicyUseCase.class);
    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new SellerShippingPolicyController(useCase))
            .setCustomArgumentResolvers(new CurrentUserIdArgumentResolver())
            .setControllerAdvice(new GlobalExceptionHandler(new TimeProvider(
                    Clock.fixed(Instant.parse("2026-12-14T00:00:00Z"), ZoneOffset.UTC))))
            .build();

    @BeforeEach
    void authenticateSeller() {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(SELLER_ID.toString(), null, List.of()));
    }

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("정책 생성은 로그인한 판매자 id로 명령을 만들고 201과 정책을 돌려준다")
    void createReturnsCreatedPolicy() throws Exception {
        when(useCase.create(any())).thenReturn(new ShippingPolicyView(
                POLICY_ID, "기본 배송비", ShippingPolicyType.FREE_ABOVE_THRESHOLD, 3_000, 50_000, true, true));

        mockMvc.perform(post("/api/v1/sellers/shipping-policies")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "기본 배송비",
                                  "policyType": "FREE_ABOVE_THRESHOLD",
                                  "fixedFee": 3000,
                                  "freeThreshold": 50000,
                                  "isDefault": true
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value(POLICY_ID.toString()))
                .andExpect(jsonPath("$.data.name").value("기본 배송비"))
                .andExpect(jsonPath("$.data.policyType").value("FREE_ABOVE_THRESHOLD"))
                .andExpect(jsonPath("$.data.fixedFee").value(3000))
                .andExpect(jsonPath("$.data.freeThreshold").value(50000))
                .andExpect(jsonPath("$.data.isActive").value(true))
                .andExpect(jsonPath("$.data.isDefault").value(true));

        ArgumentCaptor<CreateShippingPolicyCommand> captor = ArgumentCaptor.forClass(CreateShippingPolicyCommand.class);
        verify(useCase).create(captor.capture());
        assertThat(captor.getValue()).isEqualTo(new CreateShippingPolicyCommand(
                SELLER_ID, "기본 배송비", ShippingPolicyType.FREE_ABOVE_THRESHOLD, 3_000, 50_000, true));
    }

    @Test
    @DisplayName("isDefault를 빼고 보내면 기본 지정 없이 만든다")
    void createWithoutIsDefault() throws Exception {
        when(useCase.create(any())).thenReturn(new ShippingPolicyView(
                POLICY_ID, "무료배송", ShippingPolicyType.ALWAYS_FREE, 0, null, true, false));

        mockMvc.perform(post("/api/v1/sellers/shipping-policies")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "name": "무료배송", "policyType": "ALWAYS_FREE" }
                                """))
                .andExpect(status().isCreated());

        ArgumentCaptor<CreateShippingPolicyCommand> captor = ArgumentCaptor.forClass(CreateShippingPolicyCommand.class);
        verify(useCase).create(captor.capture());
        assertThat(captor.getValue()).isEqualTo(new CreateShippingPolicyCommand(
                SELLER_ID, "무료배송", ShippingPolicyType.ALWAYS_FREE, null, null, false));
    }

    @Test
    @DisplayName("이름이 비었거나 50자를 넘거나 유형이 없으면 400으로 거절하고 유스케이스를 부르지 않는다")
    void rejectsInvalidRequest() throws Exception {
        for (String body : List.of(
                """
                { "name": " ", "policyType": "FIXED", "fixedFee": 3000 }
                """,
                """
                { "name": "%s", "policyType": "FIXED", "fixedFee": 3000 }
                """.formatted("가".repeat(51)),
                """
                { "name": "고정", "fixedFee": 3000 }
                """)) {
            mockMvc.perform(post("/api/v1/sellers/shipping-policies")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.success").value(false));
        }

        verifyNoInteractions(useCase);
    }

    @Test
    @DisplayName("정책 목록은 로그인한 판매자의 정책을 200으로 돌려준다")
    void listReturnsSellerPolicies() throws Exception {
        when(useCase.getMyPolicies(SELLER_ID)).thenReturn(List.of(
                new ShippingPolicyView(POLICY_ID, "무료배송", ShippingPolicyType.ALWAYS_FREE, 0, null, true, true)));

        mockMvc.perform(get("/api/v1/sellers/shipping-policies"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(POLICY_ID.toString()))
                .andExpect(jsonPath("$.data[0].policyType").value("ALWAYS_FREE"))
                .andExpect(jsonPath("$.data[0].fixedFee").value(0))
                .andExpect(jsonPath("$.data[0].isDefault").value(true));
    }
}
