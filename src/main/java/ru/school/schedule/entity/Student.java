package ru.school.schedule.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Карточка ученика и его принадлежность к классу и подгруппе. */
@Entity
@Table(name = "students")
public class Student {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(name = "full_name", nullable = false, length = 160)
  private String fullName;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "class_id", nullable = false)
  private SchoolClass schoolClass;

  @Column(name = "subgroup_number")
  private Short subgroupNumber;

  /** Создаёт объект для JPA. */
  protected Student() {}

  /**
   * Создаёт карточку ученика.
   *
   * @param fullName проверенное ФИО
   * @param schoolClass класс ученика
   * @param subgroupNumber номер подгруппы или null
   */
  public Student(String fullName, SchoolClass schoolClass, Short subgroupNumber) {
    update(fullName, schoolClass, subgroupNumber);
  }

  /**
   * Обновляет карточку и обе части принадлежности к подгруппе.
   *
   * @param fullName проверенное ФИО
   * @param schoolClass класс ученика
   * @param subgroupNumber номер подгруппы или null
   */
  public void update(String fullName, SchoolClass schoolClass, Short subgroupNumber) {
    this.fullName = fullName;
    this.schoolClass = schoolClass;
    this.subgroupNumber = subgroupNumber;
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
   * Возвращает ФИО ученика.
   *
   * @return ФИО ученика
   */
  public String getFullName() {
    return fullName;
  }

  /**
   * Возвращает класс ученика.
   *
   * @return класс ученика
   */
  public SchoolClass getSchoolClass() {
    return schoolClass;
  }

  /**
   * Возвращает номер подгруппы или null, если она не назначена.
   *
   * @return номер подгруппы или null, если она не назначена
   */
  public Short getSubgroupNumber() {
    return subgroupNumber;
  }
}
