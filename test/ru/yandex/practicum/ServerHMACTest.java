package ru.yandex.practicum;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ServerHMACTest {
    private static final Gson JSON = new Gson();
    private final HttpClient client = HttpClient.newHttpClient();
    private HttpServer server;

    @BeforeEach
    void start() throws IOException {
        server = ServerHMAC.start(new InetSocketAddress("127.0.0.1", 0), new Config(new byte[32], 0, 64));
    }

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void signsAndVerifiesMessages() throws Exception {
        String signature = post("/sign", "{\"msg\":\"hello\"}", 200).get("signature").getAsString();
        assertTrue(verify("hello", signature));
        assertFalse(verify("hello!", signature));

        byte[] changed = Codec.decodeSignature(signature);
        changed[0] ^= 1;
        assertFalse(verify("hello", Codec.encode(changed)));
    }

    @Test
    void validatesRequestFieldsAndJson() throws Exception {
        for (String invalid : new String[]{"{}", "{\"msg\":\"\"}", "{\"msg\":123}", "{\"msg\":null}"}) {
            assertError("invalid_msg", post("/sign", invalid, 400));
        }
        assertError("invalid_json", post("/sign", "{msg:'hello'}", 400));
        assertError("invalid_json", post("/sign", "{\"msg\":\"hello\"} {}", 400));
        assertError("invalid_signature_format", post("/verify", "{\"msg\":\"hello\",\"signature\":\"@@@\"}", 400));
        assertError("invalid_signature_format", post("/verify", "{\"msg\":\"hello\"}", 400));
    }

    @Test
    void limitsFieldsInUtf8BytesAndBoundsChunkedBodies() throws Exception {
        assertTrue(post("/sign", JSON.toJson(Map.of("msg", "я".repeat(32))), 200).has("signature"));
        assertError("payload_too_large", post("/sign", JSON.toJson(Map.of("msg", "я".repeat(33))), 413));
        assertError("payload_too_large", post("/verify", JSON.toJson(Map.of("msg", "x", "signature", "a".repeat(65))), 413));

        byte[] large = (" ".repeat(1500) + "{\"msg\":\"ok\"}").getBytes(StandardCharsets.UTF_8);
        var request = request("/sign").header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(large))).build();
        assertError("payload_too_large", send(request, 413));
    }

    @Test
    void requiresJsonMediaType() throws Exception {
        var request = request("/sign").POST(HttpRequest.BodyPublishers.ofString("{\"msg\":\"hello\"}")).build();
        assertError("unsupported_media_type", send(request, 415));
    }

    @Test
    void configRejectsInvalidSecretWithoutExposingIt(@TempDir Path directory) throws IOException {
        Path config = directory.resolve("config.json");
        Files.writeString(config, "{\"hmacAlg\":\"SHA256\",\"secret\":\"private!!!\"}");
        IOException failure = assertThrows(IOException.class, () -> Config.load(config));
        assertTrue(failure.getMessage().contains("Base64"));
        assertFalse(failure.getMessage().contains("private"));
    }

    private boolean verify(String message, String signature) throws Exception {
        return post("/verify", JSON.toJson(Map.of("msg", message, "signature", signature)), 200)
                .get("ok").getAsBoolean();
    }

    private JsonObject post(String path, String json, int status) throws Exception {
        return send(request(path).header("Content-Type", "application/json; charset=utf-8")
                .POST(HttpRequest.BodyPublishers.ofString(json)).build(), status);
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.getAddress().getPort() + path));
    }

    private JsonObject send(HttpRequest request, int status) throws Exception {
        var response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(status, response.statusCode(), response.body());
        assertEquals("application/json; charset=utf-8", response.headers().firstValue("Content-Type").orElseThrow());
        return JSON.fromJson(response.body(), JsonObject.class);
    }

    private static void assertError(String code, JsonObject response) {
        assertEquals(code, response.get("error").getAsString());
    }
}
