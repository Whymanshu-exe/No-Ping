package com.notification.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.MethodArgumentNotValidException;

import java.util.Map;
import java.util.NoSuchElementException;
import java.util.HashMap;

@RestControllerAdvice
public class GlobalExceptionHandler{

    //handle validation errors
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String,String>> handleValidationErrors(MethodArgumentNotValidException exception){

        Map<String,String> errors=new HashMap<>();

        exception.getBindingResult().getFieldErrors().forEach(error -> errors.put(error.getField(),error.getDefaultMessage()));

        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errors);
    }

    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<Map<String,String>> handleNotFound(
            NoSuchElementException exception ){

                return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error",exception.getMessage()));

    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String,String>> handleInvalidTransition(IllegalStateException exception){

        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error",exception.getMessage()));
    }

}