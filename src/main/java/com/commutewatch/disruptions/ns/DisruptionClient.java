package com.commutewatch.disruptions.ns;

import java.time.Instant;
import java.util.List;
import java.util.Locale;

import com.commutewatch.disruptions.Disruption;
import com.commutewatch.shared.TravelException;
import com.commutewatch.shared.ns.NsGateway;
import org.springframework.stereotype.Component;

import static com.commutewatch.shared.TravelException.Reason.*;

@Component
public class DisruptionClient {

    private static final String PATH = "/disruptions/v3";
    private final NsGateway gateway;
    private final DisruptionMapper mapper;

    DisruptionClient(NsGateway gateway, DisruptionMapper mapper) {
        this.gateway = gateway;
        this.mapper = mapper;
    }

    public List<Disruption> list() {
        var body = gateway.get(PATH);
        return mapper.list(body, Instant.now());
    }

    public Disruption detail(Disruption.Type type, String id) {
        try {
            var body = gateway.get(PATH + "/{type}/{id}", type.name().toLowerCase(Locale.ROOT), id);
            var result = mapper.detail(body, Instant.now());
            if (!id.equals(result.id()) || type != result.type()) {
                throw new TravelException(INVALID_RESPONSE);
            }
            return result;
        } catch (TravelException failure) {
            if (failure.reason() == NOT_FOUND) {
                throw new TravelException(DISRUPTION_NOT_FOUND);
            }
            throw failure;
        }
    }
}
