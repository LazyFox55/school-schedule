package ru.school.schedule.service;

import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;
import ru.school.schedule.exception.ApiFailure.Conflict;
import ru.school.schedule.repository.LessonRepository.Occupancy;

/** Проверяет пересечения создания, редактирования и подбора по одним правилам. */
@Component
class ScheduleConflicts {
  /** Ключ слота, общий для группировки и проверки занятости. */
  record Position(short weekday, short lessonNumber) {}

  /** Проверяемые ресурсы одного урока. */
  record Candidate(Position position, long classId, Short subgroupNumber,
      long teacherId, long classroomId) {}

  /** Порядок объявления определяет порядок причин в ответе. */
  enum Reason {
    TEACHER_BUSY("У преподавателя уже есть урок в это время"),
    CLASSROOM_BUSY("Кабинет уже занят"),
    CLASS_BUSY("В это время уже занят класс или одна из его подгрупп"),
    SUBGROUP_BUSY("У подгруппы уже есть урок в это время");

    private final String message;

    Reason(String message) {
      this.message = message;
    }

    Conflict describe() {
      return new Conflict(name(), message);
    }
  }

  /**
   * Возвращает причины пересечения без повторов. ID 0 не соответствует сохранённому уроку.
   *
   * @param candidate проверяемый урок
   * @param lessons занятость рассматриваемого слота
   * @param excludeId идентификатор редактируемого урока или 0
   * @return причины в порядке контракта API
   */
  List<Conflict> check(Candidate candidate, List<Occupancy> lessons, long excludeId) {
    EnumSet<Reason> reasons = EnumSet.noneOf(Reason.class);
    for (Occupancy lesson : lessons) {
      if (lesson.getId() == excludeId || lesson.getWeekday() != candidate.position().weekday()
          || lesson.getLessonNumber() != candidate.position().lessonNumber()) {
        continue;
      }
      if (lesson.getTeacherId() == candidate.teacherId()) {
        reasons.add(Reason.TEACHER_BUSY);
      }
      if (lesson.getClassroomId() == candidate.classroomId()) {
        reasons.add(Reason.CLASSROOM_BUSY);
      }
      if (lesson.getClassId() == candidate.classId()) {
        if (lesson.getSubgroupNumber() == null || candidate.subgroupNumber() == null) {
          reasons.add(Reason.CLASS_BUSY);
        } else if (Objects.equals(lesson.getSubgroupNumber(), candidate.subgroupNumber())) {
          reasons.add(Reason.SUBGROUP_BUSY);
        }
      }
    }
    return reasons.stream().map(Reason::describe).toList();
  }
}
