package com.commutewatch.shared.web;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public record ResultsPage<T>(List<T> items, int page, int size, long totalElements, long totalPages) {
    public ResultsPage(List<T> items, int page, int size, long count) {
        this(items, page, size, count, (count + size - 1) / size);
    }

    public static long offset(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Use a nonnegative page and size of 1 to 100.");
        }
        return (long) page * size;
    }
}
