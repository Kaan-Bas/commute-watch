package com.commutewatch.disruptions.ns;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;

import com.commutewatch.disruptions.Disruption;
import com.commutewatch.shared.TravelException;
import com.commutewatch.shared.ns.NsTime;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import static com.commutewatch.shared.TravelException.Reason.INVALID_RESPONSE;

@Component
class DisruptionMapper {

    private final ObjectMapper json;

    DisruptionMapper(ObjectMapper json) {
        this.json = json;
    }

    List<Disruption> list(byte[] body, Instant retrievedAt) {
        try {
            var payload = required(json.readValue(body, DisruptionPayload[].class));
            return Arrays.stream(payload).map(item -> map(item, retrievedAt)).toList();
        } catch (JacksonException invalid) {
            throw new TravelException(INVALID_RESPONSE);
        }
    }

    Disruption detail(byte[] body, Instant retrievedAt) {
        try {
            return map(json.readValue(body, DisruptionPayload.class), retrievedAt);
        } catch (JacksonException invalid) {
            throw new TravelException(INVALID_RESPONSE);
        }
    }

    private Disruption map(DisruptionPayload item, Instant retrievedAt) {
        required(item);
        if (required(item.id()).isBlank() || required(item.title()).isBlank()) {
            throw new TravelException(INVALID_RESPONSE);
        }
        Disruption.Type type;
        try {
            type = Disruption.Type.valueOf(required(item.type()));
        } catch (IllegalArgumentException unknown) {
            throw new TravelException(INVALID_RESPONSE);
        }

        var expected = item.expectedDuration();
        var end = expected == null ? null : NsTime.parse(expected.endTime());
        var periods = mapList(item.timespans(), span -> new Disruption.Period(
                NsTime.parse(span.start()), NsTime.parse(span.end()), label(span.situation()),
                label(span.additionalTravelTime()), label(span.alternativeTransport())));
        String description = item.description();
        if (description == null) {
            var situations = periods.stream().map(Disruption.Period::situation)
                    .filter(text -> text != null && !text.isBlank()).distinct().toList();
            description = situations.isEmpty() ? null : String.join("\n", situations);
        }
        return new Disruption(item.id(), type, item.title(), description, required(item.active()),
                label(item.phase()), NsTime.parse(item.start()), end != null ? end : NsTime.parse(item.end()),
                expected == null ? null : expected.description(),
                item.impact() == null ? null : item.impact().value(), label(item.summaryAdditionalTravelTime()),
                mapList(item.publicationSections(), this::section), periods,
                mapList(item.alternativeTransportTimespans(), this::transport), retrievedAt);
    }

    private Disruption.Section section(DisruptionPayload.Publication publication) {
        var route = required(publication.section());
        var effect = publication.consequence();
        // Published routes may cover a wider area than the actual affected track.
        var affected = effect == null || effect.section() == null
                ? List.<Disruption.Station>of() : mapList(effect.section().stations(), this::station);
        return new Disruption.Section(mapList(route.stations(), this::station), route.direction(), affected,
                effect == null ? null : effect.description(), effect == null ? null : effect.level());
    }

    private Disruption.Transport transport(DisruptionPayload.TransportSpan span) {
        var transport = required(span.alternativeTransport());
        var points = mapList(transport.location(), location ->
                new Disruption.BoardingPoint(station(required(location.station())), location.description()));
        return new Disruption.Transport(NsTime.parse(span.start()), NsTime.parse(span.end()),
                transport.label(), points);
    }

    private Disruption.Station station(DisruptionPayload.Station ref) {
        String code = ref.stationCode() == null ? null : ref.stationCode().toUpperCase(Locale.ROOT);
        return new Disruption.Station(code, ref.name(), ref.uicCode());
    }

    private String label(DisruptionPayload.Label value) {
        return value == null ? null : value.label();
    }

    private static <T, R> List<R> mapList(List<T> values, Function<T, R> mapper) {
        return values == null ? List.of() : values.stream().map(value -> mapper.apply(required(value))).toList();
    }

    private static <T> T required(T value) {
        if (value == null) {
            throw new TravelException(INVALID_RESPONSE);
        }
        return value;
    }
}
