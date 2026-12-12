package ru.school.schedule.entity;

/** Состояние учётной записи. */
public enum AccountStatus {
  /** Заявка ожидает подтверждения. */
  PENDING,
  /** Вход разрешён. */
  ACTIVE,
  /** Вход и работа в старых сессиях запрещены. */
  BLOCKED
}
