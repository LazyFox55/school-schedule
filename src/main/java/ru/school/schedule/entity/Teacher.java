package ru.school.schedule.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Карточка учителя для привязки аккаунта и просмотра личного кабинета. */
@Entity
@Table(name = "teachers")
public class Teacher {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "full_name", nullable = false, length = 160)
  private String fullName;

  /** Создаёт объект для JPA. */
  protected Teacher() {}

  /**
   * Создаёт карточку в справочнике.
   *
   * @param fullName проверенное значение
   */
  public Teacher(String fullName) {
    this.fullName = fullName;
  }

  /**
   * Обновляет ФИО учителя.
   *
   * @param fullName проверенное значение
   */
  public void rename(String fullName) {
    this.fullName = fullName;
  }

  /**
   * Возвращает идентификатор карточки.
   *
   * @return идентификатор карточки
   */
  public Long getId() {
    return id;
  }

  /**
   * Возвращает ФИО учителя.
   *
   * @return ФИО учителя
   */
  public String getFullName() {
    return fullName;
  }
}
