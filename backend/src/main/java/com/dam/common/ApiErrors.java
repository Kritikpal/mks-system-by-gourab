package com.dam.common;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

/** Sends the reason of our own deliberate errors to clients; other exceptions keep Spring's generic body. */
@RestControllerAdvice
class ApiErrors {

    @ExceptionHandler(ApiException.class)
    ResponseEntity<Map<String, Object>> reason(ApiException e) {
        return body(e.status().value(), e.getMessage());
    }

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, Object>> reason(ResponseStatusException e) {
        return body(e.getStatusCode().value(), e.getReason() == null ? "" : e.getReason());
    }

    private static ResponseEntity<Map<String, Object>> body(int status, String message) {
        return ResponseEntity.status(status).body(Map.of("status", status, "message", message == null ? "" : message));
    }
}
