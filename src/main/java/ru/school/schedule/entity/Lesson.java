package ru.school.schedule.entity;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.AttributeOverrides;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** Урок еженедельного расписания. Время определяется по номеру звонка. */
@Entity
@Table(name = "lessons")
public class Lesson {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false)
  private short weekday;

  @Column(name = "lesson_slot_number", nullable = false)
  private short lessonNumber;

  @Embedded
  @AttributeOverrides({
    @AttributeOverride(name = "classId", column = @Column(name = "class_id", nullable = false)),
    @AttributeOverride(name = "number", column = @Column(name = "subgroup_number"))
  })
  private SubgroupId audience;

  @Column(name = "subject_id", nullable = false)
  private long subjectId;

  @Column(name = "teacher_id", nullable = false)
  private long teacherId;

  @Column(name = "classroom_id", nullable = false)
  private long classroomId;

  @Version
  @Column(nullable = false)
  private long version;

  /** Конструктор для Hibernate. */
  /** Создаёт объект для JPA. */
  protected Lesson() {}

  /**
   * Создаёт урок с начальной версией 0.
   *
   * @param weekday ISO-день недели
   * @param lessonNumber номер звонка
   * @param audience класс и необязательная подгруппа
   * @param subjectId предмет
   * @param teacherId учитель
   * @param classroomId кабинет
   */
  public Lesson(short weekday, short lessonNumber, SubgroupId audience,
      long subjectId, long teacherId, long classroomId) {
    change(weekday, lessonNumber, audience, subjectId, teacherId, classroomId);
  }

  /**
   * Заменяет поля урока. Hibernate увеличивает версию при изменении сохранённых полей.
   *
   * @param weekday ISO-день недели
   * @param lessonNumber номер звонка
   * @param audience класс и необязательная подгруппа
   * @param subjectId предмет
   * @param teacherId учитель
   * @param classroomId кабинет
   */
  public void change(short weekday, short lessonNumber, SubgroupId audience,
      long subjectId, long teacherId, long classroomId) {
    this.weekday = weekday;
    this.lessonNumber = lessonNumber;
    this.audience = audience;
    this.subjectId = subjectId;
    this.teacherId = teacherId;
    this.classroomId = classroomId;
  }

  /**
   * Возвращает идентификатор сохранённой записи.
   *
   * @return идентификатор сохранённой записи
   */
  public long getId() {
    return id;
  }

  /**
   * Возвращает текущий номер звонка.
   *
   * @return текущий номер звонка
   */
  public short getLessonNumber() {
    return lessonNumber;
  }

  /**
   * Возвращает сохранённая версия.
   *
   * @return сохранённая версия
   */
  public long getVersion() {
    return version;
  }
}
