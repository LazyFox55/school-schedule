package ru.school.schedule.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;

/** Составной ключ подгруппы внутри конкретного класса. */
@Embeddable
public class SubgroupId implements Serializable {
  /** Класс подгруппы. */
  @Column(name = "class_id")
  private Long classId;

  /** Номер подгруппы. */
  @Column(name = "number")
  private Short number;

  /** Создаёт объект для JPA. */
  protected SubgroupId() {}

  /**
   * Формирует ключ подгруппы.
   *
   * @param classId идентификатор класса
   * @param number номер подгруппы внутри класса
   */
  public SubgroupId(long classId, short number) {
    this.classId = classId;
    this.number = number;
  }

  /**
   * Формирует ссылку на учебную аудиторию урока.
   *
   * @param classId идентификатор класса
   * @param number номер подгруппы или null для всего класса
   * @return класс и номер подгруппы
   */
  public static SubgroupId audience(long classId, Short number) {
    SubgroupId audience = new SubgroupId();
    audience.classId = classId;
    audience.number = number;
    return audience;
  }

  /**
   * Возвращает номер подгруппы.
   *
   * @return номер подгруппы
   */
  public short getNumber() {
    return number;
  }

  /**
   * Сравнивает класс и номер подгруппы.
   *
   * @param other объект для сравнения
   * @return true, если оба поля ключа совпадают
   */
  @Override
  public boolean equals(Object other) {
    return other instanceof SubgroupId id
        && Objects.equals(classId, id.classId)
        && Objects.equals(number, id.number);
  }

  /**
   * Возвращает хеш составного ключа.
   *
   * @return хеш составного ключа
   */
  @Override
  public int hashCode() {
    return Objects.hash(classId, number);
  }
}
