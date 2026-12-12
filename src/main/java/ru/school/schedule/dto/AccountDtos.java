package ru.school.schedule.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.List;
import ru.school.schedule.entity.AccountStatus;
import ru.school.schedule.entity.UserRole;

/** Запросы и ответы API учётных записей без доступа к JPA-сущностям. */
public final class AccountDtos {
  private AccountDtos() {}

  /**
   * Данные для регистрации и входа.
   *
   * @param email адрес электронной почты
   * @param password пароль
   */
  public record Credentials(
      String email, @Schema(accessMode = Schema.AccessMode.WRITE_ONLY) String password) {}

  /**
   * Ответ после регистрации.
   *
   * @param email нормализованный адрес
   * @param status состояние заявки
   */
  public record Registration(String email, AccountStatus status) {}

  /**
   * Токен для следующего запроса с изменением состояния.
   *
   * @param headerName имя HTTP-заголовка
   * @param token значение токена
   */
  public record Csrf(String headerName, String token) {}

  /**
   * Административное представление аккаунта.
   *
   * @param id идентификатор аккаунта
   * @param email адрес электронной почты
   * @param status состояние
   * @param role назначенная роль или null
   * @param studentId идентификатор ученика или null
   * @param teacherId идентификатор учителя или null
   */
  public record UserAdmin(
      long id, String email, AccountStatus status, UserRole role, Long studentId, Long teacherId) {}

  /**
   * Полное назначение аккаунта в административном PATCH.
   *
   * @param status новое состояние
   * @param role назначаемая роль или null
   * @param studentId идентификатор ученика или null
   * @param teacherId идентификатор учителя или null
   */
  public record AccountUpdate(
      @JsonProperty(required = true) @NotNull AccountStatus status,
      @JsonProperty(required = true) UserRole role,
      @JsonProperty(required = true) @Positive Long studentId,
      @JsonProperty(required = true) @Positive Long teacherId) {}

  /**
   * Страница результатов поиска.
   *
   * @param items записи текущей страницы
   * @param page номер страницы с нуля
   * @param size запрошенный размер страницы
   * @param totalElements количество подходящих записей
   * @param totalPages количество страниц
   */
  public record Accounts(
      List<UserAdmin> items, int page, int size, long totalElements, int totalPages) {}

  /**
   * Собственные данные пользователя.
   *
   * @param email адрес электронной почты
   * @param role текущая роль
   * @param student карточка ученика или null
   * @param teacher карточка учителя или null
   */
  public record Profile(
      String email, UserRole role, StudentProfile student, TeacherProfile teacher) {}

  /**
   * Данные ученика в личном кабинете.
   *
   * @param fullName ФИО ученика
   * @param classCode код класса
   * @param subgroupNumber номер подгруппы или null
   */
  public record StudentProfile(String fullName, String classCode, Short subgroupNumber) {}

  /**
   * Данные учителя в личном кабинете.
   *
   * @param fullName ФИО учителя
   */
  public record TeacherProfile(String fullName) {}

  /**
   * Запрос смены собственного пароля.
   *
   * @param currentPassword действующий пароль
   * @param newPassword новый пароль
   */
  public record PasswordChange(
      @Schema(accessMode = Schema.AccessMode.WRITE_ONLY) String currentPassword,
      @Schema(accessMode = Schema.AccessMode.WRITE_ONLY) String newPassword) {}
}
