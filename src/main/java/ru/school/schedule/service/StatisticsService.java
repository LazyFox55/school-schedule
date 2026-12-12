package ru.school.schedule.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import ru.school.schedule.dto.StatisticsDtos.ClassroomUsage;
import ru.school.schedule.dto.StatisticsDtos.Statistics;
import ru.school.schedule.repository.StatisticsRepository;

/** Собирает статистику из согласованного снимка PostgreSQL. */
@Service
public class StatisticsService {
  private final StatisticsRepository statistics;

  StatisticsService(StatisticsRepository statistics) {
    this.statistics = statistics;
  }

  /**
   * Возвращает численность объектов, недельная нагрузка и занятость кабинетов.
   *
   * @return численность объектов, недельная нагрузка и занятость кабинетов
   */
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Statistics read() {
    return new Statistics(statistics.overview(), statistics.teacherLoad(),
        statistics.classroomSlots().stream().map(room -> new ClassroomUsage(
            room.id(), room.code(), room.occupied(), room.total(),
            percentage(room.occupied(), room.total()))).toList());
  }

  /**
   * Вычисляет долю занятых слотов с округлением HALF_UP до двух знаков.
   *
   * @param occupied занятые слоты
   * @param total общее число слотов
   * @return процент или null при отсутствии доступных слотов
   */
  static BigDecimal percentage(long occupied, long total) {
    if (total == 0) {
      return null;
    }
    return BigDecimal.valueOf(occupied).movePointRight(2)
        .divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP);
  }
}
