package ru.yandex.practicum;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CodecTest {
    @Test
    void acceptsOnlyCanonicalUnpaddedBase64UrlForSha256() {
        byte[] bytes = new byte[32];
        bytes[0] = (byte) 0xfb;
        String signature = Codec.encode(bytes);

        assertEquals("-w" + "A".repeat(41), signature);
        assertArrayEquals(bytes, Codec.decodeSignature(signature));
        assertThrows(IllegalArgumentException.class, () -> Codec.decodeSignature("@@@"));
        assertThrows(IllegalArgumentException.class, () -> Codec.decodeSignature(signature + "="));
        assertThrows(IllegalArgumentException.class, () -> Codec.decodeSignature("+" + signature.substring(1)));
        assertThrows(IllegalArgumentException.class, () -> Codec.decodeSignature(signature.substring(0, 42) + "B"));
    }
}
