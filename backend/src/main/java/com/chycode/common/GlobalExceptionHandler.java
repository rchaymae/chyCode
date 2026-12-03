package com.chycode.common;

import com.chycode.workspace.PathGuard.PathOutsideWorkspaceException;
import java.nio.file.NoSuchFileException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler({PathOutsideWorkspaceException.class, IllegalArgumentException.class})
    ResponseEntity<ApiError> badRequest(RuntimeException e) {
        return error(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(NoSuchFileException.class)
    ResponseEntity<ApiError> notFound(NoSuchFileException e) {
        return error(HttpStatus.NOT_FOUND, "File not found: " + e.getMessage());
    }

    private static ResponseEntity<ApiError> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(new ApiError(status.value(), message));
    }
}
