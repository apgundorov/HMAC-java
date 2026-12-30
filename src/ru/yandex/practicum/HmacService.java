package ru.yandex.practicum;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;

final class HmacService {
    private static final String ALGORITHM = "HmacSHA256";
    private final SecretKeySpec key;

    // подготавливаем секретный ключ для HMAC
    HmacService(byte[] secret) {
        key = new SecretKeySpec(secret, ALGORITHM);
    }

    // подписываем сообщение и кодируем подпись для передачи в JSON
    String sign(String message) {
        return Codec.encode(mac(message));
    }

    // вычисляем подпись заново и сравниваем её с полученной
    boolean verify(String message, String signature) {
        return MessageDigest.isEqual(mac(message), Codec.decodeSignature(signature));
    }

    // переводим сообщение в UTF-8 и вычисляем HMAC
    private byte[] mac(String message) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(key);
            return mac.doFinal(message.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC unavailable", e);
        }
    }
}
