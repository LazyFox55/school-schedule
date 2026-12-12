package ru.school.schedule.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import ru.school.schedule.dto.StatisticsDtos.Statistics;
import ru.school.schedule.service.StatisticsService;

/** Публикует статистику для активного администратора. */
@RestController
@Tag(name = "Статистика")
class StatisticsController {
  private final StatisticsService service;

  StatisticsController(StatisticsService service) {
    this.service = service;
  }

  /**
   * Возвращает три блока статистики без кэширования.
   *
   * @return три блока статистики без кэширования
   */
  @GetMapping(path = "/api/statistics", produces = MediaType.APPLICATION_JSON_VALUE)
  @Operation(summary = "Получить статистику школы")
  ResponseEntity<Statistics> statistics() {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.read());
  }
}
