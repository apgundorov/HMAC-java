package ru.yandex.practicum;

import com.google.gson.Gson;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.StringReader;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import java.util.logging.Logger;

public class ServerHMAC {
    private static final Logger LOG = Logger.getLogger(ServerHMAC.class.getName());
    private static final Gson JSON = new Gson();

    public static void main(String[] args) {
        Config config;
        // читаем конфиг. если будут проблемы с конфигом, то приложение закроется
        try {
            config = Config.load(Path.of("config.json"));
        } catch (IOException e) {
            LOG.severe("config_error: " + e.getMessage());
            System.exit(1);
            return;
        }

        // запускаем сервер. если будут ошибки запуска, то приложение закроется
        try {
            start(new InetSocketAddress("127.0.0.1", config.listenPort()), config);
            LOG.info("Listening on 127.0.0.1:" + config.listenPort());
        } catch (IOException e) {
            LOG.severe("Cannot start HTTP server on port " + config.listenPort());
            System.exit(1);
        }
    }

    // добавляем ручки и запускаем сервер
    static HttpServer start(InetSocketAddress address, Config config) throws IOException {
        HmacService hmac = new HmacService(config.secret());
        HttpServer server = HttpServer.create(address, 0);
        server.createContext("/sign", exchange -> handle(exchange, "/sign", hmac, config.maxMsgSizeBytes()));
        server.createContext("/verify", exchange -> handle(exchange, "/verify", hmac, config.maxMsgSizeBytes()));
        server.start();
        return server;
    }

    // отвечаем на запрос и логируем результат
    private static void handle(HttpExchange exchange, String path, HmacService hmac, int maxSize) {
        try (exchange) {
            // обрабатываем запрос и возвращаем общую ошибку при сбое
            Response response;
            try {
                response = process(exchange, path, hmac, maxSize);
            } catch (RuntimeException e) {
                response = error(500, "internal");
            }

            // отправляем HTTP-статус и ответ в JSON
            exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
            byte[] body = JSON.toJson(response.body()).getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(response.status(), body.length);
            exchange.getResponseBody().write(body);
            // пишем в лог статус. если есть ошибка, то пишем код ошибки
            String outcome = path + " " + response.status();
            if (response.status() == 200) {
                LOG.info(outcome);
            } else {
                LOG.warning(outcome + " " + response.body().get("error"));
            }
        } catch (IOException e) {
            LOG.warning(path + " response I/O error");
        }
    }

    // проверяем запрос и решаем, подписать сообщение или проверить подпись
    private static Response process(HttpExchange exchange, String path, HmacService hmac, int maxSize) {
        // проверяем адрес запроса, HTTP-метод и тип содержимого
        if (!path.equals(exchange.getRequestURI().getRawPath())) {
            return error(404, "not_found");
        }
        if (!"POST".equals(exchange.getRequestMethod())) {
            exchange.getResponseHeaders().set("Allow", "POST");
            return error(405, "method_not_allowed");
        }
        String contentType = exchange.getRequestHeaders().getFirst("Content-Type");
        if (contentType == null || !"application/json".equalsIgnoreCase(contentType.split(";", 2)[0].trim())) {
            return error(415, "unsupported_media_type");
        }

        // читаем тело с запасом на экранирование символов в JSON
        int maxBodySize = 6 * maxSize + 1024;
        Request request;
        try {
            byte[] bytes = exchange.getRequestBody().readNBytes(maxBodySize + 1);
            if (bytes.length > maxBodySize) {
                return error(413, "payload_too_large");
            }
            request = parse(StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString());
        } catch (IOException | IllegalStateException e) {
            return error(400, "invalid_json");
        }

        // проверяем, что сообщение непустое, читается в UTF-8 и укладывается в лимит
        String message = request.message();
        if (message == null || message.isEmpty() || !StandardCharsets.UTF_8.newEncoder().canEncode(message)) {
            return error(400, "invalid_msg");
        }
        if (message.getBytes(StandardCharsets.UTF_8).length > maxSize) {
            return error(413, "payload_too_large");
        }
        // возвращаем подпись для /sign
        if ("/sign".equals(path)) {
            return new Response(200, Map.of("signature", hmac.sign(message)));
        }

        // проверяем размер и формат подписи для /verify, затем сравниваем её с вычисленной
        String signature = request.signature();
        if (signature != null && signature.getBytes(StandardCharsets.UTF_8).length > maxSize) {
            return error(413, "payload_too_large");
        }
        try {
            return new Response(200, Map.of("ok", hmac.verify(message, signature)));
        } catch (IllegalArgumentException e) {
            return error(400, "invalid_signature_format");
        }
    }

    // достаём сообщение и подпись из JSON
    private static Request parse(String json) throws IOException {
        String message = null;
        String signature = null;
        try (JsonReader reader = new JsonReader(new StringReader(json))) {
            reader.beginObject();
            // читаем нужные поля и пропускаем остальные
            while (reader.hasNext()) {
                String name = reader.nextName();
                if ("msg".equals(name)) {
                    message = readString(reader);
                } else if ("signature".equals(name)) {
                    signature = readString(reader);
                } else {
                    reader.skipValue();
                }
            }
            reader.endObject();
            if (reader.peek() != JsonToken.END_DOCUMENT) {
                throw new IOException("Unexpected trailing JSON");
            }
        }
        return new Request(message, signature);
    }

    // читаем строку или пропускаем значение другого типа
    private static String readString(JsonReader reader) throws IOException {
        if (reader.peek() == JsonToken.STRING) {
            return reader.nextString();
        }
        reader.skipValue();
        return null;
    }

    // собираем ответ со статусом и кодом ошибки
    private static Response error(int status, String code) {
        return new Response(status, Map.of("error", code));
    }

    private record Request(String message, String signature) {
    }

    private record Response(int status, Map<String, ?> body) {
    }
}
