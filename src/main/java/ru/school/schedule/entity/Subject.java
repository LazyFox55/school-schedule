package ru.school.schedule.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Учебный предмет из школьного справочника. */
@Entity
@Table(name = "subjects")
public class Subject {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, length = 100)
  private String name;

  /** Создаёт объект для JPA. */
  protected Subject() {}

  /**
   * Создаёт запись справочника.
   *
   * @param name проверенное значение
   */
  public Subject(String name) {
    this.name = name;
  }

  /**
   * Обновляет отображаемое значение.
   *
   * @param name проверенное значение
   */
  public void rename(String name) {
    this.name = name;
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
  public String getName() {
    return name;
  }
}
