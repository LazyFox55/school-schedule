package ru.school.schedule.repository;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import ru.school.schedule.dto.StatisticsDtos.Overview;
import ru.school.schedule.dto.StatisticsDtos.RoleCounts;
import ru.school.schedule.dto.StatisticsDtos.TeacherLoad;

/** Выполняет три агрегирующих SQL-запроса без загрузки отдельных уроков. */
@Repository
public class StatisticsRepository {
  private final JdbcTemplate jdbc;

  StatisticsRepository(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  /**
   * Возвращает численность объектов и распределение всех аккаунтов по назначенным ролям.
   *
   * @return численность объектов и распределение всех аккаунтов по назначенным ролям
   */
  public Overview overview() {
    return jdbc.queryForObject("""
        SELECT count(*) AS users_total,
               count(*) FILTER (WHERE role = 'STUDENT') AS students,
               count(*) FILTER (WHERE role = 'TEACHER') AS instructors,
               count(*) FILTER (WHERE role = 'ADMIN') AS admins,
               count(*) FILTER (WHERE role IS NULL) AS unassigned,
               (SELECT count(*) FROM school_classes) AS classes,
               (SELECT count(*) FROM teachers) AS teachers,
               (SELECT count(*) FROM subjects) AS subjects,
               (SELECT count(*) FROM classrooms) AS classrooms
          FROM users
        """, (row, index) -> new Overview(row.getLong("users_total"),
        new RoleCounts(row.getLong("students"), row.getLong("instructors"), row.getLong("admins")),
        row.getLong("unassigned"), row.getLong("classes"), row.getLong("teachers"),
        row.getLong("subjects"), row.getLong("classrooms")));
  }

  /**
   * Возвращает нагрузка всех преподавателей по ФИО и идентификатору, включая нулевую.
   *
   * @return нагрузка всех преподавателей по ФИО и идентификатору, включая нулевую
   */
  public List<TeacherLoad> teacherLoad() {
    return jdbc.query("""
        SELECT t.id, t.full_name, count(l.id) AS lessons
          FROM teachers t LEFT JOIN lessons l ON l.teacher_id = t.id
         GROUP BY t.id, t.full_name
         ORDER BY t.full_name, t.id
        """, (row, index) -> new TeacherLoad(row.getLong("id"), row.getString("full_name"),
        row.getLong("lessons")));
  }

  /**
   * Возвращает занятые и доступные слоты всех кабинетов по коду и идентификатору.
   *
   * @return занятые и доступные слоты всех кабинетов по коду и идентификатору
   */
  public List<ClassroomSlots> classroomSlots() {
    return jdbc.query("""
        WITH usage AS (
          SELECT classroom_id, count(DISTINCT (weekday, lesson_slot_number)) AS occupied
            FROM lessons GROUP BY classroom_id
        ), capacity AS (
          SELECT 5 * count(*) AS total FROM lesson_slots
        )
        SELECT c.id, c.code, coalesce(u.occupied, 0) AS occupied, capacity.total
          FROM classrooms c LEFT JOIN usage u ON u.classroom_id = c.id CROSS JOIN capacity
         ORDER BY c.code, c.id
        """, (row, index) -> new ClassroomSlots(row.getLong("id"), row.getString("code"),
        row.getLong("occupied"), row.getLong("total")));
  }

  /**
   * Занятые пары дня и звонка и недельная вместимость кабинета.
   *
   * @param id кабинет
   * @param code код кабинета
   * @param occupied занятые слоты
   * @param total доступные слоты
   */
  public record ClassroomSlots(long id, String code, long occupied, long total) {}
}
