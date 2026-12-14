package com.sapari.customer.infrastructure.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.Base64;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("배송지 필드 암호기 테스트")
class AddressFieldCipherTest {

    private static final String KEY_V1 = key((byte) 1);
    private static final String KEY_V2 = key((byte) 2);

    @Test
    @DisplayName("암호문에 평문이 드러나지 않고, 복호화하면 원문으로 돌아온다")
    void roundTrip() {
        AddressFieldCipher cipher = cipher("v1", Map.of("v1", KEY_V1));

        String encrypted = cipher.encrypt("서울시 강남구 테헤란로 1");

        assertThat(encrypted).doesNotContain("서울시").startsWith("v1:");
        assertThat(cipher.decrypt(encrypted)).isEqualTo("서울시 강남구 테헤란로 1");
    }

    @Test
    @DisplayName("같은 평문도 매번 다른 암호문이 된다")
    void randomIv() {
        AddressFieldCipher cipher = cipher("v1", Map.of("v1", KEY_V1));

        assertThat(cipher.encrypt("010-1234-5678")).isNotEqualTo(cipher.encrypt("010-1234-5678"));
    }

    @Test
    @DisplayName("키를 교체한 뒤에도 이전 키로 만든 암호문을 읽고, 새 값은 새 키로 쓴다")
    void keyRotation() {
        String old = cipher("v1", Map.of("v1", KEY_V1)).encrypt("홍길동");
        AddressFieldCipher rotated = cipher("v2", Map.of("v1", KEY_V1, "v2", KEY_V2));

        assertThat(rotated.decrypt(old)).isEqualTo("홍길동");
        assertThat(rotated.encrypt("홍길동")).startsWith("v2:");
    }

    @Test
    @DisplayName("변조된 암호문은 복호화하지 않는다")
    void tamperRejected() {
        AddressFieldCipher cipher = cipher("v1", Map.of("v1", KEY_V1));
        String encrypted = cipher.encrypt("홍길동");
        byte[] raw = Base64.getDecoder().decode(encrypted.substring("v1:".length()));
        raw[raw.length - 1] ^= 1;
        String tampered = "v1:" + Base64.getEncoder().encodeToString(raw);

        assertThatThrownBy(() -> cipher.decrypt(tampered)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("모르는 키 id 의 암호문은 복호화하지 않는다")
    void unknownKeyRejected() {
        String encrypted = cipher("v1", Map.of("v1", KEY_V1)).encrypt("홍길동");

        assertThatThrownBy(() -> cipher("v2", Map.of("v2", KEY_V2)).decrypt(encrypted))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("활성 키가 키 목록에 없거나 32바이트가 아니면 기동하지 않는다")
    void invalidProperties() {
        assertThatThrownBy(() -> new AddressEncryptionProperties("v9", Map.of("v1", KEY_V1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AddressEncryptionProperties("v1",
                Map.of("v1", Base64.getEncoder().encodeToString(new byte[16]))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("설정 toString 에 키 원문이 남지 않는다")
    void toStringHidesKeys() {
        assertThat(new AddressEncryptionProperties("v1", Map.of("v1", KEY_V1)).toString()).doesNotContain(KEY_V1);
    }

    private static AddressFieldCipher cipher(String activeKeyId, Map<String, String> keys) {
        return new AddressFieldCipher(new AddressEncryptionProperties(activeKeyId, keys));
    }

    private static String key(byte fill) {
        byte[] bytes = new byte[32];
        Arrays.fill(bytes, fill);
        return Base64.getEncoder().encodeToString(bytes);
    }
}
