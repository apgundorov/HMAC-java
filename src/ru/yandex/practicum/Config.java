package ru.yandex.practicum;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;

record Config(byte[] secret, int listenPort, int maxMsgSizeBytes) {
    private static final int DEFAULT_MESSAGE_LIMIT = 1024 * 1024;

    // читаем и проверяем настройки сервера
    static Config load(Path path) throws IOException {
        // открываем файл и проверяем, что в нём один объект JSON
        JsonObject config;
        try (Reader input = Files.newBufferedReader(path);
             JsonReader reader = new JsonReader(input)) {
            JsonElement value = new Gson().getAdapter(JsonElement.class).read(reader);
            if (!value.isJsonObject() || reader.peek() != JsonToken.END_DOCUMENT) {
                throw new IllegalArgumentException();
            }
            config = value.getAsJsonObject();
        } catch (IOException | RuntimeException e) {
            throw new IOException("config.json must be a readable JSON object");
        }

        // проверяем, что в настройках указан SHA256
        if (!"SHA256".equals(string(config.get("hmacAlg")))) {
            throw new IOException("hmacAlg must be SHA256");
        }

        // переводим секрет из Base64 в байты и проверяем, что он не пустой
        byte[] secret;
        try {
            String value = string(config.get("secret"));
            secret = Base64.getDecoder().decode(value == null ? "" : value);
            if (secret.length == 0) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException e) {
            throw new IOException("secret must be non-empty standard Base64");
        }

        return new Config(secret, integer(config, "listenPort", 8080, 65535),
                integer(config, "maxMsgSizeBytes", DEFAULT_MESSAGE_LIMIT, (Integer.MAX_VALUE - 1025) / 6));
    }

    // возвращаем строку или null, если поле отсутствует или имеет другой тип
    private static String string(JsonElement value) {
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
                ? value.getAsString() : null;
    }

    // читаем целое число в пределах лимита или берём значение по умолчанию
    private static int integer(JsonObject config, String name, int defaultValue, int max) throws IOException {
        if (!config.has(name)) {
            return defaultValue;
        }
        JsonElement value = config.get(name);
        try {
            if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) {
                int number = value.getAsBigDecimal().intValueExact();
                if (number >= 1 && number <= max) {
                    return number;
                }
            }
        } catch (NumberFormatException | ArithmeticException e) {
            throw new IOException(name + " must be an integer from 1 to " + max);
        }
        throw new IOException(name + " must be an integer from 1 to " + max);
    }
}
