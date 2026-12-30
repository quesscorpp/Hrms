package com.hrms.backend.config;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class GlobalExceptionHandlerTest {

    @Test
    void handleMediaTypeNotSupportedReturns415() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        HttpMediaTypeNotSupportedException ex = new HttpMediaTypeNotSupportedException(
                MediaType.TEXT_PLAIN,
                List.of(MediaType.APPLICATION_JSON)
        );

        ResponseEntity<?> response = handler.handleMediaTypeNotSupported(ex);

        assertEquals(HttpStatus.UNSUPPORTED_MEDIA_TYPE, response.getStatusCode());
        assertNotNull(response.getBody());
    }

    @Test
    void handleResponseStatusExceptionReturns403() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        ResponseStatusException ex = new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "Only HR, Finance, and Super Admins can edit the payslip template"
        );

        ResponseEntity<?> response = handler.handleResponseStatus(ex);

        assertEquals(HttpStatus.FORBIDDEN, response.getStatusCode());
        assertNotNull(response.getBody());
    }

    @Test
    void handleMaxUploadSizeReturns413() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        MaxUploadSizeExceededException ex = new MaxUploadSizeExceededException(5L * 1024 * 1024);

        ResponseEntity<?> response = handler.handleMaxUploadSize(ex);

        assertEquals(HttpStatus.CONTENT_TOO_LARGE, response.getStatusCode());
        assertNotNull(response.getBody());
    }

    @Test
    void handleMissingFilePartReturns400() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        MissingServletRequestPartException ex = new MissingServletRequestPartException("file");

        ResponseEntity<?> response = handler.handleMissingPart(ex);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
    }

    @Test
    void handleMissingOtherPartReturns400() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        MissingServletRequestPartException ex = new MissingServletRequestPartException("metadata");

        ResponseEntity<?> response = handler.handleMissingPart(ex);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
    }

    @Test
    void handleMissingParamReturns400() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        MissingServletRequestParameterException ex =
                new MissingServletRequestParameterException("docType", "String");

        ResponseEntity<?> response = handler.handleMissingParam(ex);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
    }

    @Test
    void handleMultipartExceptionReturns400() {
        GlobalExceptionHandler handler = new GlobalExceptionHandler();
        MultipartException ex = new MultipartException("Malformed multipart request");

        ResponseEntity<?> response = handler.handleMultipartException(ex);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
    }
}