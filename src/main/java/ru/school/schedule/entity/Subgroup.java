package ru.school.schedule.entity;

import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;

/** Одна из двух фиксированных подгрупп класса. */
@Entity
@Table(name = "subgroups")
public class Subgroup {
  @EmbeddedId private SubgroupId id;

  @MapsId("classId")
  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "class_id", nullable = false)
  private SchoolClass schoolClass;

  /** Создаёт объект для JPA. */
  protected Subgroup() {}

  /**
   * Создаёт подгруппу, принадлежащую классу.
   *
   * @param schoolClass класс с сохранённым идентификатором
   * @param number номер подгруппы в классе
   */
  public Subgroup(SchoolClass schoolClass, short number) {
    this.schoolClass = schoolClass;
    this.id = new SubgroupId(schoolClass.getId(), number);
  }

  /**
   * Возвращает номер подгруппы в классе.
   *
   * @return номер подгруппы в классе
   */
  public short getNumber() {
    return id.getNumber();
  }
}
