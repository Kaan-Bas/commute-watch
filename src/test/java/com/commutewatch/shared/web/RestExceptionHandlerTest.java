package com.commutewatch.shared.web;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.context.request.WebRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.Mockito.mock;

class RestExceptionHandlerTest {

    private final RestExceptionHandler handler = new RestExceptionHandler();

    @Test
    void hidesInternalExceptionDetails() {
        var problem = handler.handleUnexpected(new IllegalStateException("Internal database details"));

        assertEquals(500, problem.getStatus());
        assertEquals("An unexpected error occurred.", problem.getDetail());
    }

    @Test
    void preservesMethodNotAllowedStatusAndSupportedMethods() throws Exception {
        var failure = new HttpRequestMethodNotSupportedException("POST", List.of("GET"));

        var response = handler.handleException(failure, mock(WebRequest.class));

        assertEquals(HttpStatus.METHOD_NOT_ALLOWED, response.getStatusCode());
        assertEquals(Set.of(HttpMethod.GET), response.getHeaders().getAllow());
        assertEquals(405, assertInstanceOf(ProblemDetail.class, response.getBody()).getStatus());
    }
}
