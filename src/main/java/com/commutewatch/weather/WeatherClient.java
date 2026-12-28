package com.commutewatch.weather;

import java.net.SocketTimeoutException;
import java.net.http.HttpClient;
import java.net.http.HttpTimeoutException;
import java.time.*;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import static com.commutewatch.weather.Forecast.State.*;

@Component
public class WeatherClient implements AutoCloseable {

    private record Response(Hourly hourly) {}
    private record Hourly(List<Long> time, @JsonProperty("temperature_2m") List<Double> temperature,
                          List<Double> precipitation,
                          @JsonProperty("precipitation_probability") List<Double> probability,
                          @JsonProperty("wind_speed_10m") List<Double> wind,
                          @JsonProperty("wind_gusts_10m") List<Double> gusts) {}

    private final RestClient client;
    private final HttpClient transport;
    private final Clock clock;
    private final ObjectMapper json;
    private volatile Instant resumeAt = Instant.MIN;

    public WeatherClient(@Value("${weather.base-url}") String url,
                         @Value("${weather.connect-timeout}") Duration connect,
                         @Value("${weather.read-timeout}") Duration read, Clock clock, ObjectMapper json) {
        this.clock = clock;
        this.json = json;
        if (read.toMillis() < 1) throw new IllegalArgumentException("Invalid weather read timeout");
        transport = HttpClient.newBuilder().connectTimeout(connect).build();
        var factory = new JdkClientHttpRequestFactory(transport);
        factory.setReadTimeout(read);
        client = RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    public Forecast forecast(Double latitude, Double longitude, Instant hour) {
        if (latitude == null || longitude == null) return Forecast.missing(NO_COORDINATES, hour);
        if (hour == null) return Forecast.missing(NO_TIME, null);
        if (clock.instant().isBefore(resumeAt)) return Forecast.missing(RATE_LIMITED, hour);
        var day = hour.atOffset(ZoneOffset.UTC).toLocalDate();
        try {
            var body = client.get().uri("/v1/forecast?latitude={lat}&longitude={lon}"
                    + "&hourly=temperature_2m,precipitation,precipitation_probability,wind_speed_10m,wind_gusts_10m"
                    + "&timezone=GMT&timeformat=unixtime&start_date={start}&end_date={end}",
                    latitude, longitude, day, day).retrieve().body(byte[].class);
            if (body == null) return Forecast.missing(INVALID, hour);
            var result = json.readValue(body, Response.class);
            if (result == null || result.hourly() == null || result.hourly().time() == null) {
                return Forecast.missing(INVALID, hour);
            }
            var h = result.hourly();
            int i = h.time().indexOf(hour.getEpochSecond());
            if (i < 0) return Forecast.missing(UNAVAILABLE, hour);
            Double temp = at(h.temperature(), i), rain = at(h.precipitation(), i);
            Double probability = at(h.probability(), i), wind = at(h.wind(), i), gust = at(h.gusts(), i);
            if (temp == null && rain == null && probability == null && wind == null && gust == null) {
                return Forecast.missing(UNAVAILABLE, hour);
            }
            if (negative(rain) || negative(probability) || probability != null && probability > 100
                    || negative(wind) || negative(gust)) return Forecast.missing(INVALID, hour);
            boolean full = temp != null && rain != null && probability != null && wind != null && gust != null;
            return new Forecast(full ? AVAILABLE : PARTIAL, hour, clock.instant(), temp, rain, probability, wind, gust);
        } catch (HttpClientErrorException.TooManyRequests limited) {
            var headers = limited.getResponseHeaders();
            String delay = headers == null ? null : headers.getFirst("Retry-After");
            resumeAt = clock.instant().plusSeconds(delay != null && delay.matches("[0-9]{1,9}")
                    ? Long.parseLong(delay) : 60);
            return Forecast.missing(RATE_LIMITED, hour);
        } catch (RestClientException failure) {
            for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
                if (cause instanceof HttpTimeoutException || cause instanceof SocketTimeoutException) {
                    return Forecast.missing(TIMEOUT, hour);
                }
            }
            return Forecast.missing(UNAVAILABLE, hour);
        } catch (JacksonException invalid) {
            return Forecast.missing(INVALID, hour);
        }
    }

    private Double at(List<Double> values, int index) {
        return values == null || values.size() <= index ? null : values.get(index);
    }

    private boolean negative(Double value) {
        return value != null && value < 0;
    }

    @Override public void close() {
        transport.close();
    }
}
