package com.commutewatch.shared.ns;

import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.concurrent.atomic.AtomicReference;

import com.commutewatch.shared.TravelException;
import com.commutewatch.shared.TravelException.Reason;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class NsGateway implements AutoCloseable {

    private record Pause(Instant until, Reason reason) {}

    private final AtomicReference<Pause> pause = new AtomicReference<>();
    private final HttpClient transport;
    private final RestClient client;
    private final boolean configured;

    public NsGateway(@Value("${ns.base-url}") URI baseUrl,
                    @Value("${ns.api-key}") String apiKey,
                    @Value("${ns.connect-timeout}") Duration connectTimeout,
                    @Value("${ns.read-timeout}") Duration readTimeout) {
        if (!"https".equalsIgnoreCase(baseUrl.getScheme()) && !"localhost".equals(baseUrl.getHost())
                && !"127.0.0.1".equals(baseUrl.getHost())) {
            throw new IllegalArgumentException("The NS gateway must use HTTPS outside loopback.");
        }
        if (!readTimeout.isPositive() || readTimeout.toMillis() == 0) {
            throw new IllegalArgumentException("The NS read timeout must be at least one millisecond.");
        }

        configured = !apiKey.isBlank() && apiKey.chars().allMatch(c -> c >= 33 && c <= 126);
        transport = HttpClient.newBuilder().connectTimeout(connectTimeout)
                .followRedirects(HttpClient.Redirect.NEVER).build();
        var factory = new JdkClientHttpRequestFactory(transport);
        factory.setReadTimeout(readTimeout);
        client = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .defaultHeader("Ocp-Apim-Subscription-Key", configured ? apiKey : "")
                .build();
    }

    public byte[] get(String template, Object... parameters) {
        if (!configured) {
            throw new TravelException(Reason.ACCESS_DENIED);
        }
        try {
            return request(template, parameters, true);
        } catch (RetryableFailure transientFailure) {
            try {
                Thread.sleep(200);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new TravelException(Reason.UNAVAILABLE);
            }
            return request(template, parameters, false);
        }
    }

    private byte[] request(String template, Object[] parameters, boolean canRetry) {
        Pause current = pause.get();
        if (current != null) {
            long remaining = secondsUntil(current.until());
            if (remaining > 0) {
                throw new TravelException(current.reason(), remaining);
            }
            pause.compareAndSet(current, null);
        }
        try {
            var body = client.get().uri(template, parameters).accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .onStatus(status -> status.value() != 200, (request, response) -> {
                        int status = response.getStatusCode().value();
                        String header = response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER);
                        if (canRetry && header == null && (status == 502 || status == 503)) {
                            throw new RetryableFailure();
                        }
                        throw failure(status, header);
                    })
                    .body(byte[].class);
            if (body == null) {
                throw new TravelException(Reason.INVALID_RESPONSE);
            }
            return body;
        } catch (RestClientException failure) {
            for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
                if (cause instanceof HttpTimeoutException || cause instanceof SocketTimeoutException) {
                    throw new TravelException(Reason.TIMEOUT);
                }
            }
            throw new TravelException(Reason.UNAVAILABLE);
        }
    }

    private TravelException failure(int status, String header) {
        Reason reason = switch (status) {
            case 400 -> Reason.REQUEST_REJECTED;
            case 401, 403 -> Reason.ACCESS_DENIED;
            case 404 -> Reason.NOT_FOUND;
            case 408, 504 -> Reason.TIMEOUT;
            case 429 -> Reason.RATE_LIMITED;
            case 419 -> Reason.UNAVAILABLE;
            default -> status >= 500 ? Reason.UNAVAILABLE : Reason.INVALID_RESPONSE;
        };
        Instant until = status == 429 || status >= 500 ? retryAfter(header) : null;
        if (until == null) {
            return new TravelException(reason);
        }
        pause.accumulateAndGet(new Pause(until, reason),
                (current, next) -> current != null && current.until().isAfter(next.until()) ? current : next);
        return new TravelException(reason, secondsUntil(until));
    }

    private long secondsUntil(Instant until) {
        var duration = Duration.between(Instant.now(), until);
        return Math.max(0, duration.getSeconds() + (duration.getNano() == 0 ? 0 : 1));
    }

    private Instant retryAfter(String header) {
        if (header == null) {
            return null;
        }
        if (header.matches("[0-9]{1,10}")) {
            return Instant.now().plusSeconds(Long.parseLong(header));
        }
        try {
            return ZonedDateTime.parse(header, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
        } catch (DateTimeParseException invalid) {
            return null;
        }
    }

    private static class RetryableFailure extends RuntimeException {
    }

    @Override
    public void close() {
        transport.close();
    }
}
