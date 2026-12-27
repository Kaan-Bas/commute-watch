package com.commutewatch.shared.web;

import com.commutewatch.shared.TravelException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
class RestExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(RestExceptionHandler.class);

    @ExceptionHandler(TravelException.class)
    ResponseEntity<ProblemDetail> handleTravel(TravelException failure) {
        ProblemDetail problem = switch (failure.reason()) {
            case INVALID_QUERY -> ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                    "Provide a station search query of 2 to 100 characters.");
            case INVALID_STATIONS -> ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                    "Provide two different station codes of 1 to 6 letters.");
            case INVALID_TIME -> ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                    "Provide an ISO 8601 departure time with a UTC offset.");
            case UNKNOWN_STATION -> ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND,
                    "One or both station codes are unknown.");
            case NO_TRIPS -> ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND,
                    "No travel options were found for this journey.");
            case INVALID_FILTER -> ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                    "Use a valid disruption type, true or false for active, and a station code of 1 to 6 letters.");
            case INVALID_DISRUPTION_ID -> ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                    "Provide a disruption ID of 1 to 100 letters, digits or hyphens.");
            case DISRUPTION_NOT_FOUND -> ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND,
                    "No disruption was found for this identifier.");
            case NOT_FOUND -> ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND,
                    "The requested travel information was not found.");
            case REQUEST_REJECTED -> ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                    "The travel provider could not process these parameters.");
            case ACCESS_DENIED, UNAVAILABLE -> ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                    "Travel information is temporarily unavailable.");
            case RATE_LIMITED -> ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS,
                    "The travel provider's request limit was reached. Try again later.");
            case TIMEOUT -> ProblemDetail.forStatusAndDetail(HttpStatus.GATEWAY_TIMEOUT,
                    "The travel provider did not respond in time.");
            case INVALID_RESPONSE -> ProblemDetail.forStatusAndDetail(HttpStatus.BAD_GATEWAY,
                    "The travel provider returned an invalid response.");
        };
        problem.setProperty("code", failure.reason().name());
        var response = ResponseEntity.status(problem.getStatus());
        if (failure.retryAfterSeconds() != null) {
            response.header(HttpHeaders.RETRY_AFTER, failure.retryAfterSeconds().toString());
        }
        return response.body(problem);
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    ProblemDetail handleConcurrentUpdate() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "The resource changed. Reload and retry.");
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail handleUnexpected(Exception exception) {
        log.error("Unhandled request failure of type {}", exception.getClass().getName());
        return ProblemDetail.forStatusAndDetail(
                HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred.");
    }
}
