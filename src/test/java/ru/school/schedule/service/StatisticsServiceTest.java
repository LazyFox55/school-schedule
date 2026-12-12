package ru.school.schedule.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Проверяет округление долей и специальное значение при отсутствии слотов. */
class StatisticsServiceTest {
  @Test
  void roundsHalfUpAndDistinguishesZeroFromUnknown() {
    assertThat(StatisticsService.percentage(1, 30)).isEqualByComparingTo("3.33");
    assertThat(StatisticsService.percentage(1, 32)).isEqualByComparingTo("3.13");
    assertThat(StatisticsService.percentage(30, 30)).isEqualByComparingTo("100.00");
    assertThat(StatisticsService.percentage(0, 30)).isEqualByComparingTo("0.00");
    assertThat(StatisticsService.percentage(0, 0)).isNull();
  }
}
