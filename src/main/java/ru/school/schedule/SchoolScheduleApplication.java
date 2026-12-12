package ru.school.schedule;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;

/** Запускает веб-приложение школьного расписания. */
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
@OpenAPIDefinition(info = @Info(title = "Школьное расписание", version = "0.1.0"))
public class SchoolScheduleApplication {
  /** Создаёт экземпляр для Spring или Flyway. */
  public SchoolScheduleApplication() {}


  /**
   * Запускает Spring Boot с выбранным окружением.
   *
   * @param args аргументы командной строки
   */
  public static void main(String[] args) {
    SpringApplication.run(SchoolScheduleApplication.class, args);
  }
}
