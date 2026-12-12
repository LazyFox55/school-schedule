package ru.school.schedule.exception;

import org.springframework.http.HttpStatus;

/** Машиночитаемые коды API и безопасные сообщения для пользователя. */
public enum ApiError {
  /** Поля запроса некорректны. */
  VALIDATION_ERROR(HttpStatus.BAD_REQUEST, "Проверьте введённые данные"),
  /** Параметры запроса некорректны. */
  INVALID_QUERY(HttpStatus.BAD_REQUEST, "Некорректные параметры запроса"),
  /** Карточка справочника отсутствует или имеет неверный тип. */
  INVALID_REFERENCE(HttpStatus.BAD_REQUEST,
      "Выберите существующую запись соответствующего справочника"),
  /** Действующий пароль введён неверно. */
  INVALID_CURRENT_PASSWORD(HttpStatus.BAD_REQUEST, "Текущий пароль указан неверно"),
  /** Рабочей сессии нет. */
  AUTH_REQUIRED(HttpStatus.UNAUTHORIZED, "Войдите в систему"),
  /** Адрес или пароль не прошли проверку. */
  INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "Неверный адрес электронной почты или пароль"),
  /** Аккаунту недоступен запрошенный маршрут. */
  ACCESS_DENIED(HttpStatus.FORBIDDEN, "Недостаточно прав"),
  /** Не удалось подтвердить CSRF-токен. */
  CSRF_INVALID(HttpStatus.FORBIDDEN, "Обновите страницу и повторите действие"),
  /** Аккаунт ожидает решения администратора. */
  ACCOUNT_PENDING(HttpStatus.FORBIDDEN, "Аккаунт ожидает подтверждения"),
  /** Аккаунт заблокирован администратором. */
  ACCOUNT_BLOCKED(HttpStatus.FORBIDDEN, "Аккаунт заблокирован"),
  /** Запись с запрошенным идентификатором отсутствует. */
  NOT_FOUND(HttpStatus.NOT_FOUND, "Запись не найдена"),
  /** Канонический адрес уже зарегистрирован. */
  EMAIL_TAKEN(HttpStatus.CONFLICT, "Этот адрес электронной почты уже используется"),
  /** Значение уже занято в справочнике. */
  DUPLICATE_VALUE(HttpStatus.CONFLICT, "Такая запись уже существует"),
  /** На удаляемую запись ссылаются другие записи. */
  IN_USE(HttpStatus.CONFLICT, "Запись используется"),
  /** Карточка уже принадлежит другому аккаунту. */
  PROFILE_ALREADY_LINKED(HttpStatus.CONFLICT, "Карточка уже связана с другим аккаунтом"),
  /** Новое назначение или переход недопустимы. */
  INVALID_ACCOUNT_TRANSITION(HttpStatus.CONFLICT, "Переход между состояниями недоступен"),
  /** Операция оставила бы систему без действующего администратора. */
  LAST_ACTIVE_ADMIN(HttpStatus.CONFLICT, "Сохраните хотя бы одного активного администратора"),
  /** Карточка изменилась во время выполнения запроса. */
  REFERENCE_CHANGED(HttpStatus.CONFLICT, "Связанная запись изменилась. Обновите данные"),
  /** Урок изменился после получения карточки. */
  LESSON_CHANGED(HttpStatus.CONFLICT, "Урок изменён другим запросом. Обновите расписание"),
  /** В целевом слоте есть пересечения. */
  SCHEDULE_CONFLICT(HttpStatus.CONFLICT, "Конфликт расписания"),
  /** Метод не поддерживается ресурсом. */
  METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "Метод запроса не поддерживается"),
  /** Формат тела не поддерживается ресурсом. */
  UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Формат тела не поддерживается"),
  /** Временный отказ транзакции. */
  RETRY_LATER(HttpStatus.SERVICE_UNAVAILABLE, "Операция временно недоступна. Повторите попытку"),
  /** Непредвиденная ошибка без раскрытия технических деталей. */
  INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Не удалось выполнить операцию");

  private final HttpStatus status;
  private final String detail;

  ApiError(HttpStatus status, String detail) {
    this.status = status;
    this.detail = detail;
  }

  /**
   * Возвращает соответствующий HTTP-статус.
   *
   * @return соответствующий HTTP-статус
   */
  public HttpStatus status() {
    return status;
  }

  /**
   * Возвращает сообщение для пользователя.
   *
   * @return сообщение для пользователя
   */
  public String detail() {
    return detail;
  }
}
