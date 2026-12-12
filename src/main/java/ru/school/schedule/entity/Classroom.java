package ru.school.schedule.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Школьный кабинет из школьного справочника. */
@Entity
@Table(name = "classrooms")
public class Classroom {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, length = 12)
  private String code;

  /** Создаёт объект для JPA. */
  protected Classroom() {}

  /**
   * Создаёт запись справочника.
   *
   * @param code проверенное значение
   */
  public Classroom(String code) {
    this.code = code;
  }

  /**
   * Обновляет отображаемое значение.
   *
   * @param code проверенное значение
   */
  public void rename(String code) {
    this.code = code;
  }

  /**
   * Возвращает идентификатор записи.
   *
   * @return идентификатор записи
   */
  public Long getId() {
    return id;
  }

  /**
   * Возвращает отображаемое значение.
   *
   * @return отображаемое значение
   */
  public String getCode() {
    return code;
  }
}
