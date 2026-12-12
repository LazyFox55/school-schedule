package ru.school.schedule.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/** Контракты просмотра и изменения еженедельного расписания. */
public final class ScheduleDtos {
  private ScheduleDtos() {}

  /**
   * Позиция и содержание нового урока.
   *
   * @param weekday ISO-день с понедельника по пятницу
   * @param lessonNumber номер звонка
   * @param classId класс
   * @param subgroupNumber номер подгруппы или null
   * @param subjectId предмет
   * @param teacherId учитель
   * @param classroomId кабинет
   */
  public record LessonInput(
      @JsonProperty(required = true) Short weekday,
      @JsonProperty(required = true) Short lessonNumber,
      @JsonProperty(required = true) Long classId,
      @JsonProperty(required = true) Short subgroupNumber,
      @JsonProperty(required = true) Long subjectId,
      @JsonProperty(required = true) Long teacherId,
      @JsonProperty(required = true) Long classroomId) {}

  /**
   * Полная замена урока с версией из административной карточки.
   *
   * @param weekday ISO-день с понедельника по пятницу
   * @param lessonNumber номер звонка
   * @param classId класс
   * @param subgroupNumber номер подгруппы или null
   * @param subjectId предмет
   * @param teacherId учитель
   * @param classroomId кабинет
   * @param expectedVersion версия перед редактированием
   */
  public record LessonUpdate(
      @JsonProperty(required = true) Short weekday,
      @JsonProperty(required = true) Short lessonNumber,
      @JsonProperty(required = true) Long classId,
      @JsonProperty(required = true) Short subgroupNumber,
      @JsonProperty(required = true) Long subjectId,
      @JsonProperty(required = true) Long teacherId,
      @JsonProperty(required = true) Long classroomId,
      @JsonProperty(required = true) Long expectedVersion) {

    /**
   * Возвращает поля урока без ожидаемой версии.
   *
   * @return поля урока без ожидаемой версии
   */
    public LessonInput lesson() {
      return new LessonInput(
          weekday, lessonNumber, classId, subgroupNumber, subjectId, teacherId, classroomId);
    }
  }

  /**
   * Урок с временем и подписями из справочников.
   *
   * @param id урок
   * @param weekday ISO-день недели
   * @param lessonNumber номер звонка
   * @param classId класс
   * @param subgroupNumber подгруппа или null
   * @param subjectId предмет
   * @param teacherId учитель
   * @param classroomId кабинет
   * @param startsAt время начала
   * @param endsAt время окончания
   * @param classCode код класса
   * @param subjectName название предмета
   * @param teacherName имя учителя
   * @param classroomCode код кабинета
   */
  public record LessonView(
      long id, short weekday, short lessonNumber, long classId, Short subgroupNumber,
      long subjectId, long teacherId, long classroomId,
      @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "08:30") LocalTime startsAt,
      @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "09:15") LocalTime endsAt,
      String classCode, String subjectName, String teacherName, String classroomCode) {}

  /**
   * Административная карточка урока.
   *
   * @param lesson поля урока на верхнем уровне JSON
   * @param version версия для изменения или удаления
   */
  public record LessonDetail(@JsonUnwrapped LessonView lesson, long version) {
    /**
   * Возвращает идентификатор урока.
   *
   * @return идентификатор урока
   */
    public long id() {
      return lesson.id();
    }
  }

  /**
   * Параметры календарного представления.
   *
   * @param scope область просмотра
   * @param classId выбранный класс
   * @param classroomId выбранный кабинет
   * @param date выбранная дата
   * @param period день или неделя
   */
  public record ScheduleQuery(
      String scope, Long classId, Long classroomId, String date, String period) {}

  /**
   * Согласованный снимок представления расписания.
   *
   * @param scope область просмотра
   * @param classId выбранный класс или null
   * @param classroomId выбранный кабинет или null
   * @param period день или неделя
   * @param date выбранная дата
   * @param weekStart понедельник ISO-недели
   * @param today текущая дата школы
   * @param schoolTimeZone часовой пояс школы
   * @param slots общие звонки
   * @param days дни с уроками
   * @param notice уведомление о назначении подгруппы или null
   */
  public record ScheduleView(
      String scope, Long classId, Long classroomId, String period, LocalDate date,
      LocalDate weekStart, LocalDate today, String schoolTimeZone,
      List<Slot> slots, List<ScheduleDay> days, Notice notice) {}

  /**
   * Звонок с интервалом.
   *
   * @param lessonNumber номер звонка
   * @param startsAt время начала
   * @param endsAt время окончания
   */
  public record Slot(short lessonNumber,
      @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "08:30") LocalTime startsAt,
      @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "09:15") LocalTime endsAt) {}

  /**
   * Уроки одной календарной даты.
   *
   * @param date дата
   * @param weekday ISO-номер дня
   * @param lessons упорядоченные уроки
   * @param message сообщение для пустого дня или null
   */
  public record ScheduleDay(LocalDate date, int weekday, List<LessonView> lessons, String message) {}

  /**
   * Информационное сообщение.
   *
   * @param code код уведомления
   * @param message текст для пользователя
   */
  public record Notice(String code, String message) {}

  /**
   * Один свободный вариант для урока.
   *
   * @param weekday ISO-день недели
   * @param lessonNumber номер звонка
   * @param startsAt время начала
   * @param endsAt время окончания
   * @param classroomId кабинет
   * @param classroomCode код кабинета
   */
  public record Option(short weekday, short lessonNumber,
      @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "08:30") LocalTime startsAt,
      @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "09:15") LocalTime endsAt,
      long classroomId, String classroomCode) {}

  /**
   * Найденные варианты в порядке дня, звонка, кода и идентификатора кабинета.
   *
   * @param options свободные варианты
   * @param message сообщение при отсутствии вариантов или null
   */
  public record Options(List<Option> options, String message) {}
}
