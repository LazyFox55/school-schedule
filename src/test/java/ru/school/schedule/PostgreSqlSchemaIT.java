package ru.school.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.SQLException;
import java.util.Arrays;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Проверяет миграции и ограничения в изолированном PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class PostgreSqlSchemaIT {

  @Container
  private static final PostgreSQLContainer<?> POSTGRES =
      new PostgreSQLContainer<>(System.getProperty("postgres.image"))
          .withDatabaseName("schedule_test");

  @Autowired private JdbcTemplate jdbc;
  @Autowired private Flyway flyway;
  @Autowired private MockMvc mvc;

  @DynamicPropertySource
  static void registerDatabase(DynamicPropertyRegistry properties) {
    properties.add("spring.datasource.url", POSTGRES::getJdbcUrl);
    properties.add("spring.datasource.username", POSTGRES::getUsername);
    properties.add("spring.datasource.password", POSTGRES::getPassword);
  }

  @BeforeEach
  void resetFixtures() {
    jdbc.execute(
        """
        TRUNCATE users, students, teachers, school_classes, subgroups,
            lessons, subjects, classrooms RESTART IDENTITY
        """);
  }

  @Test
  @DisplayName("Обе миграции создали девять таблиц в пустой тестовой БД")
  void migratesEmptyDatabase() {
    assertThat(Arrays.stream(flyway.info().applied()).map(info -> info.getVersion().toString()))
        .containsExactly("1", "2");
    assertThat(jdbc.queryForObject("SELECT current_database()", String.class))
        .isEqualTo("schedule_test");
    assertThat(jdbc.queryForObject("SHOW server_encoding", String.class)).isEqualTo("UTF8");
    assertThat(jdbc.queryForList(
        """
        SELECT tablename FROM pg_tables
        WHERE schemaname = 'public' AND tablename <> 'flyway_schema_history'
        """, String.class))
        .containsExactlyInAnyOrder(
            "users", "students", "teachers", "school_classes", "subgroups", "subjects",
            "classrooms", "lessons", "lesson_slots");
  }

  @Test
  @DisplayName("Загружены ровно шесть утверждённых звонков")
  void seedsAgreedLessonSlots() {
    assertThat(jdbc.queryForList(
        """
        SELECT lesson_number || ' ' || starts_at::text || ' ' || ends_at::text
        FROM lesson_slots ORDER BY lesson_number
        """, String.class))
        .containsExactly(
            "1 08:30:00 09:15:00", "2 09:25:00 10:10:00", "3 10:20:00 11:05:00",
            "4 11:15:00 12:00:00", "5 12:10:00 12:55:00", "6 13:05:00 13:50:00");
  }

  @Test
  @DisplayName("Адрес хранится в канонической форме и остаётся уникальным")
  void enforcesCanonicalUniqueEmail() {
    String hash = new BCryptPasswordEncoder().encode(UUID.randomUUID().toString());
    jdbc.update(
        "INSERT INTO users (email, password_hash, status) VALUES (?, ?, 'PENDING')",
        "student+group@example.test", hash);

    assertSqlState(
        "23505",
        () ->
            jdbc.update(
                """
                INSERT INTO users (email, password_hash, status)
                VALUES (lower(? COLLATE "C"), ?, 'PENDING')
                """,
                "Student+Group@Example.Test", hash));
    assertSqlState("23514", () -> jdbc.update(
        "INSERT INTO users (email, password_hash, status) VALUES (?, ?, 'PENDING')",
        "Student+Group@Example.Test", hash));
    assertSqlState("23514", () -> jdbc.update(
        "INSERT INTO users (email, password_hash, status) VALUES (?, ?, 'PENDING')",
        "student..name@example.test", hash));
    assertThat(jdbc.queryForObject(
        "SELECT auth_version FROM users WHERE email = ?", Long.class, "student+group@example.test"))
        .isZero();
  }

  @Test
  @DisplayName("Ученик и урок могут ссылаться только на подгруппу своего класса")
  void rejectsSubgroupFromAnotherClass() {
    long firstClass = insertId("INSERT INTO school_classes (code) VALUES (?) RETURNING id", "8А");
    long secondClass = insertId("INSERT INTO school_classes (code) VALUES (?) RETURNING id", "8Б");
    jdbc.update("INSERT INTO subgroups (class_id, number) VALUES (?, 1)", firstClass);
    jdbc.update("INSERT INTO students (full_name, class_id, subgroup_number) VALUES (?, ?, 1)",
        "Анна Белова", firstClass);
    assertSqlState("23503", () -> jdbc.update(
        "INSERT INTO students (full_name, class_id, subgroup_number) VALUES (?, ?, 1)",
        "Иван Крылов", secondClass));

    long subject = insertId("INSERT INTO subjects (name) VALUES (?) RETURNING id", "Физика");
    long teacher = insertId("INSERT INTO teachers (full_name) VALUES (?) RETURNING id", "Ирина Соколова");
    long room = insertId("INSERT INTO classrooms (code) VALUES (?) RETURNING id", "104");
    assertSqlState("23503", () -> insertLesson(1, secondClass, 1, subject, teacher, room));
    insertLesson(1, firstClass, 1, subject, teacher, room);
  }

  @Test
  @DisplayName("Внешние ключи запрещают удалять связанную запись")
  void restrictsDeletingReferencedClass() {
    long classId = insertId("INSERT INTO school_classes (code) VALUES (?) RETURNING id", "7А");
    jdbc.update("INSERT INTO students (full_name, class_id) VALUES (?, ?)", "Юлия Орлова", classId);
    assertSqlState("23503", () -> jdbc.update("DELETE FROM school_classes WHERE id = ?", classId));
    assertSqlState("23503", () -> jdbc.update(
        "INSERT INTO students (full_name, class_id) VALUES (?, ?)", "Артём Данилов", -1));
    assertThat(jdbc.queryForObject(
        "SELECT count(*) FROM school_classes WHERE id = ?", Integer.class, classId)).isEqualTo(1);
  }

  @Test
  @DisplayName("Учитель и кабинет могут участвовать только в одном уроке за слот")
  void rejectsDuplicateTeacherAndClassroomBookings() {
    long firstClass = insertId("INSERT INTO school_classes (code) VALUES (?) RETURNING id", "9А");
    long secondClass = insertId("INSERT INTO school_classes (code) VALUES (?) RETURNING id", "9Б");
    long subject = insertId("INSERT INTO subjects (name) VALUES (?) RETURNING id", "Математика");
    long firstTeacher = insertId(
        "INSERT INTO teachers (full_name) VALUES (?) RETURNING id", "Алексей Петров");
    long secondTeacher = insertId(
        "INSERT INTO teachers (full_name) VALUES (?) RETURNING id", "Вера Иванова");
    long firstRoom = insertId("INSERT INTO classrooms (code) VALUES (?) RETURNING id", "201");
    long secondRoom = insertId("INSERT INTO classrooms (code) VALUES (?) RETURNING id", "202");

    insertLesson(2, firstClass, null, subject, firstTeacher, firstRoom);
    assertSqlState(
        "23505", () -> insertLesson(2, secondClass, null, subject, firstTeacher, secondRoom));
    assertSqlState(
        "23505", () -> insertLesson(2, secondClass, null, subject, secondTeacher, firstRoom));
    insertLesson(2, secondClass, null, subject, secondTeacher, secondRoom);
    insertLesson(3, secondClass, null, subject, firstTeacher, firstRoom);
    assertThat(
        jdbc.queryForList("SELECT version FROM lessons WHERE subject_id = ?", Long.class, subject))
        .containsExactly(0L, 0L, 0L);
  }

  @Test
  @DisplayName("Контекст с PostgreSQL обслуживает технический HTTP-маршрут")
  void servesHealthWithMigratedDatabase() throws Exception {
    mvc.perform(get("/api/health"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("UP"));
  }

  private long insertId(String sql, String value) {
    return jdbc.queryForObject(sql, Long.class, value);
  }

  private void insertLesson(
      int weekday, long classId, Integer subgroup, long subject, long teacher, long room) {
    jdbc.update(
        """
        INSERT INTO lessons
            (weekday, lesson_slot_number, class_id, subgroup_number,
             subject_id, teacher_id, classroom_id)
        VALUES (?, 1, ?, ?, ?, ?, ?)
        """,
        weekday, classId, subgroup, subject, teacher, room);
  }

  private static void assertSqlState(String state, Runnable statement) {
    assertThatThrownBy(statement::run)
        .isInstanceOf(DataIntegrityViolationException.class)
        .rootCause()
        .isInstanceOfSatisfying(SQLException.class, cause ->
            assertThat(cause.getSQLState()).isEqualTo(state));
  }
}
