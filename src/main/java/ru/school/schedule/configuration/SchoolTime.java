package ru.school.schedule.configuration;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Источник времени школьного календаря. */
@Configuration
public class SchoolTime {
  /** Создаёт экземпляр для Spring или Flyway. */
  public SchoolTime() {}

  /** Часовой пояс школы, независимо от настроек Java и клиента. */
  public static final ZoneId ZONE = ZoneId.of("Europe/Moscow");

  /**
   * Возвращает системные часы школы.
   *
   * @return системные часы школы
   */
  @Bean
  Clock schoolClock() {
    return Clock.system(ZONE);
  }
}
