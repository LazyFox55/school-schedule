package ru.school.schedule.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Класс, к которому относится карточка ученика. */
@Entity
@Table(name = "school_classes")
public class SchoolClass {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, length = 12)
  private String code;

  /** Создаёт объект для JPA. */
  protected SchoolClass() {}

  /**
   * Создаёт карточку в справочнике.
   *
   * @param code проверенное значение
   */
  public SchoolClass(String code) {
    this.code = code;
  }

  /**
   * Обновляет код класса.
   *
   * @param code проверенное значение
   */
  public void rename(String code) {
    this.code = code;
  }

  /**
   * Возвращает идентификатор класса.
   *
   * @return идентификатор класса
   */
  public Long getId() {
    return id;
  }

  /**
   * Возвращает отображаемый код класса.
   *
   * @return отображаемый код класса
   */
  public String getCode() {
    return code;
  }
}
