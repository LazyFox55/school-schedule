package ru.school.schedule.service;

import org.springframework.stereotype.Component;
import ru.school.schedule.entity.SubgroupId;
import ru.school.schedule.exception.ApiError;
import ru.school.schedule.exception.ApiFailure;
import ru.school.schedule.repository.ClassroomRepository;
import ru.school.schedule.repository.SchoolClassRepository;
import ru.school.schedule.repository.SubgroupRepository;
import ru.school.schedule.repository.SubjectRepository;
import ru.school.schedule.repository.TeacherRepository;

/** Проверяет ссылки, общие для записи и подбора урока. */
@Component
class ScheduleReferences {
  private final SchoolClassRepository classes;
  private final SubgroupRepository subgroups;
  private final SubjectRepository subjects;
  private final TeacherRepository teachers;
  private final ClassroomRepository classrooms;

  ScheduleReferences(SchoolClassRepository classes, SubgroupRepository subgroups,
      SubjectRepository subjects, TeacherRepository teachers, ClassroomRepository classrooms) {
    this.classes = classes;
    this.subgroups = subgroups;
    this.subjects = subjects;
    this.teachers = teachers;
    this.classrooms = classrooms;
  }

  /**
   * Проверяет справочники и проверяет номер подгруппы именно в указанном классе.
   *
   * @param classId класс
   * @param subgroupNumber номер подгруппы или null
   * @param subjectId предмет
   * @param teacherId учитель
   */
  void check(long classId, Short subgroupNumber, long subjectId, long teacherId) {
    if (!classes.existsById(classId)
        || (subgroupNumber != null && !subgroups.existsById(new SubgroupId(classId, subgroupNumber)))
        || !subjects.existsById(subjectId) || !teachers.existsById(teacherId)) {
      throw new ApiFailure(ApiError.INVALID_REFERENCE);
    }
  }

  /**
   * Проверяет кабинет, указанный при записи.
   *
   * @param classroomId кабинет
   */
  void checkClassroom(long classroomId) {
    if (!classrooms.existsById(classroomId)) {
      throw new ApiFailure(ApiError.INVALID_REFERENCE);
    }
  }
}
