package com.aureliatravel.backend.config;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** NS-15: internal details never reach the client; user-facing reasons still do. */
class ErrorResponseSecurityTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    private static String message(ResponseEntity<Map<String, Object>> res) {
        return String.valueOf(res.getBody().get("message"));
    }

    @Test
    void unexpectedErrorsHideTheirMessageAndCarryAnErrorId() {
        ResponseEntity<Map<String, Object>> res = handler.handleGeneric(
                new RuntimeException("could not execute statement [insert into users (password_hash) values (?)]"));
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, res.getStatusCode());
        assertEquals("Internal server error", message(res));
        assertFalse(res.getBody().toString().contains("password_hash"));
        assertTrue(String.valueOf(res.getBody().get("errorId")).matches("[0-9a-f-]{36}"));
    }

    @Test
    void constraintViolationsDoNotNameTablesOrConstraints() {
        ResponseEntity<Map<String, Object>> res = handler.handleIntegrity(new DataIntegrityViolationException(
                "duplicate key value violates unique constraint \"uk_users_email\""));
        assertEquals(HttpStatus.CONFLICT, res.getStatusCode());
        assertFalse(message(res).contains("uk_users_email"));
    }

    @Test
    void illegalArgumentAndStateMessagesAreNotEchoed() {
        ResponseEntity<Map<String, Object>> bad = handler.handleBadRequest(
                new IllegalArgumentException("The given id must not be null for entity com.aureliatravel.backend.entity.User"));
        assertEquals(HttpStatus.BAD_REQUEST, bad.getStatusCode());
        assertFalse(message(bad).contains("com.aureliatravel"));

        ResponseEntity<Map<String, Object>> state = handler.handleIllegalState(
                new IllegalStateException("ML service at http://10.0.0.5:8000/ml/plan-trip returned 500"));
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, state.getStatusCode());
        assertFalse(message(state).contains("10.0.0.5"));
    }

    @Test
    void unknownPathsAreNotEchoed() {
        ResponseEntity<Map<String, Object>> res = handler.handleNotFound(
                new NoResourceFoundException(HttpMethod.GET, "/api/<script>alert(1)</script>", "api/<script>"));
        assertEquals(HttpStatus.NOT_FOUND, res.getStatusCode());
        assertEquals("Endpoint not found", message(res));
    }

    @Test
    void reasonsWrittenForUsersAreKept() {
        ResponseEntity<Map<String, Object>> res = handler.handleStatus(
                new ResponseStatusException(HttpStatus.CONFLICT, "This booking hold has expired"));
        assertEquals(HttpStatus.CONFLICT, res.getStatusCode());
        assertEquals("This booking hold has expired", message(res));
        assertNull(res.getBody().get("errorId"));
    }
}
