package ru.school.schedule.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.util.List;

/** Контракт статистики повторяющегося недельного расписания. */
public final class StatisticsDtos {
  private StatisticsDtos() {}

  /**
   * Три блока статистики из одного снимка базы.
   *
   * @param overview численность пользователей и объектов
   * @param teacherLoad нагрузка по преподавателям
   * @param classroomUsage занятость по кабинетам
   */
  public record Statistics(
      Overview overview, List<TeacherLoad> teacherLoad, List<ClassroomUsage> classroomUsage) {}

  /**
   * Численность пользователей и справочников.
   *
   * @param usersTotal все учётные записи
   * @param usersByRole назначенные роли
   * @param usersWithoutRole учётные записи без роли
   * @param classes классы
   * @param teachers преподаватели
   * @param subjects предметы
   * @param classrooms кабинеты
   */
  public record Overview(long usersTotal, RoleCounts usersByRole, long usersWithoutRole,
      long classes, long teachers, long subjects, long classrooms) {}

  /**
   * Численность по назначенным ролям независимо от состояния аккаунта.
   *
   * @param student ученики
   * @param teacher преподаватели
   * @param admin администраторы
   */
  public record RoleCounts(@JsonProperty("STUDENT") long student,
      @JsonProperty("TEACHER") long teacher, @JsonProperty("ADMIN") long admin) {}

  /**
   * Количество записей расписания преподавателя за неделю.
   *
   * @param teacherId преподаватель
   * @param teacherName имя преподавателя
   * @param lessonsPerWeek количество уроков, включая уроки подгрупп
   */
  public record TeacherLoad(long teacherId, String teacherName, long lessonsPerWeek) {}

  /**
   * Занятые слоты кабинета относительно всех доступных слотов недели.
   *
   * @param classroomId кабинет
   * @param classroomCode код кабинета
   * @param occupiedSlots занятые пары дня и звонка
   * @param totalSlots доступные пары дня и звонка
   * @param usagePercent доля в процентах или null при нулевом знаменателе
   */
  public record ClassroomUsage(long classroomId, String classroomCode, long occupiedSlots,
      long totalSlots, BigDecimal usagePercent) {}
}
