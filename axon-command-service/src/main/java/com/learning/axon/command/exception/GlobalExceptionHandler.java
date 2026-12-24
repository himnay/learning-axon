package com.learning.axon.command.exception;

import lombok.extern.slf4j.Slf4j;
import org.axonframework.commandhandling.CommandExecutionException;
import org.axonframework.modelling.command.AggregateNotFoundException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.net.URI;
import java.util.stream.Collectors;

/**
 * GoF: Chain of Responsibility — intercepts exceptions propagating out of controllers
 * and maps them to RFC 9457 ProblemDetail responses.
 *
 * <p>{@link ResponseEntityExceptionHandler} answers Spring's own exceptions (malformed JSON,
 * unknown path, wrong method) with their 4xx status. Without it, {@link #handleGeneral} would
 * catch them all and answer 500.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    /** Names the invalid fields instead of Spring's general "Invalid request content". */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        String detail = ex.getBindingResult().getFieldErrors().stream()
                .map(e -> e.getField() + ": " + e.getDefaultMessage())
                .collect(Collectors.joining(", "));

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
        problem.setTitle("Validation Failed");
        problem.setType(URI.create("https://axon.example.com/errors/validation"));
        return handleExceptionInternal(ex, problem, headers, status, request);
    }

    /** A command addressed an account that has no events: 404 rather than a generic 500. */
    @ExceptionHandler(AggregateNotFoundException.class)
    public ProblemDetail handleAggregateNotFound(AggregateNotFoundException ex) {
        log.warn("Aggregate not found: {}", ex.getAggregateIdentifier());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.NOT_FOUND, "Account [" + ex.getAggregateIdentifier() + "] does not exist");
        problem.setTitle("Account Not Found");
        problem.setType(URI.create("https://axon.example.com/errors/not-found"));
        return problem;
    }

    /** A command handler in another JVM failed; its exception arrives wrapped in this one. */
    @ExceptionHandler(CommandExecutionException.class)
    public ProblemDetail handleCommandExecution(CommandExecutionException ex) {
        log.error("Command execution failed", ex);
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.UNPROCESSABLE_ENTITY,
                ex.getCause() != null ? ex.getCause().getMessage() : ex.getMessage());
        problem.setTitle("Command Execution Failed");
        problem.setType(URI.create("https://axon.example.com/errors/command-failure"));
        return problem;
    }

    /** An aggregate refused the command, for example money in another currency. */
    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail handleIllegalArgument(IllegalArgumentException ex) {
        log.warn("Invalid argument: {}", ex.getMessage());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
        problem.setTitle("Invalid Argument");
        problem.setType(URI.create("https://axon.example.com/errors/invalid-argument"));
        return problem;
    }

    /** Anything unexpected: the details go to the log, not to the client. */
    @ExceptionHandler(Exception.class)
    public ProblemDetail handleGeneral(Exception ex) {
        log.error("Unhandled exception", ex);
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred");
        problem.setTitle("Internal Server Error");
        problem.setType(URI.create("https://axon.example.com/errors/internal"));
        return problem;
    }
}
