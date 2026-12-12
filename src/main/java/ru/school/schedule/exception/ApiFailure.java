package ru.school.schedule.exception;

import java.util.List;

/** Отказ операции с безопасным кодом и необязательной информацией о полях. */
public class ApiFailure extends RuntimeException {
  /** Код ошибки. */
  private final ApiError error;
  /** Ошибки полей. */
  private final List<InvalidField> fields;
  /** Причины конфликтов. */
  private final List<Conflict> conflicts;

  /**
   * Создаёт отказ без привязки к полю.
   *
   * @param error код ошибки
   */
  public ApiFailure(ApiError error) {
    this(error, List.of());
  }

  /**
   * Создаёт отказ с ошибками полей.
   *
   * @param error код ошибки запроса
   * @param fields сведения о полях без значений, введённых пользователем
   */
  public ApiFailure(ApiError error, List<InvalidField> fields) {
    this(error, fields, List.of());
  }

  private ApiFailure(ApiError error, List<InvalidField> fields, List<Conflict> conflicts) {
    super(error.detail());
    this.error = error;
    this.fields = List.copyOf(fields);
    this.conflicts = List.copyOf(conflicts);
  }

  /**
   * Формирует единообразное сообщение о некорректном поле.
   *
   * @param field имя поля
   * @param message сообщение для пользователя
   * @return ошибка валидации
   */
  public static ApiFailure invalidField(String field, String message) {
    return new ApiFailure(ApiError.VALIDATION_ERROR,
        List.of(new InvalidField(field, "INVALID_VALUE", message)));
  }

  /**
   * Формирует отказ по всем найденным пересечениям расписания.
   *
   * @param conflicts упорядоченные причины
   * @return конфликт расписания
   */
  public static ApiFailure scheduleConflict(List<Conflict> conflicts) {
    return new ApiFailure(ApiError.SCHEDULE_CONFLICT, List.of(), conflicts);
  }

  /**
   * Возвращает причины конфликта расписания.
   *
   * @return причины конфликта расписания
   */
  public List<Conflict> conflicts() {
    return conflicts;
  }

  /**
   * Безопасная причина конфликта расписания.
   *
   * @param code код пересечения
   * @param message сообщение для пользователя
   */
  public record Conflict(String code, String message) {}

  /**
   * Возвращает код ошибки запроса.
   *
   * @return код ошибки запроса
   */
  public ApiError error() {
    return error;
  }

  /**
   * Возвращает список ошибок полей.
   *
   * @return список ошибок полей
   */
  public List<InvalidField> fields() {
    return fields;
  }

  /**
   * Ошибка отдельного поля.
   *
   * @param field имя поля
   * @param code код причины
   * @param message безопасное пояснение
   */
  public record InvalidField(String field, String code, String message) {}
}
