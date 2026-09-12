package at.pegelhub.connector.mqtt.controller;

import com.fasterxml.jackson.core.JacksonException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Translates validation failures into HTTP 400 responses with field-level messages. */
@RestControllerAdvice
public class ConfigExceptionHandler {

  @ExceptionHandler(IllegalArgumentException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  public Map<String, String> invalidConfiguration(IllegalArgumentException exception) {
    return Map.of("configuration", "Invalid configuration");
  }

  /**
   * Handles bean-validation failures on request bodies.
   *
   * @param ex the validation exception
   * @return a map of field name to error message
   */
  @ExceptionHandler(MethodArgumentNotValidException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  public Map<String, String> handleMethodArgumentNotValid(MethodArgumentNotValidException ex) {
    Map<String, String> errors = new LinkedHashMap<>();
    for (FieldError error : ex.getBindingResult().getFieldErrors()) {
      errors.put(error.getField(), error.getDefaultMessage());
    }
    for (ObjectError error : ex.getBindingResult().getGlobalErrors()) {
      errors.putIfAbsent(error.getObjectName(), error.getDefaultMessage());
    }
    return errors;
  }

  /**
   * Handles programmatic constraint-violation failures (e.g. validated YAML uploads).
   *
   * @param ex the constraint violation exception
   * @return a map of property path to error message
   */
  @ExceptionHandler(ConstraintViolationException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  public Map<String, String> handleConstraintViolation(ConstraintViolationException ex) {
    Map<String, String> errors = new LinkedHashMap<>();
    for (ConstraintViolation<?> violation : ex.getConstraintViolations()) {
      errors.put(violation.getPropertyPath().toString(), violation.getMessage());
    }
    return errors;
  }

  /**
   * Handles malformed or unparseable uploaded YAML.
   *
   * @param ex the YAML processing exception
   * @return a single-entry map describing the parse failure
   */
  @ExceptionHandler(JacksonException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  public Map<String, String> handleYamlParse(JacksonException ex) {
    return Map.of("file", "invalid or malformed YAML");
  }
}
