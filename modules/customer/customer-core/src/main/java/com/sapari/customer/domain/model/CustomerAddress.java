package com.sapari.customer.domain.model;

import java.util.UUID;
import java.util.regex.Pattern;

import com.sapari.customer.domain.exception.CustomerErrorCode;
import com.sapari.customer.domain.exception.CustomerException;

/**
 * 구매자 배송지. 길이 제한은 평문 기준이다 — 저장은 암호문이라 컬럼이 text 다(V202612141000).
 * 별칭이 비면 수령인 이름을 쓴다(user_addresses.alias 는 NOT NULL, 명세 요청에는 별칭이 없다).
 */
public record CustomerAddress(
        UUID id,
        UUID userId,
        String alias,
        String recipientName,
        String phone,
        String postalCode,
        String address,
        String addressDetail,
        boolean isDefault
) {

    public static final int MAX_PER_USER = 10;

    private static final Pattern PHONE = Pattern.compile("^[0-9-]{8,20}$");
    private static final Pattern POSTAL_CODE = Pattern.compile("^[0-9]{5}$");

    public CustomerAddress {
        if (userId == null) {
            throw invalid();
        }
        recipientName = required(recipientName, 50);
        alias = alias == null || alias.isBlank() ? recipientName : required(alias, 50);
        phone = required(phone, 20);
        postalCode = required(postalCode, 10);
        address = required(address, 255);
        addressDetail = addressDetail == null || addressDetail.isBlank() ? null : required(addressDetail, 100);
        if (!PHONE.matcher(phone).matches() || !POSTAL_CODE.matcher(postalCode).matches()) {
            throw invalid();
        }
    }

    public static CustomerAddress create(UUID userId, String alias, String recipientName, String phone,
                                         String postalCode, String address, String addressDetail, boolean isDefault) {
        return new CustomerAddress(null, userId, alias, recipientName, phone, postalCode, address, addressDetail,
                isDefault);
    }

    public CustomerAddress withDetails(String alias, String recipientName, String phone, String postalCode,
                                       String address, String addressDetail) {
        return new CustomerAddress(id, userId, alias, recipientName, phone, postalCode, address, addressDetail,
                isDefault);
    }

    public CustomerAddress asDefault() {
        return new CustomerAddress(id, userId, alias, recipientName, phone, postalCode, address, addressDetail, true);
    }

    private static String required(String value, int maxLength) {
        if (value == null || value.isBlank()) {
            throw invalid();
        }
        String trimmed = value.strip();
        if (trimmed.length() > maxLength) {
            throw invalid();
        }
        return trimmed;
    }

    private static CustomerException invalid() {
        return new CustomerException(CustomerErrorCode.INVALID_ADDRESS);
    }
}
