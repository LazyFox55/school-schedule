package ru.school.schedule.service;

import java.sql.SQLException;
import java.util.List;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import ru.school.schedule.dto.ScheduleDtos.LessonDetail;
import ru.school.schedule.dto.ScheduleDtos.LessonInput;
import ru.school.schedule.dto.ScheduleDtos.LessonUpdate;
import ru.school.schedule.entity.Lesson;
import ru.school.schedule.entity.SubgroupId;
import ru.school.schedule.exception.ApiError;
import ru.school.schedule.exception.ApiFailure;
import ru.school.schedule.exception.ApiFailure.Conflict;
import ru.school.schedule.repository.LessonRepository;
import ru.school.schedule.repository.LessonSlotRepository;
import ru.school.schedule.service.ScheduleConflicts.Candidate;
import ru.school.schedule.service.ScheduleConflicts.Position;
import ru.school.schedule.service.ScheduleConflicts.Reason;

/** Записывает уроки с блокировками звонков и ручной сверкой ожидаемой версии. */
@Service
public class ScheduleWriteService {
  private final LessonRepository lessons;
  private final LessonSlotRepository slots;
  private final ScheduleReferences references;
  private final ScheduleConflicts conflicts;

  ScheduleWriteService(LessonRepository lessons, LessonSlotRepository slots,
      ScheduleReferences references, ScheduleConflicts conflicts) {
    this.lessons = lessons;
    this.slots = slots;
    this.references = references;
    this.conflicts = conflicts;
  }

  /**
   * Записывает новый урок после проверки свободного слота.
   *
   * @param input поля урока
   * @return административная карточка версии 0
   */
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public LessonDetail create(LessonInput input) {
    validate(input);
    try {
      lessons.limitLockWait();
      lockSlot(input.lessonNumber());
      verifyDestination(input, 0);
      Lesson lesson = lessons.saveAndFlush(new Lesson(input.weekday(), input.lessonNumber(),
          SubgroupId.audience(input.classId(), input.subgroupNumber()), input.subjectId(),
          input.teacherId(), input.classroomId()));
      return ScheduleReadService.detailOf(lessons, lesson.getId());
    } catch (DataAccessException failure) {
      throw translate(failure);
    }
  }

  /**
   * Заменяет один урок, читая версию из заблокированной строки.
   *
   * @param id урок
   * @param request полная замена и ожидаемая версия
   * @return административная карточка после изменения
   */
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public LessonDetail update(long id, LessonUpdate request) {
    checkId(id);
    valid(request.expectedVersion() != null && request.expectedVersion() >= 0,
        "expectedVersion");
    LessonInput input = request.lesson();
    validate(input);
    try {
      Lesson lesson = lockCurrent(id, request.expectedVersion());
      short oldSlot = lesson.getLessonNumber();
      short newSlot = input.lessonNumber();
      lockSlot((short) Math.min(oldSlot, newSlot));
      if (oldSlot != newSlot) {
        lockSlot((short) Math.max(oldSlot, newSlot));
      }
      verifyDestination(input, id);
      lesson.change(input.weekday(), newSlot, SubgroupId.audience(input.classId(),
          input.subgroupNumber()), input.subjectId(), input.teacherId(), input.classroomId());
      lessons.flush();
      return ScheduleReadService.detailOf(lessons, id);
    } catch (DataAccessException failure) {
      throw translate(failure);
    }
  }

  /**
   * Отменяет урок при совпавшей версии.
   *
   * @param id урок
   * @param expectedVersion версия из карточки
   */
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public void delete(long id, long expectedVersion) {
    checkId(id);
    if (expectedVersion < 0) {
      throw new ApiFailure(ApiError.INVALID_QUERY);
    }
    try {
      Lesson lesson = lockCurrent(id, expectedVersion);
      lockSlot(lesson.getLessonNumber());
      lessons.delete(lesson);
      lessons.flush();
    } catch (DataAccessException failure) {
      throw translate(failure);
    }
  }

  private Lesson lockCurrent(long id, long expectedVersion) {
    lessons.limitLockWait();
    Lesson lesson = lessons.lock(id).orElseThrow(() -> new ApiFailure(ApiError.NOT_FOUND));
    if (lesson.getVersion() != expectedVersion) {
      throw new ApiFailure(ApiError.LESSON_CHANGED);
    }
    return lesson;
  }

  private void lockSlot(short number) {
    slots.lock(number).orElseThrow(() -> new ApiFailure(ApiError.INVALID_REFERENCE));
  }

  private void verifyDestination(LessonInput input, long excludeId) {
    references.check(input.classId(), input.subgroupNumber(), input.subjectId(), input.teacherId());
    references.checkClassroom(input.classroomId());
    Position position = new Position(input.weekday(), input.lessonNumber());
    Candidate candidate = new Candidate(position, input.classId(), input.subgroupNumber(),
        input.teacherId(), input.classroomId());
    List<Conflict> reasons = conflicts.check(candidate,
        lessons.occupancyAt(input.weekday(), input.lessonNumber()), excludeId);
    if (!reasons.isEmpty()) {
      throw ApiFailure.scheduleConflict(reasons);
    }
  }

  private static void validate(LessonInput input) {
    valid(input.weekday() != null && input.weekday() >= 1 && input.weekday() <= 5, "weekday");
    valid(input.lessonNumber() != null && input.lessonNumber() >= 1 && input.lessonNumber() <= 6,
        "lessonNumber");
    valid(positive(input.classId()), "classId");
    valid(positive(input.subjectId()), "subjectId");
    valid(positive(input.teacherId()), "teacherId");
    valid(positive(input.classroomId()), "classroomId");
    valid(subgroupAllowed(input.subgroupNumber()), "subgroupNumber");
  }

  private static void valid(boolean valid, String field) {
    if (!valid) {
      throw ApiFailure.invalidField(field, "Недопустимое значение");
    }
  }

  static boolean positive(Long value) {
    return value != null && value > 0;
  }

  static boolean subgroupAllowed(Short number) {
    return number == null || number == 1 || number == 2;
  }

  static void checkId(long id) {
    if (id <= 0) {
      throw new ApiFailure(ApiError.INVALID_QUERY);
    }
  }

  private static RuntimeException translate(DataAccessException failure) {
    for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
      if (cause instanceof ConstraintViolationException violation
          && "23505".equals(violation.getSQLState())) {
        String constraint = violation.getConstraintName();
        if ("uq_lessons_teacher_slot".equals(constraint)) {
          return ApiFailure.scheduleConflict(List.of(Reason.TEACHER_BUSY.describe()));
        }
        if ("uq_lessons_classroom_slot".equals(constraint)) {
          return ApiFailure.scheduleConflict(List.of(Reason.CLASSROOM_BUSY.describe()));
        }
      }
      if (cause instanceof SQLException sql) {
        String state = sql.getSQLState();
        if ("23503".equals(state)) {
          return new ApiFailure(ApiError.REFERENCE_CHANGED);
        }
        if ("55P03".equals(state) || "40P01".equals(state)) {
          return new ApiFailure(ApiError.RETRY_LATER);
        }
      }
    }
    return failure;
  }
}
