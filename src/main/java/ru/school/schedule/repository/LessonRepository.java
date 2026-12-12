package ru.school.schedule.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ru.school.schedule.entity.Lesson;

/** Запросы к урокам с отдельными проекциями для просмотра и проверки занятости. */
public interface LessonRepository extends JpaRepository<Lesson, Long> {
  /** SQL-проекция занятости слотов. */
  String OCCUPANCY = """
      SELECT l.id, l.weekday, l.lesson_slot_number AS "lessonNumber", l.class_id AS "classId",
             l.subgroup_number AS "subgroupNumber", l.teacher_id AS "teacherId",
             l.classroom_id AS "classroomId"
      FROM lessons l
      """;
  /** SQL-проекция уроков для отображения. */
  String DISPLAY = """
      SELECT l.id, l.weekday, l.lesson_slot_number AS "lessonNumber", l.class_id AS "classId",
             l.subgroup_number AS "subgroupNumber", l.subject_id AS "subjectId",
             l.teacher_id AS "teacherId", l.classroom_id AS "classroomId", l.version,
             CAST(s.starts_at AS text) AS "startsAt", CAST(s.ends_at AS text) AS "endsAt",
             c.code AS "classCode",
             p.name AS "subjectName", t.full_name AS "teacherName", r.code AS "classroomCode"
      FROM lessons l
      JOIN lesson_slots s ON s.lesson_number = l.lesson_slot_number
      JOIN school_classes c ON c.id = l.class_id
      JOIN subjects p ON p.id = l.subject_id
      JOIN teachers t ON t.id = l.teacher_id
      JOIN classrooms r ON r.id = l.classroom_id
      """;

  /**
   * Ограничивает ожидание блокировки до конца текущей транзакции.
   *
   * @return установленное значение
   */
  @Query(value = "SELECT set_config('lock_timeout', '5s', true)", nativeQuery = true)
  String limitLockWait();

  /**
   * Читает актуальную строку урока с блокировкой без соединения таблиц.
   *
   * @param id идентификатор урока
   * @return строка с текущей версией или пустой результат
   */
  @Query(value = "SELECT * FROM lessons WHERE id = :id FOR UPDATE", nativeQuery = true)
  Optional<Lesson> lock(long id);

  /**
   * Читает занятость слота после получения блокировок звонков.
   *
   * @param weekday ISO-день недели
   * @param lessonNumber номер звонка
   * @return занятость в целевом слоте
   */
  @Query(value = OCCUPANCY + """
      WHERE l.weekday = :weekday AND l.lesson_slot_number = :lessonNumber
      """, nativeQuery = true)
  List<Occupancy> occupancyAt(short weekday, short lessonNumber);

  /**
   * Возвращает занятость всех учебных слотов недели для подбора.
   *
   * @return занятость всех учебных слотов недели для подбора
   */
  @Query(value = OCCUPANCY, nativeQuery = true)
  List<Occupancy> weeklyOccupancy();

  /**
   * Читает одну карточку с подписями и временем.
   *
   * @param id идентификатор урока
   * @return карточка, если урок существует
   */
  @Query(value = DISPLAY + "WHERE l.id = :id", nativeQuery = true)
  Optional<Display> detail(long id);

  /**
   * Получает уроки разрешённой области с серверной фильтрацией.
   *
   * @param weekday ISO-день или 0 для недели
   * @param classId класс или 0
   * @param classroomId кабинет или 0
   * @param teacherId учитель или 0
   * @param studentView ограничивать подгруппу для ученика
   * @param subgroupNumber подгруппа ученика или 0
   * @return уроки в порядке дня, звонка, класса, подгруппы и идентификатора
   */
  @Query(value = DISPLAY + """
      WHERE (:weekday = 0 OR l.weekday = :weekday)
        AND (:classId = 0 OR l.class_id = :classId)
        AND (:classroomId = 0 OR l.classroom_id = :classroomId)
        AND (:teacherId = 0 OR l.teacher_id = :teacherId)
        AND (NOT :studentView OR l.subgroup_number IS NULL OR l.subgroup_number = :subgroupNumber)
      ORDER BY l.weekday, l.lesson_slot_number, c.code, l.subgroup_number NULLS FIRST, l.id
      """, nativeQuery = true)
  List<Display> schedule(int weekday, long classId, long classroomId, long teacherId,
      boolean studentView, short subgroupNumber);

  /** Данные урока, необходимые для проверки пересечений. */
  interface Occupancy {
    /**
   * Возвращает урок.
   *
   * @return урок
   */
    long getId();

    /**
   * Возвращает ISO-день недели.
   *
   * @return ISO-день недели
   */
    short getWeekday();

    /**
   * Возвращает номер звонка.
   *
   * @return номер звонка
   */
    short getLessonNumber();

    /**
   * Возвращает класс.
   *
   * @return класс
   */
    long getClassId();

    /**
   * Возвращает подгруппа или null.
   *
   * @return подгруппа или null
   */
    Short getSubgroupNumber();

    /**
   * Возвращает учитель.
   *
   * @return учитель
   */
    long getTeacherId();

    /**
   * Возвращает кабинет.
   *
   * @return кабинет
   */
    long getClassroomId();
  }

  /** Урок с подписями справочников, полученными тем же запросом. */
  interface Display extends Occupancy {
    /**
   * Возвращает предмет.
   *
   * @return предмет
   */
    long getSubjectId();

    /**
   * Возвращает версия.
   *
   * @return версия
   */
    long getVersion();

    /**
   * Возвращает начало звонка.
   *
   * @return начало звонка
   */
    String getStartsAt();

    /**
   * Возвращает конец звонка.
   *
   * @return конец звонка
   */
    String getEndsAt();

    /**
   * Возвращает код класса.
   *
   * @return код класса
   */
    String getClassCode();

    /**
   * Возвращает название предмета.
   *
   * @return название предмета
   */
    String getSubjectName();

    /**
   * Возвращает полное имя учителя.
   *
   * @return полное имя учителя
   */
    String getTeacherName();

    /**
   * Возвращает код кабинета.
   *
   * @return код кабинета
   */
    String getClassroomCode();
  }
}
