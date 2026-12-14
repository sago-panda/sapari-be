package com.sapari.seller.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import com.sapari.seller.command.CreateShippingPolicyCommand;
import com.sapari.seller.domain.model.ShippingPolicy;
import com.sapari.seller.domain.repository.ShippingPolicyRepository;
import com.sapari.seller.model.ShippingPolicyType;
import com.sapari.seller.view.ShippingPolicyView;

@DisplayName("판매자 배송비 정책 서비스 테스트")
class SellerShippingPolicyServiceTest {

    private static final UUID SELLER_ID = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID SAVED_ID = UUID.fromString("00000000-0000-0000-0000-0000000000b1");

    private final ShippingPolicyRepository repository = mock(ShippingPolicyRepository.class);
    private final SellerShippingPolicyService service = new SellerShippingPolicyService(repository);

    @Test
    @DisplayName("정책이 없는 판매자의 첫 정책은 기본 지정 요청이 없어도 기본 정책이 된다")
    void firstPolicyBecomesDefault() {
        when(repository.existsBySellerId(SELLER_ID)).thenReturn(false);
        when(repository.save(any())).thenAnswer(invocation -> withId(invocation.getArgument(0)));

        ShippingPolicyView view = service.create(command(false));

        assertThat(savedPolicy().isDefault()).isTrue();
        assertThat(view.isDefault()).isTrue();
        verify(repository, never()).clearDefault(any());
    }

    @Test
    @DisplayName("기본 지정을 요청하면 기존 기본 정책을 해제한 뒤 새 정책을 기본으로 저장한다")
    void defaultRequestReplacesExistingDefault() {
        when(repository.existsBySellerId(SELLER_ID)).thenReturn(true);
        when(repository.save(any())).thenAnswer(invocation -> withId(invocation.getArgument(0)));

        service.create(command(true));

        InOrder order = inOrder(repository);
        order.verify(repository).clearDefault(SELLER_ID);
        order.verify(repository).save(any());
        assertThat(savedPolicy().isDefault()).isTrue();
    }

    @Test
    @DisplayName("기존 정책이 있고 기본 지정을 요청하지 않으면 기본 정책을 건드리지 않는다")
    void nonDefaultKeepsExistingDefault() {
        when(repository.existsBySellerId(SELLER_ID)).thenReturn(true);
        when(repository.save(any())).thenAnswer(invocation -> withId(invocation.getArgument(0)));

        ShippingPolicyView view = service.create(command(false));

        verify(repository, never()).clearDefault(any());
        assertThat(view).isEqualTo(new ShippingPolicyView(
                SAVED_ID, "기본 배송비", ShippingPolicyType.FREE_ABOVE_THRESHOLD, 3_000, 50_000, true, false));
    }

    @Test
    @DisplayName("목록은 판매자 본인의 정책을 저장소 순서 그대로 돌려준다")
    void listsSellerPolicies() {
        UUID secondId = UUID.fromString("00000000-0000-0000-0000-0000000000b2");
        when(repository.findAllBySellerId(SELLER_ID)).thenReturn(List.of(
                new ShippingPolicy(SAVED_ID, SELLER_ID, "무료배송", ShippingPolicyType.ALWAYS_FREE, 0, null, true, true),
                new ShippingPolicy(secondId, SELLER_ID, "고정", ShippingPolicyType.FIXED, 3_000, null, true, false)
        ));

        List<ShippingPolicyView> views = service.getMyPolicies(SELLER_ID);

        assertThat(views).containsExactly(
                new ShippingPolicyView(SAVED_ID, "무료배송", ShippingPolicyType.ALWAYS_FREE, 0, null, true, true),
                new ShippingPolicyView(secondId, "고정", ShippingPolicyType.FIXED, 3_000, null, true, false)
        );
    }

    private static CreateShippingPolicyCommand command(boolean isDefault) {
        return new CreateShippingPolicyCommand(
                SELLER_ID, "기본 배송비", ShippingPolicyType.FREE_ABOVE_THRESHOLD, 3_000, 50_000, isDefault);
    }

    private static ShippingPolicy withId(ShippingPolicy policy) {
        return new ShippingPolicy(SAVED_ID, policy.sellerId(), policy.name(), policy.policyType(),
                policy.fixedFee(), policy.freeThreshold(), policy.active(), policy.isDefault());
    }

    private ShippingPolicy savedPolicy() {
        ArgumentCaptor<ShippingPolicy> captor = ArgumentCaptor.forClass(ShippingPolicy.class);
        verify(repository).save(captor.capture());
        return captor.getValue();
    }
}
