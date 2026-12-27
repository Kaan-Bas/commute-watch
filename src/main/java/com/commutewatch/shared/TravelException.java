package com.commutewatch.shared;

public class TravelException extends RuntimeException {

    public enum Reason {
        INVALID_QUERY, INVALID_STATIONS, INVALID_TIME, UNKNOWN_STATION, NO_TRIPS,
        INVALID_DISRUPTION_ID, INVALID_FILTER, DISRUPTION_NOT_FOUND,
        REQUEST_REJECTED, NOT_FOUND, ACCESS_DENIED, RATE_LIMITED, UNAVAILABLE, TIMEOUT, INVALID_RESPONSE
    }

    private final Reason reason;
    private final Long retryAfterSeconds;

    public TravelException(Reason reason) {
        this(reason, null);
    }

    public TravelException(Reason reason, Long retryAfterSeconds) {
        super(reason.name());
        this.reason = reason;
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public Long retryAfterSeconds() {
        return retryAfterSeconds;
    }

    public Reason reason() {
        return reason;
    }
}
