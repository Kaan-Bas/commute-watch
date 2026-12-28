package com.commutewatch;

import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;

public final class ApiSession implements AutoCloseable {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final CookieManager cookies = new CookieManager();
    private final HttpClient http = HttpClient.newBuilder().cookieHandler(cookies).build();
    private final String base;
    private String csrf;
    final String password = UUID.randomUUID().toString();
    final String email = UUID.randomUUID() + "@example.org";

    public ApiSession(String base) {
        this.base = base;
    }

    public JsonNode send(String method, String path, String body, int expected) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(base + path))
                .header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(body));
        if (csrf != null && !method.equals("GET")) request.header("X-CSRF-TOKEN", csrf);
        var response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(expected, response.statusCode(), method + " " + path);
        if (expected >= 400) {
            assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("application/problem+json"));
        }
        assertFalse(response.body().contains(password));
        assertFalse(response.body().contains("passwordHash"));
        for (var cookie : cookies.getCookieStore().getCookies()) {
            if (!cookie.getValue().isBlank()) assertFalse(response.body().contains(cookie.getValue()));
        }
        return response.body().isEmpty() ? null : JSON.readTree(response.body());
    }

    void token() throws Exception {
        var result = send("GET", "/auth/csrf", "", 200);
        assertEquals("X-CSRF-TOKEN", result.get("headerName").asString());
        csrf = result.get("token").asString();
    }

    String sessionId() {
        var cookie = cookies.getCookieStore().getCookies().getFirst();
        assertTrue(cookie.isHttpOnly());
        return cookie.getValue();
    }

    String registration() {
        return """
                {"email":" %s ","password":"%s","firstName":"Jane","lastName":"Doe","role":"ADMIN"}
                """.formatted(email.toUpperCase(java.util.Locale.ROOT), password);
    }

    String login() {
        return """
                {"email":"%s","password":"%s"}
                """.formatted(email, password);
    }

    public void signUp() throws Exception {
        token();
        send("POST", "/auth/register", registration(), 201);
        send("POST", "/auth/login", login(), 204);
        token();
    }

    @Override public void close() {
        http.close();
    }
}
