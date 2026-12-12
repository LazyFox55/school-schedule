package ru.school.schedule.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalTime;

/** Один из шести общих звонков школы. */
@Entity
@Table(name = "lesson_slots")
public class LessonSlot {
  @Id
  @Column(name = "lesson_number")
  private short number;

  @Column(name = "starts_at", nullable = false)
  private LocalTime startsAt;

  @Column(name = "ends_at", nullable = false)
  private LocalTime endsAt;

  /** Конструктор для Hibernate. */
  /** Создаёт объект для JPA. */
  protected LessonSlot() {}

  /**
   * Возвращает номер звонка.
   *
   * @return номер звонка
   */
  public short getNumber() {
    return number;
  }

  /**
   * Возвращает время начала.
   *
   * @return время начала
   */
  public LocalTime getStartsAt() {
    return startsAt;
  }

  /**
   * Возвращает время окончания.
   *
   * @return время окончания
   */
  public LocalTime getEndsAt() {
    return endsAt;
  }
}
