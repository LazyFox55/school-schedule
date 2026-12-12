package ru.school.schedule.controller;

import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Отвечает на техническую проверку доступности приложения. */
@RestController
public class HealthController {
  /** Создаёт экземпляр для Spring или Flyway. */
  public HealthController() {}


  /**
   * Возвращает состояние HTTP-интерфейса приложения.
   *
   * @return доступность приложения
   */
  @Operation(summary = "Проверить доступность приложения")
  @GetMapping("/api/health")
  public HealthResponse health() {
    return new HealthResponse("UP");
  }

  /**
   * Ответ технической проверки.
   *
   * @param status состояние приложения
   */
  public record HealthResponse(String status) {}
}
