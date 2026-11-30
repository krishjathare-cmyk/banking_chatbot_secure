package com.restApi.bankApp.exceptions;

import com.restApi.bankApp.banking.ApiFailure;
import org.slf4j.*;
import org.springframework.dao.*;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import java.util.*;

@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger LOG=LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private ResponseEntity<?> error(int status,String message) {
        HttpHeaders headers=new HttpHeaders(); headers.setCacheControl("no-store");
        if(status==401) headers.set("WWW-Authenticate","Bearer");
        if(status==429) headers.set("Retry-After","60");
        return ResponseEntity.status(status).headers(headers).body(Map.of("status",status,"message",message));
    }
    @ExceptionHandler(ApiFailure.class)
    public ResponseEntity<?> api(ApiFailure error) { return error(error.status(),error.getMessage()); }
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<?> validation(MethodArgumentNotValidException error) {
        Map<String,String> fields=new LinkedHashMap<>();
        error.getBindingResult().getFieldErrors().forEach(e->fields.put(e.getField(),e.getDefaultMessage()));
        return ResponseEntity.badRequest().body(Map.of("status",400,"message","Check the request fields.","fields",fields));
    }
    @ExceptionHandler({HttpMessageNotReadableException.class,MethodArgumentTypeMismatchException.class,MissingRequestHeaderException.class,IllegalArgumentException.class})
    public ResponseEntity<?> malformed(Exception error) { return error(400,"Invalid request. Check field types, amounts and required values."); }
    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<?> forbidden(Exception error) { return error(403,"Access denied."); }
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<?> conflict(Exception error) { return error(409,"This request conflicts with an existing record."); }
    @ExceptionHandler({CannotAcquireLockException.class,OptimisticLockingFailureException.class,jakarta.persistence.LockTimeoutException.class,jakarta.persistence.PessimisticLockException.class,jakarta.persistence.OptimisticLockException.class})
    public ResponseEntity<?> locked(Exception error) { return error(409,"Another operation is in progress. Retry with the same request key."); }
    @ExceptionHandler(org.springframework.web.HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<?> method(Exception error) { return error(405,"HTTP method not supported."); }
    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    public ResponseEntity<?> missing(Exception error) { return error(404,"Endpoint not found."); }
    @ExceptionHandler(Exception.class)
    public ResponseEntity<?> unexpected(Exception error) {
        LOG.error("Unhandled bank request failure: {}",error.getClass().getSimpleName());
        return error(500,"The request could not be completed. Contact support with the request ID.");
    }
}
