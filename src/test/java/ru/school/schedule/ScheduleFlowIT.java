package ru.school.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.sql.DataSource;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.orm.jpa.HibernatePropertiesCustomizer;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Проверяет контракты расписания и конкуренцию на независимых соединениях PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class ScheduleFlowIT {
  private static final String API = "/api/schedule";
  private static final String PASSWORD = UUID.randomUUID().toString();
  private static final ThreadLocal<List<String>> INSPECTED = new ThreadLocal<>();
  private static final ThreadLocal<Runnable> BEFORE_BELL_LOCK = new ThreadLocal<>();

  @Container
  private static final PostgreSQLContainer<?> DATABASE =
      new PostgreSQLContainer<>(System.getProperty("postgres.image"))
          .withDatabaseName("lesson_test")
          .withCommand("postgres", "-c", "log_error_verbosity=verbose",
              "-c", "log_min_error_statement=panic");

  @Autowired private JdbcTemplate jdbc;
  @Autowired private DataSource dataSource;
  @Autowired private PasswordEncoder bcrypt;
  @Autowired private ObjectMapper json;
  @Autowired private MockMvc mvc;

  private long a;
  private long b;
  private long teacher;
  private long otherTeacher;
  private long room;
  private long otherRoom;
  private long subject;
  private long student;
  private Session admin;
  private Session otherAdmin;

  @TestConfiguration
  static class TestSettings {
    @Bean
    @Primary
    Clock fixedClock() {
      return Clock.fixed(Instant.parse("2026-12-31T22:15:00Z"), ZoneOffset.UTC);
    }

    @Bean
    HibernatePropertiesCustomizer recordSql() {
      return properties -> properties.put("hibernate.session_factory.statement_inspector",
          (StatementInspector) sql -> {
            List<String> recorded = INSPECTED.get();
            if (recorded != null) {
              recorded.add(sql.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").strip());
            }
            Runnable action = BEFORE_BELL_LOCK.get();
            if (action != null && sql.contains("FROM lesson_slots") && sql.contains("FOR UPDATE")) {
              BEFORE_BELL_LOCK.remove();
              action.run();
            }
            return sql;
          });
    }
  }

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", DATABASE::getJdbcUrl);
    registry.add("spring.datasource.username", DATABASE::getUsername);
    registry.add("spring.datasource.password", DATABASE::getPassword);
  }

  @BeforeEach
  void setup() throws Exception {
    jdbc.execute("""
        TRUNCATE users, students, teachers, school_classes, subgroups,
            lessons, subjects, classrooms RESTART IDENTITY
        """);
    a = add("INSERT INTO school_classes(code) VALUES ('8А') RETURNING id");
    b = add("INSERT INTO school_classes(code) VALUES ('8Б') RETURNING id");
    jdbc.update("INSERT INTO subgroups(class_id, number) VALUES (?,1),(?,2)", a, a);
    teacher = add("INSERT INTO teachers(full_name) VALUES ('Ирина Лесная') RETURNING id");
    otherTeacher = add("INSERT INTO teachers(full_name) VALUES ('Анна Липова') RETURNING id");
    room = add("INSERT INTO classrooms(code) VALUES ('200') RETURNING id");
    otherRoom = add("INSERT INTO classrooms(code) VALUES ('101') RETURNING id");
    subject = add("INSERT INTO subjects(name) VALUES ('Математика') RETURNING id");
    student = add("""
        INSERT INTO students(full_name, class_id, subgroup_number)
        VALUES ('Кирилл Белов', ?, 1) RETURNING id
        """, a);
    String hash = bcrypt.encode(PASSWORD);
    jdbc.update("""
        INSERT INTO users(email, password_hash, status, role, student_id, teacher_id)
        VALUES ('admin@example.test',?,'ACTIVE','ADMIN',NULL,NULL),
            ('other@example.test',?,'ACTIVE','ADMIN',NULL,NULL),
            ('student@example.test',?,'ACTIVE','STUDENT',?,NULL),
            ('teacher@example.test',?,'ACTIVE','TEACHER',NULL,?)
        """, hash, hash, hash, student, hash, teacher);
    admin = login("admin");
    otherAdmin = login("other");
  }

  @Test
  void calendarUsesMoscowIsoWeekAndReadsEmptyWeekend() throws Exception {
    mvc.perform(admin.apply(get(API)).param("scope", "class").param("classId", "" + a))
        .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(jsonPath("$.today").value("2027-01-01"))
        .andExpect(jsonPath("$.date").value("2027-01-01"))
        .andExpect(jsonPath("$.weekStart").value("2026-12-28"))
        .andExpect(jsonPath("$.schoolTimeZone").value("Europe/Moscow"))
        .andExpect(jsonPath("$.slots.length()").value(6))
        .andExpect(jsonPath("$.slots[0].startsAt").value("08:30"))
        .andExpect(jsonPath("$.days.length()").value(5))
        .andExpect(jsonPath("$.days[4].weekday").value(5))
        .andExpect(jsonPath("$.days[4].message").value("Занятий нет"));
    for (String date : List.of("2027-01-02", "2027-01-03")) {
      day(admin, "class", "classId", a, date).andExpect(status().isOk())
          .andExpect(jsonPath("$.days.length()").value(1))
          .andExpect(jsonPath("$.days[0].date").value(date))
          .andExpect(jsonPath("$.days[0].lessons").isEmpty())
          .andExpect(jsonPath("$.days[0].message").value("Занятий нет"));
      mvc.perform(admin.apply(get(API)).param("scope", "class").param("classId", "" + a)
              .param("date", date))
          .andExpect(status().isOk()).andExpect(jsonPath("$.weekStart").value("2026-12-28"));
    }
    day(admin, "class", "classId", a, "2024-02-29").andExpect(status().isOk())
        .andExpect(jsonPath("$.days[0].weekday").value(4));
  }

  @Test
  void roleScopesFilterLessonsAndApplyTransferInSameSession() throws Exception {
    long common = create(input(1, 1, a, null, teacher, room));
    long first = create(input(1, 2, a, 1, teacher, room));
    long second = create(input(1, 2, a, 2, otherTeacher, otherRoom));
    long newClass = create(input(1, 3, b, null, teacher, room));
    Session pupil = login("student");
    Session instructor = login("teacher");
    String date = "2026-12-28";
    ResultActions own = day(pupil, "self", null, 0, date);
    own.andExpect(status().isOk()).andExpect(jsonPath("$.classId").value(nullValue()))
        .andExpect(jsonPath("$.days[0].lessons[*].id").value(contains((int) common, (int) first)))
        .andExpect(jsonPath("$.days[0].lessons[0].version").doesNotExist())
        .andExpect(jsonPath("$.days[0].lessons[0].subgroupNumber").value(nullValue()));
    assertThat(own.andReturn().getResponse().getContentAsString())
        .doesNotContain("Кирилл", "email", "password", "authVersion");
    day(instructor, "self", null, 0, date)
        .andExpect(jsonPath("$.days[0].lessons[*].id")
            .value(contains((int) common, (int) first, (int) newClass)));
    for (Session viewer : List.of(instructor, admin)) {
      day(viewer, "class", "classId", a, date)
          .andExpect(jsonPath("$.days[0].lessons[*].id")
              .value(contains((int) common, (int) first, (int) second)));
      day(viewer, "classroom", "classroomId", otherRoom, date)
          .andExpect(jsonPath("$.days[0].lessons[*].id").value(contains((int) second)));
    }

    transfer(a, null);
    day(pupil, "self", null, 0, date)
        .andExpect(jsonPath("$.days[0].lessons[*].id").value(contains((int) common)))
        .andExpect(jsonPath("$.notice.code").value("SUBGROUP_NOT_ASSIGNED"));
    day(pupil, "self", null, 0, "2027-01-02")
        .andExpect(jsonPath("$.notice.message")
            .value("Подгруппа не назначена. Обратитесь к администратору."))
        .andExpect(jsonPath("$.days[0].message").value("Занятий нет"));
    transfer(b, null);
    day(pupil, "self", null, 0, date)
        .andExpect(jsonPath("$.days[0].lessons[*].id").value(contains((int) newClass)))
        .andExpect(jsonPath("$.notice").value(nullValue()));
  }

  @Test
  void enforcesSessionRoleAndCsrfAndKeepsPdfClosed() throws Exception {
    long id = create(input(2, 1, a, null, teacher, room));
    mvc.perform(get(API).param("scope", "self")).andExpect(status().isUnauthorized());
    mvc.perform(get(API + "/options")).andExpect(status().isUnauthorized());
    mvc.perform(admin.apply(get(API + "/pdf")).param("scope", "self")).andExpect(status().isForbidden());
    mvc.perform(admin.apply(delete(API))).andExpect(status().isMethodNotAllowed())
        .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    mvc.perform(admin.apply(get(API)).param("scope", "self")).andExpect(status().isForbidden());
    Session pupil = login("student");
    Session instructor = login("teacher");
    day(pupil, "class", "classId", 900, "2026-12-29").andExpect(status().isForbidden());
    day(pupil, "classroom", "classroomId", 900, "2026-12-29").andExpect(status().isForbidden());
    for (Session viewer : List.of(pupil, instructor)) {
      mvc.perform(viewer.apply(get(API + "/" + id))).andExpect(status().isForbidden());
      mvc.perform(viewer.apply(get(API + "/options"))).andExpect(status().isForbidden());
      mvc.perform(viewer.apply(post(API))).andExpect(status().isForbidden());
      mvc.perform(viewer.apply(put(API + "/" + id))).andExpect(status().isForbidden());
      mvc.perform(viewer.apply(delete(API + "/" + id))).andExpect(status().isForbidden());
    }
    for (MockHttpServletRequestBuilder request : List.of(
        post(API), put(API + "/" + id), delete(API + "/" + id))) {
      mvc.perform(request.session(admin.session())).andExpect(status().isForbidden())
          .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
    }
    jdbc.update("UPDATE users SET auth_version=auth_version+1 WHERE email='teacher@example.test'");
    mvc.perform(instructor.apply(get(API)).param("scope", "self"))
        .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTH_REQUIRED"));
  }

  @Test
  void rejectsInvalidDatesParametersAndScopeCombinations() throws Exception {
    for (String date : List.of("2026-02-29", "2026-2-03", "0000-01-01", "10000-01-01", "")) {
      day(admin, "class", "classId", a, date).andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("INVALID_QUERY"));
    }
    for (MockHttpServletRequestBuilder request : List.of(
        get(API), get(API).param("scope", "all"),
        get(API).param("scope", "class"),
        get(API).param("scope", "class").param("classId", "-1"),
        get(API).param("scope", "class").param("classId", "a"),
        get(API).param("scope", "class").param("classId", "1", "2"),
        get(API).param("scope", "class").param("classId", "1").param("classroomId", "1"),
        get(API).param("scope", "class").param("classId", "1").param("period", "month"))) {
      mvc.perform(admin.apply(request)).andExpect(status().isBadRequest());
    }
    mvc.perform(login("student").apply(get(API)).param("scope", "self").param("studentId", "2"))
        .andExpect(status().isBadRequest());
    day(admin, "classroom", "classroomId", 999, "2026-12-28").andExpect(status().isNotFound());
    day(admin, "class", "classId", 999, "2026-12-28").andExpect(status().isNotFound());
  }

  @Test
  void createsDetailsMovesAndDeletesWithExplicitVersions() throws Exception {
    long id = create(input(1, 1, a, null, teacher, room));
    mvc.perform(admin.apply(get(API + "/" + id))).andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value(0)).andExpect(jsonPath("$.lesson").doesNotExist())
        .andExpect(jsonPath("$.teacherName").value("Ирина Лесная"))
        .andExpect(jsonPath("$.subgroupNumber").value(nullValue()));
    ObjectNode move = input(3, 5, a, 2, otherTeacher, otherRoom).put("expectedVersion", 0);
    List<String> sql = new ArrayList<>();
    INSPECTED.set(sql);
    try {
      change(admin, put(API + "/" + id), move).andExpect(status().isOk())
          .andExpect(jsonPath("$.version").value(1))
          .andExpect(jsonPath("$.lessonNumber").value(5))
          .andExpect(jsonPath("$.weekday").value(3));
    } finally {
      INSPECTED.remove();
    }
    assertThat(sql.stream().filter(s -> s.contains("for update")
            || s.contains(" as \"lessonnumber\"") && s.contains("l.weekday =")
            || s.startsWith("update lessons")).toList())
        .hasSize(5).satisfiesExactly(
            line -> assertThat(line).contains("from lessons where id = ? for update")
                .doesNotContain(" join "),
            line -> assertThat(line).contains("from lesson_slots where lesson_number = ? for update"),
            line -> assertThat(line).contains("from lesson_slots where lesson_number = ? for update"),
            line -> assertThat(line).contains("from lessons l where l.weekday = ?")
                .doesNotContain("for update"),
            line -> assertThat(line).startsWith("update lessons"));
    change(admin, put(API + "/" + id), move).andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("LESSON_CHANGED"));
    move.put("expectedVersion", 1);
    change(admin, put(API + "/" + id), move).andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value(1));
    change(admin, delete(API + "/" + id).param("expectedVersion", "0"), null)
        .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LESSON_CHANGED"));
    change(admin, delete(API + "/" + id).param("expectedVersion", "-1"), null)
        .andExpect(status().isBadRequest());
    change(admin, delete(API + "/" + id).param("expectedVersion", "1"), null)
        .andExpect(status().isNoContent());
    change(admin, put(API + "/" + id), move).andExpect(status().isNotFound());
    change(admin, delete(API + "/" + id).param("expectedVersion", "1"), null)
        .andExpect(status().isNotFound());
    mvc.perform(admin.apply(get(API + "/" + id))).andExpect(status().isNotFound());
    assertThat(count()).isZero();
  }

  @Test
  void lessonInputRejectsWrongTypesMissingAndInvalidValues() throws Exception {
    for (String field : List.of("weekday", "lessonNumber", "classId", "subgroupNumber",
        "subjectId", "teacherId", "classroomId")) {
      ObjectNode absent = input(1, 1, a, null, teacher, room);
      absent.remove(field);
      change(admin, post(API), absent).andExpect(status().isBadRequest());
      change(admin, post(API), input(1, 1, a, null, teacher, room).put(field, "1"))
          .andExpect(status().isBadRequest());
    }
    for (ObjectNode invalid : List.of(
        input(6, 1, a, null, teacher, room), input(1, 7, a, null, teacher, room),
        input(1, 1, 0, null, teacher, room), input(1, 1, a, 3, teacher, room),
        input(1, 1, a, null, 0, room), input(1, 1, a, null, teacher, -1),
        input(1, 1, a, null, teacher, room).put("subjectId", 0),
        input(1, 1, a, null, teacher, room).put("lessonNumber", 1.5),
        input(1, 1, a, null, teacher, room).put("startsAt", "08:30"))) {
      change(admin, post(API), invalid).andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }
    for (ObjectNode missingRef : List.of(
        input(1, 1, 900, null, teacher, room), input(1, 1, b, 1, teacher, room),
        input(1, 1, a, null, 900, room), input(1, 1, a, null, teacher, 900),
        input(1, 1, a, null, teacher, room).put("subjectId", 900))) {
      change(admin, post(API), missingRef).andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("INVALID_REFERENCE"));
    }
    change(admin, put(API + "/1"), input(1, 1, a, null, teacher, room))
        .andExpect(status().isBadRequest());
    change(admin, put(API + "/1"), input(1, 1, a, null, teacher, room).put("expectedVersion", -1))
        .andExpect(status().isBadRequest());
    assertThat(count()).isZero();
  }

  @Test
  void explainsEachConflictAndAllowsDifferentSubgroupsDaysAndSlots() throws Exception {
    long first = create(input(1, 1, a, 1, teacher, room));
    assertConflict(input(1, 1, b, null, teacher, otherRoom), "TEACHER_BUSY");
    assertConflict(input(1, 1, b, null, otherTeacher, room), "CLASSROOM_BUSY");
    assertConflict(input(1, 1, a, null, otherTeacher, otherRoom), "CLASS_BUSY");
    assertConflict(input(1, 1, a, 1, otherTeacher, otherRoom), "SUBGROUP_BUSY");
    assertConflict(input(1, 1, a, 1, teacher, room),
        "TEACHER_BUSY", "CLASSROOM_BUSY", "SUBGROUP_BUSY");
    create(input(1, 1, a, 2, otherTeacher, otherRoom));
    assertConflict(input(1, 1, a, null, teacher, room),
        "TEACHER_BUSY", "CLASSROOM_BUSY", "CLASS_BUSY");
    create(input(2, 1, a, null, teacher, room));
    create(input(1, 2, a, null, teacher, room));
    change(admin, put(API + "/" + first),
        input(1, 1, a, 1, teacher, room).put("expectedVersion", 0))
        .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(0));
    change(admin, put(API + "/" + first),
        input(2, 1, a, 1, teacher, room).put("expectedVersion", 0))
        .andExpect(status().isConflict());
    assertThat(jdbc.queryForObject("SELECT weekday FROM lessons WHERE id=?", Integer.class, first))
        .isEqualTo(1);
    assertThat(count()).isEqualTo(4);
  }

  @Test
  void optionsAreSortedReadOnlyAndRecheckedOnSave() throws Exception {
    options(a, null, teacher, null).andExpect(status().isOk())
        .andExpect(jsonPath("$.options.length()").value(60))
        .andExpect(jsonPath("$.options[0].classroomCode").value("101"))
        .andExpect(jsonPath("$.options[1].classroomCode").value("200"))
        .andExpect(jsonPath("$.options[2].lessonNumber").value(2))
        .andExpect(jsonPath("$.options[59].weekday").value(5))
        .andExpect(jsonPath("$.message").value(nullValue()));
    assertThat(count()).isZero();
    long id = create(input(1, 1, a, 1, teacher, room));
    options(a, null, otherTeacher, null).andExpect(jsonPath("$.options.length()").value(58));
    options(a, 1, otherTeacher, null).andExpect(jsonPath("$.options.length()").value(58));
    options(a, 2, otherTeacher, null).andExpect(jsonPath("$.options.length()").value(59))
        .andExpect(jsonPath("$.options[0].classroomId").value(otherRoom));
    options(b, null, otherTeacher, null).andExpect(jsonPath("$.options.length()").value(59));
    options(b, null, teacher, null).andExpect(jsonPath("$.options.length()").value(58));
    options(a, 1, teacher, id).andExpect(jsonPath("$.options.length()").value(60));
    options(a, 1, teacher, 999L).andExpect(status().isNotFound());
    options(a, (Integer) null, 0, null).andExpect(status().isBadRequest());
    options(a, 3, teacher, null).andExpect(status().isBadRequest());
    options(b, 1, teacher, null).andExpect(jsonPath("$.code").value("INVALID_REFERENCE"));
    assertConflict(input(1, 1, a, null, teacher, room),
        "TEACHER_BUSY", "CLASSROOM_BUSY", "CLASS_BUSY");
    for (int day = 1; day <= 5; day++) {
      for (int bell = 1; bell <= 6; bell++) {
        if (day != 1 || bell != 1) {
          insert(day, bell, a, null, teacher, room);
        }
      }
    }
    options(a, null, teacher, null).andExpect(jsonPath("$.options").isEmpty())
        .andExpect(jsonPath("$.message").value("Свободных вариантов нет"));
    assertThat(count()).isEqualTo(30);
  }

  @ParameterizedTest
  @ValueSource(strings = {"class", "teacher", "classroom", "parallel"})
  void concurrentCreatesReadCommittedStateAfterBellLock(String resource) throws Exception {
    boolean parallel = resource.equals("parallel");
    ObjectNode first = input(1, 2, a, parallel ? 1 : null, teacher, room);
    ObjectNode second = input(1, 2, switch (resource) {
      case "class", "parallel" -> a;
      default -> b;
    }, parallel ? 2 : null, resource.equals("teacher") ? teacher : otherTeacher,
        resource.equals("classroom") ? room : otherRoom);
    try (Connection blocker = gate("SELECT * FROM lesson_slots WHERE lesson_number=2 FOR UPDATE");
        var workers = Executors.newFixedThreadPool(2)) {
      Future<Integer> one = workers.submit(() -> mutate(admin, post(API), first));
      Future<Integer> two = workers.submit(() -> mutate(otherAdmin, post(API), second));
      waitForBlocked("from lesson_slots where lesson_number", 2);
      blocker.commit();
      if (parallel) {
        assertThat(List.of(result(one), result(two))).containsExactly(201, 201);
        assertThat(count()).isEqualTo(2);
      } else {
        assertThat(List.of(result(one), result(two))).containsExactlyInAnyOrder(201, 409);
        assertThat(count()).isEqualTo(1);
      }
    }
  }

  @Test
  void editsToSameVersionResolveToOneUpdate() throws Exception {
    long id = insert(1, 1, a, null, teacher, room);
    ObjectNode one = input(1, 2, a, null, teacher, room).put("expectedVersion", 0);
    ObjectNode two = input(1, 3, a, null, teacher, room).put("expectedVersion", 0);
    try (Connection blocker = gate("SELECT * FROM lessons WHERE id=? FOR UPDATE", id);
        var workers = Executors.newFixedThreadPool(2)) {
      Future<Integer> left = workers.submit(() -> mutate(admin, put(API + "/" + id), one));
      Future<Integer> right = workers.submit(() -> mutate(otherAdmin, put(API + "/" + id), two));
      waitForBlocked("from lessons where id", 2);
      blocker.commit();
      assertThat(List.of(result(left), result(right))).containsExactlyInAnyOrder(200, 409);
      assertThat(version(id)).isEqualTo(1);
      assertThat(count()).isEqualTo(1);
    }
  }

  @Test
  void simultaneousEditAndDeleteNeverApplyBothVersions() throws Exception {
    long id = insert(1, 1, a, null, teacher, room);
    ObjectNode move = input(1, 2, a, null, teacher, room).put("expectedVersion", 0);
    try (Connection blocker = gate("SELECT * FROM lessons WHERE id=? FOR UPDATE", id);
        var workers = Executors.newFixedThreadPool(2)) {
      Future<Integer> edit = workers.submit(() -> mutate(admin, put(API + "/" + id), move));
      Future<Integer> remove = workers.submit(() -> mutate(otherAdmin,
          delete(API + "/" + id).param("expectedVersion", "0"), null));
      waitForBlocked("from lessons where id", 2);
      blocker.commit();
      if (result(remove) == 204) {
        assertThat(result(edit)).isEqualTo(404);
        assertThat(count()).isZero();
      } else {
        assertThat(result(remove)).isEqualTo(409);
        assertThat(result(edit)).isEqualTo(200);
        assertThat(version(id)).isEqualTo(1);
      }
    }
  }

  @Test
  void reversedMovesAcquireBellRowsInOneOrder() throws Exception {
    long left = insert(1, 1, a, null, teacher, room);
    long right = insert(1, 2, b, null, otherTeacher, otherRoom);
    try (Connection blocker = gate("SELECT * FROM lesson_slots WHERE lesson_number=1 FOR UPDATE");
        var workers = Executors.newFixedThreadPool(2)) {
      Future<Integer> forward = workers.submit(() -> mutate(admin, put(API + "/" + left),
          input(1, 2, a, null, teacher, room).put("expectedVersion", 0)));
      Future<Integer> back = workers.submit(() -> mutate(otherAdmin, put(API + "/" + right),
          input(1, 1, b, null, otherTeacher, otherRoom).put("expectedVersion", 0)));
      waitForBlocked("from lesson_slots where lesson_number", 2);
      // Оба потока ожидают первый звонок, второй остаётся доступен независимому соединению.
      try (Connection ignored = gate("""
          SELECT * FROM lesson_slots WHERE lesson_number=2 FOR UPDATE NOWAIT
          """)) {
        assertThat(ignored.getAutoCommit()).isFalse();
      }
      blocker.commit();
      assertThat(List.of(result(forward), result(back))).containsExactly(200, 200);
      assertThat(version(left)).isEqualTo(1);
      assertThat(version(right)).isEqualTo(1);
      assertThat(jdbc.queryForList("SELECT lesson_slot_number FROM lessons ORDER BY id",
          Integer.class)).containsExactly(2, 1);
    }
  }

  @Test
  void waitingCreateCanUseSlotFreedByAnIndependentTransaction() throws Exception {
    long id = insert(1, 1, a, null, teacher, room);
    try (Connection blocker = gate("SELECT * FROM lesson_slots WHERE lesson_number=1 FOR UPDATE");
        var workers = Executors.newSingleThreadExecutor()) {
      try (PreparedStatement remove = blocker.prepareStatement("DELETE FROM lessons WHERE id=?")) {
        remove.setLong(1, id);
        remove.executeUpdate();
      }
      Future<Integer> create = workers.submit(() -> mutate(admin, post(API),
          input(1, 1, a, null, teacher, room)));
      waitForBlocked("from lesson_slots where lesson_number", 1);
      blocker.commit();
      assertThat(result(create)).isEqualTo(201);
      assertThat(count()).isEqualTo(1);
      assertThat(jdbc.queryForObject("SELECT id FROM lessons", Long.class)).isNotEqualTo(id);
    }
  }

  @Test
  void concurrentDirectoryRemovalMapsForeignKeyFailureAndRollsBack() throws Exception {
    try (Connection blocker = gate("DELETE FROM subjects WHERE id=?", subject);
        var workers = Executors.newSingleThreadExecutor()) {
      Future<JsonNode> create = workers.submit(() -> tree(change(admin, post(API),
          input(1, 1, a, null, teacher, room)).andExpect(status().isConflict())));
      waitForBlocked("insert into lessons", 1);
      blocker.commit();
      assertThat(create.get(8, TimeUnit.SECONDS).path("code").asText()).isEqualTo("REFERENCE_CHANGED");
      assertThat(count()).isZero();
      assertThat(jdbc.queryForObject("SELECT count(*) FROM subjects", Integer.class)).isZero();
    }
  }

  @Test
  void subgroupDisableWaitsForReferenceAndRollsBackThePair() throws Exception {
    try (Connection blocker = gate("SELECT id FROM school_classes WHERE id=? FOR NO KEY UPDATE", a);
        var workers = Executors.newSingleThreadExecutor()) {
      Future<JsonNode> disable = workers.submit(() -> tree(change(otherAdmin,
          put("/api/subgroups/" + a), json.createObjectNode().put("enabled", false))
          .andExpect(status().isConflict())));
      waitForBlocked("from school_classes", 1);
      create(input(1, 1, a, 2, teacher, room));
      blocker.commit();
      assertThat(disable.get(8, TimeUnit.SECONDS).path("code").asText()).isEqualTo("IN_USE");
      assertThat(jdbc.queryForList("SELECT number FROM subgroups ORDER BY number", Integer.class))
          .containsExactly(1, 2);
      assertThat(count()).isEqualTo(1);
    }
  }

  @Test
  void rejectsLockTimeoutWithRetryLaterAndNoWrite() throws Exception {
    try (Connection blocker = gate("SELECT * FROM lesson_slots WHERE lesson_number=1 FOR UPDATE");
        var workers = Executors.newSingleThreadExecutor()) {
      Future<JsonNode> blocked = workers.submit(() -> tree(change(admin,
          post(API), input(1, 1, a, null, teacher, room)).andExpect(status().isServiceUnavailable())));
      waitForBlocked("from lesson_slots where lesson_number", 1);
      assertThat(blocked.get(9, TimeUnit.SECONDS).path("code").asText()).isEqualTo("RETRY_LATER");
      blocker.rollback();
      assertThat(count()).isZero();
    }
  }

  @Test
  void postgresDeadlockReturnsRetryLaterAndRollsBackTheWholeRequest() throws Exception {
    long id = insert(1, 1, a, null, teacher, room);
    String original = jdbc.queryForObject("SELECT name FROM subjects WHERE id=?", String.class,
        subject);
    ObjectNode move = input(1, 2, a, null, teacher, room).put("expectedVersion", 0);
    AtomicBoolean tentativeWrite = new AtomicBoolean();
    try (Connection blocker = gate("SELECT * FROM lesson_slots WHERE lesson_number=1 FOR UPDATE");
        var workers = Executors.newSingleThreadExecutor()) {
      try (var settings = blocker.createStatement()) {
        settings.execute("SET LOCAL deadlock_timeout = '4s'");
        settings.execute("SET LOCAL lock_timeout = '6s'");
      }
      Future<JsonNode> operation = workers.submit(() -> {
        BEFORE_BELL_LOCK.set(() -> tentativeWrite.set(jdbc.update(
            "UPDATE subjects SET name='Временная запись проверки отката' WHERE id=?", subject) == 1));
        try {
          return tree(change(admin, put(API + "/" + id), move)
              .andExpect(status().isServiceUnavailable()));
        } finally {
          BEFORE_BELL_LOCK.remove();
        }
      });
      waitForBlocked("from lesson_slots where lesson_number", 1);
      assertThat(tentativeWrite).isTrue();
      // Тестовая транзакция берёт звонок раньше урока. Рабочий PUT сохраняет обычный порядок.
      try (PreparedStatement requested = blocker.prepareStatement(
          "SELECT id FROM lessons WHERE id=? FOR UPDATE")) {
        requested.setLong(1, id);
        requested.setQueryTimeout(7);
        requested.execute();
      }
      blocker.rollback();
      assertThat(operation.get(8, TimeUnit.SECONDS).path("code").asText()).isEqualTo("RETRY_LATER");
      assertThat(DATABASE.getLogs()).contains("40P01", "deadlock detected");
    }
    assertThat(version(id)).isZero();
    assertThat(count()).isEqualTo(1);
    assertThat(jdbc.queryForObject("SELECT name FROM subjects WHERE id=?", String.class, subject))
        .isEqualTo(original);
    assertThat(jdbc.queryForObject("SELECT lesson_slot_number FROM lessons WHERE id=?",
        Integer.class, id)).isEqualTo(1);
    change(admin, put(API + "/" + id), move).andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value(1));
  }

  private void transfer(long classId, Integer number) throws Exception {
    ObjectNode input = json.createObjectNode().put("classId", classId)
        .put("fullName", "Кирилл Белов").put("subgroupNumber", number);
    change(admin, put("/api/students/" + student), input).andExpect(status().isOk());
  }

  private ResultActions day(Session s, String scope, String key, long id, String date)
      throws Exception {
    MockHttpServletRequestBuilder request = get(API).param("scope", scope)
        .param("period", "day").param("date", date);
    if (key != null) {
      request.param(key, "" + id);
    }
    return mvc.perform(s.apply(request));
  }

  private ResultActions options(long classId, Integer subgroup, long teacherId, Long exclude)
      throws Exception {
    MockHttpServletRequestBuilder request = get(API + "/options")
        .param("classId", "" + classId).param("subjectId", "" + subject)
        .param("teacherId", "" + teacherId);
    if (subgroup != null) {
      request.param("subgroupNumber", "" + subgroup);
    }
    if (exclude != null) {
      request.param("excludeLessonId", "" + exclude);
    }
    return mvc.perform(admin.apply(request));
  }

  private void assertConflict(ObjectNode input, String... reasons) throws Exception {
    change(admin, post(API), input).andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("SCHEDULE_CONFLICT"))
        .andExpect(jsonPath("$.type").value("urn:javakr:problem:schedule-conflict"))
        .andExpect(jsonPath("$.conflicts[*].code").value(contains(reasons)));
  }

  private long create(ObjectNode input) throws Exception {
    ResultActions result = change(admin, post(API), input).andExpect(status().isCreated())
        .andExpect(jsonPath("$.version").value(0));
    long id = tree(result).path("id").asLong();
    result.andExpect(header().string("Location", API + "/" + id));
    return id;
  }

  private long insert(int weekday, int bell, long classId, Integer subgroup, long teacherId,
      long roomId) {
    return add("""
        INSERT INTO lessons(weekday,lesson_slot_number,class_id,subgroup_number,subject_id,
            teacher_id,classroom_id)
        VALUES (?,?,?,?,?,?,?) RETURNING id
        """, weekday, bell, classId, subgroup, subject, teacherId, roomId);
  }

  private ObjectNode input(int day, int bell, long classId, Integer subgroup, long teacherId,
      long roomId) {
    return json.createObjectNode().put("weekday", day).put("lessonNumber", bell)
        .put("classId", classId).put("subgroupNumber", subgroup).put("subjectId", subject)
        .put("teacherId", teacherId).put("classroomId", roomId);
  }

  private ResultActions change(Session s, MockHttpServletRequestBuilder request, JsonNode body)
      throws Exception {
    if (body != null) {
      request.contentType(MediaType.APPLICATION_JSON).content(body.toString());
    }
    return mvc.perform(s.apply(request));
  }

  private int mutate(Session s, MockHttpServletRequestBuilder request, JsonNode body)
      throws Exception {
    return change(s, request, body).andReturn().getResponse().getStatus();
  }

  private Session login(String alias) throws Exception {
    var start = mvc.perform(get("/api/auth/csrf")).andExpect(status().isOk()).andReturn();
    JsonNode csrf = json.readTree(start.getResponse().getContentAsString());
    var result = mvc.perform(post("/api/auth/login")
            .session((MockHttpSession) start.getRequest().getSession(false))
            .header(csrf.path("headerName").asText(), csrf.path("token").asText())
            .contentType(MediaType.APPLICATION_JSON)
            .content(json.createObjectNode().put("email", alias + "@example.test")
                .put("password", PASSWORD).toString()))
        .andExpect(status().isNoContent()).andReturn();
    MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
    JsonNode active = tree(mvc.perform(get("/api/auth/csrf").session(session)));
    return new Session(session, active.path("headerName").asText(), active.path("token").asText());
  }

  private Connection gate(String sql, Object... parameters) throws Exception {
    Connection connection = dataSource.getConnection();
    try {
      connection.setAutoCommit(false);
      try (PreparedStatement statement = connection.prepareStatement(sql)) {
        for (int index = 0; index < parameters.length; index++) {
          statement.setObject(index + 1, parameters[index]);
        }
        statement.execute();
      }
      return connection;
    } catch (Exception failure) {
      connection.close();
      throw failure;
    }
  }

  private void waitForBlocked(String query, int count) throws InterruptedException {
    for (int attempt = 0; attempt < 120; attempt++) {
      int waiting = jdbc.queryForObject("""
          SELECT count(*) FROM pg_stat_activity
          WHERE datname=current_database() AND state='active' AND wait_event_type='Lock'
            AND lower(query) LIKE ?
          """, Integer.class, "%" + query + "%");
      if (waiting >= count) {
        return;
      }
      Thread.sleep(25);
    }
    throw new AssertionError("Не обнаружены ожидающие запросы: " + query);
  }

  private int result(Future<Integer> response) throws Exception {
    return response.get(8, TimeUnit.SECONDS);
  }

  private int count() {
    return jdbc.queryForObject("SELECT count(*) FROM lessons", Integer.class);
  }

  private long version(long id) {
    return jdbc.queryForObject("SELECT version FROM lessons WHERE id=?", Long.class, id);
  }

  private long add(String sql, Object... args) {
    return jdbc.queryForObject(sql, Long.class, args);
  }

  private JsonNode tree(ResultActions response) throws Exception {
    return json.readTree(response.andReturn().getResponse().getContentAsString());
  }

  private record Session(MockHttpSession session, String header, String token) {
    MockHttpServletRequestBuilder apply(MockHttpServletRequestBuilder request) {
      return request.session(session).header(header, token);
    }
  }
}
