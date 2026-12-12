package ru.school.schedule.configuration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import ru.school.schedule.exception.ApiFailure;
import ru.school.schedule.service.AccountService;

/** Запускает начальную настройку администратора по явной конфигурации. */
@Component
@Profile("!demo")
public class BootstrapAdministrator implements ApplicationRunner {
  private static final Logger LOGGER = LoggerFactory.getLogger(BootstrapAdministrator.class);
  private final AccountService accounts;
  private final Environment environment;

  /**
   * Настраивает чтение параметров запуска.
   *
   * @param accounts сервис аккаунтов
   * @param environment свойства текущего окружения
   */
  public BootstrapAdministrator(AccountService accounts, Environment environment) {
    this.accounts = accounts;
    this.environment = environment;
  }

  /**
   * Создаёт первый аккаунт администратора, когда это разрешено в окружении.
   *
   * @param args аргументы приложения
   */
  @Override
  public void run(ApplicationArguments args) {
    if (!environment.getProperty("BOOTSTRAP_ADMIN_ENABLED", Boolean.class, false)) {
      return;
    }
    try {
      if (accounts.bootstrap(true, environment.getProperty("BOOTSTRAP_ADMIN_EMAIL"),
          environment.getProperty("BOOTSTRAP_ADMIN_PASSWORD"))) {
        LOGGER.info("Первый администратор создан");
      }
    } catch (ApiFailure failure) {
      throw new IllegalStateException(
          "Не удалось создать первого администратора. Проверьте конфигурацию: "
              + failure.error().name());
    }
  }
}
