package ru.school.schedule.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/** Тела запросов и ответов для справочников. */
public final class DirectoryDtos {
  private DirectoryDtos() {}

  /** Ответ справочника с идентификатором строки. */
  public interface Entry {
    /**
   * Возвращает идентификатор строки.
   *
   * @return идентификатор строки
   */
    long id();
  }

  /**
   * Данные ученика для создания или замены записи.
   *
   * @param fullName ФИО
   * @param classId класс
   * @param subgroupNumber номер подгруппы или null
   */
  public record StudentInput(
      @JsonProperty(required = true) String fullName,
      @JsonProperty(required = true) Long classId,
      @JsonProperty(required = true) Short subgroupNumber) {}

  /**
   * Карточка ученика.
   *
   * @param id идентификатор
   * @param fullName ФИО
   * @param classId класс
   * @param subgroupNumber номер подгруппы или null
   */
  public record StudentEntry(long id, String fullName, long classId, Short subgroupNumber)
      implements Entry {}

  /**
   * Данные для создания или замены карточки учителя.
   *
   * @param fullName ФИО
   */
  public record TeacherInput(@JsonProperty(required = true) String fullName) {}

  /**
   * Карточка учителя.
   *
   * @param id идентификатор
   * @param fullName ФИО
   */
  public record TeacherEntry(long id, String fullName) implements Entry {}

  /**
   * Данные для создания или замены предмета.
   *
   * @param name название
   */
  public record SubjectInput(@JsonProperty(required = true) String name) {}

  /**
   * Предмет из справочника.
   *
   * @param id идентификатор
   * @param name название
   */
  public record SubjectEntry(long id, String name) implements Entry {}

  /**
   * Данные для создания или замены класса либо кабинета.
   *
   * @param code код
   */
  public record CodeInput(@JsonProperty(required = true) String code) {}

  /**
   * Класс или кабинет.
   *
   * @param id идентификатор
   * @param code код
   */
  public record CodeEntry(long id, String code) implements Entry {}

  /**
   * Страница результатов поиска.
   *
   * @param <T> вид строки
   * @param items строки текущей страницы
   * @param page номер страницы с нуля
   * @param size запрошенный размер
   * @param totalElements количество подходящих строк
   * @param totalPages количество страниц
   */
  public record DirectoryPage<T>(
      List<T> items, int page, int size, long totalElements, int totalPages) {}

  /**
   * Желаемое состояние пары подгрупп.
   *
   * @param enabled включить или отключить обе подгруппы
   */
  public record SubgroupUpdate(@JsonProperty(required = true) Boolean enabled) {}

  /**
   * Сведения о подгруппе.
   *
   * @param number номер в классе
   * @param label подпись для интерфейса
   */
  public record SubgroupEntry(short number, String label) {}

  /**
   * Состояние пары подгрупп класса.
   *
   * @param classId идентификатор класса
   * @param enabled наличие подгрупп
   * @param items подгруппы по порядку номера
   */
  public record Subgroups(long classId, boolean enabled, List<SubgroupEntry> items) {}
}
