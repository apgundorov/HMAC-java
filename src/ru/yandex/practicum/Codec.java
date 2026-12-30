package ru.yandex.practicum;

import java.util.Base64;

final class Codec {
    // запрещаем создавать объекты этого класса
    private Codec() {
    }

    // переводим байты подписи в строку Base64URL без знаков = в конце
    static String encode(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    // проверяем формат подписи и переводим её обратно в байты
    static byte[] decodeSignature(String signature) {
        if (signature == null || signature.length() != 43) {
            throw new IllegalArgumentException("Invalid signature");
        }
        byte[] decoded = Base64.getUrlDecoder().decode(signature);
        // проверяем, что повторное кодирование даёт ту же строку
        if (!encode(decoded).equals(signature)) {
            throw new IllegalArgumentException("Invalid signature");
        }
        return decoded;
    }
}
