package ru.school.schedule.exception;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Component;

/** Формирует одинаковые ответы из MVC и фильтров Spring Security. */
@Component
public class ApiProblems {
  private final ObjectMapper objectMapper;

  /**
   * Использует настроенный JSON-преобразователь приложения.
   *
   * @param objectMapper преобразователь для HTTP-ответов
   */
  public ApiProblems(ObjectMapper objectMapper) {
    this.objectMapper = objectMapper;
  }

  /**
   * Преобразует ошибку в RFC 9457.
   *
   * @param failure безопасная ошибка приложения
   * @param path путь запроса без строки параметров
   * @return тело ответа
   */
  public ProblemDetail describe(ApiFailure failure, String path) {
    ApiError error = failure.error();
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(error.status(), error.detail());
    problem.setTitle(error.detail());
    problem.setInstance(URI.create(path));
    problem.setProperty("code", error.name());
    if (!failure.fields().isEmpty()) {
      problem.setProperty("fieldErrors", failure.fields());
    }
    if (!failure.conflicts().isEmpty()) {
      problem.setType(URI.create("urn:javakr:problem:schedule-conflict"));
      problem.setDetail(failure.conflicts().getFirst().message());
      problem.setProperty("conflicts", failure.conflicts());
    }
    return problem;
  }

  /**
   * Записывает ответ до попадания запроса в MVC.
   *
   * @param response HTTP-ответ
   * @param path путь запроса
   * @param error код отказа
   * @throws IOException при невозможности отправить ответ
   */
  public void write(HttpServletResponse response, String path, ApiError error) throws IOException {
    response.setStatus(error.status().value());
    response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
    response.setHeader("Cache-Control", "no-store");
    objectMapper.writeValue(response.getOutputStream(), describe(new ApiFailure(error), path));
  }
}
