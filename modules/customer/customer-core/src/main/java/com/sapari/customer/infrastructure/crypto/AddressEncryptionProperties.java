package com.sapari.customer.infrastructure.crypto;

import java.util.Base64;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 배송지 개인정보(수령인·연락처·주소) 컬럼 암호화 키. 키 교체는 새 id 를 추가하고 active-key-id 를 옮긴다 —
 * 이전 키는 그 키로 쓴 행이 남아 있는 동안 지우지 않는다(복호화 불가).
 * 키 원문이 기동 실패 로그에 남지 않도록 값 없는 고정 메시지로 검증한다.
 */
@ConfigurationProperties(prefix = "customer.address.encryption")
public record AddressEncryptionProperties(
        String activeKeyId,
        Map<String, String> keys
) {

    private static final int AES_256_KEY_BYTES = 32;

    public AddressEncryptionProperties {
        if (keys == null || keys.isEmpty()) {
            throw new IllegalArgumentException("customer.address.encryption.keys 는 필수입니다.");
        }
        if (activeKeyId == null || !keys.containsKey(activeKeyId)) {
            throw new IllegalArgumentException("customer.address.encryption.active-key-id 는 keys 에 있는 id 여야 합니다.");
        }
        keys.forEach((id, key) -> {
            if (id.contains(":")) {
                throw new IllegalArgumentException("customer.address.encryption.keys 의 id 에는 ':' 를 쓸 수 없습니다.");
            }
            if (decodeKey(key).length != AES_256_KEY_BYTES) {
                throw new IllegalArgumentException(
                        "customer.address.encryption.keys 의 값은 32바이트를 Base64 로 인코딩한 값이어야 합니다.");
            }
        });
        keys = Map.copyOf(keys);
    }

    public byte[] keyBytes(String keyId) {
        String key = keys.get(keyId);
        return key == null ? null : decodeKey(key);
    }

    private static byte[] decodeKey(String encodedKey) {
        try {
            return Base64.getDecoder().decode(encodedKey);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new IllegalArgumentException("customer.address.encryption.keys 의 값은 Base64 형식이어야 합니다.");
        }
    }

    @Override
    public String toString() {
        return "AddressEncryptionProperties[activeKeyId=" + activeKeyId + ", keys=" + keys.keySet() + "=***]";
    }
}
