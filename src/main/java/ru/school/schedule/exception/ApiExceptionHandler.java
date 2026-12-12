package ru.school.schedule.exception;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import ru.school.schedule.exception.ApiFailure.InvalidField;

/** Переводит ошибки контроллеров в русскоязычные ответы без технических деталей. */
@RestControllerAdvice
class ApiExceptionHandler {
  private static final Logger LOGGER = LoggerFactory.getLogger(ApiExceptionHandler.class);
  private final ApiProblems problems;

  ApiExceptionHandler(ApiProblems problems) {
    this.problems = problems;
  }

  @ExceptionHandler(ApiFailure.class)
  ResponseEntity<ProblemDetail> handleFailure(ApiFailure failure, HttpServletRequest request) {
    return ResponseEntity.status(failure.error().status())
        .cacheControl(CacheControl.noStore())
        .contentType(MediaType.APPLICATION_PROBLEM_JSON)
        .body(problems.describe(failure, request.getRequestURI()));
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  ResponseEntity<ProblemDetail> handleFields(
      MethodArgumentNotValidException error, HttpServletRequest request) {
    List<InvalidField> fields = error.getBindingResult().getFieldErrors().stream()
        .map(field -> new InvalidField(field.getField(), "INVALID_VALUE", "Недопустимое значение"))
        .toList();
    return handleFailure(new ApiFailure(ApiError.VALIDATION_ERROR, fields), request);
  }

  @ExceptionHandler(HttpMessageNotReadableException.class)
  ResponseEntity<ProblemDetail> handleJson(HttpServletRequest request) {
    return handleFailure(new ApiFailure(ApiError.VALIDATION_ERROR), request);
  }

  @ExceptionHandler({
    MethodArgumentTypeMismatchException.class, MissingServletRequestParameterException.class
  })
  ResponseEntity<ProblemDetail> handleArgument(HttpServletRequest request) {
    return handleFailure(new ApiFailure(ApiError.INVALID_QUERY), request);
  }

  @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
  ResponseEntity<ProblemDetail> handleMediaType(HttpServletRequest request) {
    return handleFailure(new ApiFailure(ApiError.UNSUPPORTED_MEDIA_TYPE), request);
  }

  @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
  ResponseEntity<ProblemDetail> handleMethod(
      HttpRequestMethodNotSupportedException failure, HttpServletRequest request) {
    ResponseEntity<ProblemDetail> problem =
        handleFailure(new ApiFailure(ApiError.METHOD_NOT_ALLOWED), request);
    return ResponseEntity.status(ApiError.METHOD_NOT_ALLOWED.status())
        .headers(problem.getHeaders())
        .allow(failure.getSupportedHttpMethods().toArray(HttpMethod[]::new))
        .body(problem.getBody());
  }

  @ExceptionHandler(PessimisticLockingFailureException.class)
  ResponseEntity<ProblemDetail> handleLock(HttpServletRequest request) {
    return handleFailure(new ApiFailure(ApiError.RETRY_LATER), request);
  }

  @ExceptionHandler(Exception.class)
  ResponseEntity<ProblemDetail> handleUnexpected(Exception failure, HttpServletRequest request) {
    LOGGER.error("Неожиданная ошибка API. Тип={}", failure.getClass().getName());
    return handleFailure(new ApiFailure(ApiError.INTERNAL_ERROR), request);
  }
}
