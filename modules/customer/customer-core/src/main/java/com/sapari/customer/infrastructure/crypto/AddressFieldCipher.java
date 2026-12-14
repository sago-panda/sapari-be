package com.sapari.customer.infrastructure.crypto;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.stereotype.Component;

/**
 * 배송지 개인정보 컬럼을 AES-256-GCM 으로 암호화한다. 저장 형식은 {@code <keyId>:<Base64(IV ‖ 암호문+태그)>} —
 * 키 id 를 앞에 두어 키를 교체해도 이전 행을 읽는다. 쓰기는 항상 활성 키로 한다.
 * 복호화 실패(변조·모르는 키)는 데이터 손상이나 키 설정 누락이라 {@link IllegalStateException} 으로 올린다.
 */
@Component
public class AddressFieldCipher {

    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final AddressEncryptionProperties properties;
    private final SecureRandom random = new SecureRandom();

    public AddressFieldCipher(AddressEncryptionProperties properties) {
        this.properties = properties;
    }

    public String encrypt(String plaintext) {
        if (plaintext == null) {
            return null;
        }
        String keyId = properties.activeKeyId();
        byte[] iv = new byte[IV_BYTES];
        random.nextBytes(iv);
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, key(keyId), new GCMParameterSpec(TAG_BITS, iv));
            byte[] encrypted = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            byte[] payload = ByteBuffer.allocate(IV_BYTES + encrypted.length).put(iv).put(encrypted).array();
            return keyId + ":" + Base64.getEncoder().encodeToString(payload);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("배송지 필드를 암호화하지 못했습니다.", e);
        }
    }

    public String decrypt(String stored) {
        if (stored == null) {
            return null;
        }
        int separator = stored.indexOf(':');
        if (separator < 0) {
            throw new IllegalStateException("배송지 필드 암호문 형식이 올바르지 않습니다.");
        }
        String keyId = stored.substring(0, separator);
        if (properties.keyBytes(keyId) == null) {
            throw new IllegalStateException("배송지 필드 암호화 키를 찾을 수 없습니다. keyId=" + keyId);
        }
        try {
            byte[] payload = Base64.getDecoder().decode(stored.substring(separator + 1));
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key(keyId), new GCMParameterSpec(TAG_BITS, payload, 0, IV_BYTES));
            byte[] plain = cipher.doFinal(payload, IV_BYTES, payload.length - IV_BYTES);
            return new String(plain, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("배송지 필드를 복호화하지 못했습니다. keyId=" + keyId, e);
        }
    }

    private SecretKeySpec key(String keyId) {
        return new SecretKeySpec(properties.keyBytes(keyId), "AES");
    }
}
