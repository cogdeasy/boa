package com.bofa.statements.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.client.ResourceAccessException;

import java.util.LinkedHashMap;
import java.util.Map;

@ControllerAdvice
public class StatementExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(StatementExceptionHandler.class);

    /** core-banking did not connect or answer within the configured timeouts. */
    @ExceptionHandler(ResourceAccessException.class)
    public ResponseEntity<Map<String, Object>> upstreamTimeout(ResourceAccessException e) {
        log.warn("core-banking did not answer: {}", e.getMessage());
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("code", "UPSTREAM_TIMEOUT");
        body.put("message", "core-banking did not respond in time");
        return ResponseEntity.status(504).contentType(MediaType.APPLICATION_JSON_UTF8).body(body);
    }
}
