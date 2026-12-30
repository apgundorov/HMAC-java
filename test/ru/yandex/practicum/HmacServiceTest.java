package ru.yandex.practicum;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class HmacServiceTest {
    @Test
    void matchesKnownVectorAndRejectsChangedContent() {
        byte[] key = new byte[20];
        Arrays.fill(key, (byte) 0x0b);
        HmacService service = new HmacService(key);

        String signature = service.sign("Hi There");
        assertEquals("sDRMYdjbOFNcqK_OrwvxK4gdwgDJgz2nJuk3bC4yz_c", signature);
        assertEquals(signature, service.sign("Hi There"));
        assertTrue(service.verify("Hi There", signature));
        assertFalse(service.verify("Hi There!", signature));

        byte[] changed = Codec.decodeSignature(signature);
        changed[0] ^= 1;
        assertFalse(service.verify("Hi There", Codec.encode(changed)));
    }
}
