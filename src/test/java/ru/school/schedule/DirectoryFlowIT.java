package ru.school.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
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

/** Проверяет справочники, их права и транзакционные ограничения PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class DirectoryFlowIT {
  @Container
  private static final PostgreSQLContainer<?> DATABASE =
      new PostgreSQLContainer<>(System.getProperty("postgres.image"))
          .withDatabaseName("directories_test");
  private static final String PASSWORD = UUID.randomUUID().toString();

  @Autowired private JdbcTemplate jdbc;
  @Autowired private DataSource dataSource;
  @Autowired private PasswordEncoder bcrypt;
  @Autowired private ObjectMapper json;
  @Autowired private MockMvc mvc;
  private long classId;
  private long teacherId;
  private long studentId;
  private long roomId;
  private long subjectId;
  private Token admin;

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", DATABASE::getJdbcUrl);
    registry.add("spring.datasource.username", DATABASE::getUsername);
    registry.add("spring.datasource.password", DATABASE::getPassword);
  }

  @BeforeEach
  void prepareDatabase() throws Exception {
    jdbc.execute("""
        TRUNCATE users, students, teachers, school_classes, subgroups,
            lessons, subjects, classrooms RESTART IDENTITY
        """);
    String hash = bcrypt.encode(PASSWORD);
    classId = add("INSERT INTO school_classes(code) VALUES ('8А') RETURNING id");
    teacherId = add("INSERT INTO teachers(full_name) VALUES ('Ирина Орлова') RETURNING id");
    studentId = add(
        "INSERT INTO students(full_name, class_id) VALUES ('Анна Белова', ?) RETURNING id", classId);
    roomId = add("INSERT INTO classrooms(code) VALUES ('101') RETURNING id");
    subjectId = add("INSERT INTO subjects(name) VALUES ('Литература') RETURNING id");
    jdbc.update("""
        INSERT INTO users(email,password_hash,status,role,student_id,teacher_id)
        VALUES ('admin@example.test',?,'ACTIVE','ADMIN',NULL,NULL),
            ('student@example.test',?,'ACTIVE','STUDENT',?,NULL),
            ('teacher@example.test',?,'ACTIVE','TEACHER',NULL,?)
        """, hash, hash, studentId, hash, teacherId);
    admin = login("admin@example.test");
  }

  @ParameterizedTest
  @ValueSource(strings = {"students", "teachers", "classes", "subjects", "classrooms"})
  void fullCrudOfEachDirectory(String directory) throws Exception {
    String base = "/api/" + directory;
    String key = switch (directory) {
      case "students", "teachers" -> "fullName";
      case "subjects" -> "name";
      default -> "code";
    };
    String exact = key.equals("code") ? "11Б" : "Алина Ветрова";
    String next = key.equals("code") ? "10А" : "Дарья Ветрова";
    var result = mutate(post(base), input(directory, key, " " + exact + " "))
        .andExpect(status().isCreated()).andExpect(jsonPath("$." + key).value(exact))
        .andReturn();
    long id = json.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    assertThat(result.getResponse().getHeader("Location")).isEqualTo(base + "/" + id);
    mvc.perform(admin.apply(get(base + "/" + id))).andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(id));
    mvc.perform(admin.apply(get(base)).param("q", exact))
        .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(id));
    mutate(put(base + "/" + id), input(directory, key, next))
        .andExpect(status().isOk()).andExpect(jsonPath("$." + key).value(next));
    mvc.perform(admin.apply(delete(base + "/" + id))).andExpect(status().isNoContent());
    mvc.perform(admin.apply(get(base + "/" + id))).andExpect(status().isNotFound());
    mvc.perform(admin.apply(delete(base + "/" + id))).andExpect(status().isNotFound());
  }

  @Test
  void validatesLengthsNormalizesCodesAndDetectsDuplicates() throws Exception {
    mutate(post("/api/teachers"), Map.of("fullName", "Я".repeat(160)))
        .andExpect(status().isCreated());
    mutate(post("/api/teachers"), Map.of("fullName", "Я".repeat(161)))
        .andExpect(status().isBadRequest());
    mutate(post("/api/teachers"), Map.of("fullName", "  ")).andExpect(status().isBadRequest());
    mutate(post("/api/teachers"), Map.of("fullName", "Ирина Орлова"))
        .andExpect(status().isCreated());
    mutate(post("/api/students"), input("students", "fullName", "Анна Белова"))
        .andExpect(status().isCreated());
    mutate(post("/api/subjects"), Map.of("name", "я".repeat(100)))
        .andExpect(status().isCreated());
    mutate(post("/api/subjects"), Map.of("name", "я".repeat(101)))
        .andExpect(status().isBadRequest());
    mutate(post("/api/subjects"), Map.of("name", "литература")).andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("DUPLICATE_VALUE"));
    mutate(post("/api/classes"), Map.of("code", "8а")).andExpect(status().isConflict());
    mutate(post("/api/classrooms"), Map.of("code", "а".repeat(12)))
        .andExpect(status().isCreated()).andExpect(jsonPath("$.code").value("А".repeat(12)));
    mutate(post("/api/classrooms"), Map.of("code", "а".repeat(13)))
        .andExpect(status().isBadRequest());
    mutate(post("/api/classrooms"), Map.of("code", "101")).andExpect(status().isConflict());
  }

  @Test
  void rejectsUnknownFieldsAndWrongJsonTypesWithoutCoercion() throws Exception {
    for (String body : List.of(
        "{\"fullName\":11}", "{\"fullName\":true}", "{\"fullName\":null}", "{}",
        "{\"fullName\":\"Имя\",\"age\":12}")) {
      mutateRaw(post("/api/teachers"), body).andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }
    for (String body : List.of(
        "{\"fullName\":\"Имя\",\"classId\":\"1\",\"subgroupNumber\":null}",
        "{\"fullName\":\"Имя\",\"classId\":1.1,\"subgroupNumber\":null}",
        "{\"fullName\":\"Имя\",\"classId\":1,\"subgroupNumber\":\"1\"}",
        "{\"fullName\":\"Имя\",\"classId\":1}",
        "{\"fullName\":\"Имя\",\"classId\":0,\"subgroupNumber\":null}")) {
      mutateRaw(post("/api/students"), body).andExpect(status().isBadRequest());
    }
    mutateRaw(put("/api/subgroups/" + classId), "{\"enabled\":\"true\"}")
        .andExpect(status().isBadRequest());
    mutateRaw(put("/api/subgroups/" + classId), "{\"enabled\":null}")
        .andExpect(status().isBadRequest());
    var anonymous = csrf(null);
    mvc.perform(anonymous.apply(post("/api/auth/login")).contentType(MediaType.APPLICATION_JSON)
            .content("{\"email\":123,\"password\":true}"))
        .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
  }

  @Test
  void searchesCyrillicLiterallyAndValidatesPagingAndSort() throws Exception {
    long one = add("INSERT INTO teachers(full_name) VALUES ('Семёнов %_!') RETURNING id");
    long two = add("INSERT INTO teachers(full_name) VALUES ('Семёнов %_!') RETURNING id");
    add("INSERT INTO teachers(full_name) VALUES ('Семёнов абв') RETURNING id");
    for (String search : List.of("СЕМЁНОВ %", "_!", "%_!")) {
      mvc.perform(admin.apply(get("/api/teachers")).param("q", search).param("size", "1")
              .param("page", "1").param("sort", "fullName,desc"))
          .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2))
          .andExpect(jsonPath("$.items[0].id").value(two));
    }
    mvc.perform(admin.apply(get("/api/teachers")).param("q", "%_!").param("sort", "id,asc"))
        .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(one));
    for (String[] invalid : List.of(
        new String[] {"page", "-1"}, new String[] {"page", "10001"},
        new String[] {"size", "0"}, new String[] {"size", "101"},
        new String[] {"sort", "fullName,wrong"}, new String[] {"sort", "unknown,asc"},
        new String[] {"q", "я".repeat(101)})) {
      mvc.perform(admin.apply(get("/api/teachers")).param(invalid[0], invalid[1]))
          .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_QUERY"));
    }
    mvc.perform(admin.apply(get("/api/teachers")).param("page", "10000").param("size", "100"))
        .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
  }

  @Test
  void studentFiltersAndEveryDeclaredSortFieldWork() throws Exception {
    setSubgroups(classId, true).andExpect(status().isOk());
    add("INSERT INTO students(full_name,class_id,subgroup_number) VALUES ('Белова Алла',?,1) RETURNING id",
        classId);
    for (String field : List.of("fullName", "classId", "subgroupNumber", "id")) {
      mvc.perform(admin.apply(get("/api/students")).param("q", "БЕЛОВА")
              .param("classId", Long.toString(classId)).param("subgroupNumber", "1")
              .param("sort", field + ",desc"))
          .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
          .andExpect(jsonPath("$.items[0].subgroupNumber").value(1));
    }
    mvc.perform(admin.apply(get("/api/students")).param("classId", Long.toString(classId))
            .param("subgroupNumber", "NONE"))
        .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].id").value(studentId));
    mvc.perform(admin.apply(get("/api/students")).param("classId", "999999"))
        .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
    mvc.perform(admin.apply(get("/api/students")).param("subgroupNumber", "1"))
        .andExpect(status().isBadRequest());
    mvc.perform(admin.apply(get("/api/students")).param("classId", "1").param("subgroupNumber", "3"))
        .andExpect(status().isBadRequest());
    for (var entry : Map.of("classes", "code", "classrooms", "code", "subjects", "name").entrySet()) {
      for (String field : List.of(entry.getValue(), "id")) {
        mvc.perform(admin.apply(get("/api/" + entry.getKey())).param("sort", field + ",desc"))
            .andExpect(status().isOk());
      }
    }
  }

  @Test
  void pairRollbackAndTransferKeepStudentAccountAndRefreshItsProfile() throws Exception {
    setSubgroups(classId, true).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(2));
    setSubgroups(classId, true).andExpect(status().isOk()).andExpect(jsonPath("$.items[1].number").value(2));
    var student = login("student@example.test");
    mutate(put("/api/students/" + studentId),
        Map.of("fullName", "Анна Белова", "classId", classId, "subgroupNumber", 2))
        .andExpect(status().isOk());
    setSubgroups(classId, false).andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("IN_USE"));
    mvc.perform(admin.apply(get("/api/subgroups")).param("classId", Long.toString(classId)))
        .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(2));
    long target = add("INSERT INTO school_classes(code) VALUES ('9Б') RETURNING id");
    mutate(put("/api/students/" + studentId),
        Map.of("fullName", "Анна Белова", "classId", target, "subgroupNumber", 2))
        .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REFERENCE"));
    var transfer = json.createObjectNode().put("fullName", "Анна Белова").put("classId", target)
        .putNull("subgroupNumber");
    mutate(put("/api/students/" + studentId), transfer).andExpect(status().isOk());
    mvc.perform(student.apply(get("/api/profile"))).andExpect(status().isOk())
        .andExpect(jsonPath("$.student.classCode").value("9Б"))
        .andExpect(jsonPath("$.student.subgroupNumber").isEmpty());
    setSubgroups(classId, false).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false));
    setSubgroups(classId, false).andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
  }

  @Test
  void deniesDeletesOfEveryLinkedTypeAndOfReferencedSubgroup() throws Exception {
    setSubgroups(classId, true).andExpect(status().isOk());
    jdbc.update("""
        INSERT INTO lessons(weekday,lesson_slot_number,class_id,subgroup_number,
            subject_id,teacher_id,classroom_id)
        VALUES (1,1,?,2,?,?,?)
        """, classId, subjectId, teacherId, roomId);
    Map<String, Long> references = Map.of("classes", classId, "subjects", subjectId,
        "classrooms", roomId, "students", studentId, "teachers", teacherId);
    for (var entry : references.entrySet()) {
      mvc.perform(admin.apply(delete("/api/" + entry.getKey() + "/" + entry.getValue())))
          .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("IN_USE"));
    }
    setSubgroups(classId, false).andExpect(status().isConflict());
    assertThat(jdbc.queryForObject("SELECT count(*) FROM subgroups", Long.class)).isEqualTo(2);
  }

  @Test
  void scopeRejectsAnonymousStudentsTeacherWritesAndRevokedSessions() throws Exception {
    Token student = login("student@example.test");
    Token teacher = login("teacher@example.test");
    for (String name : List.of("students", "teachers", "subjects", "classes", "classrooms")) {
      String route = "/api/" + name;
      mvc.perform(get(route)).andExpect(status().isUnauthorized());
      mvc.perform(student.apply(get(route))).andExpect(status().isForbidden());
      int teacherStatus = List.of("classes", "classrooms").contains(name) ? 200 : 403;
      mvc.perform(teacher.apply(get(route))).andExpect(status().is(teacherStatus));
      mvc.perform(teacher.apply(post(route))).andExpect(status().isForbidden());
    }
    mvc.perform(teacher.apply(get("/api/subgroups")).param("classId", Long.toString(classId)))
        .andExpect(status().isOk());
    mvc.perform(student.apply(get("/api/subgroups")).param("classId", Long.toString(classId)))
        .andExpect(status().isForbidden());
    mvc.perform(teacher.apply(put("/api/subgroups/" + classId))).andExpect(status().isForbidden());
    mvc.perform(post("/api/subjects").session(admin.session()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\":\"Физика\"}"))
        .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CSRF_INVALID"));
    mvc.perform(teacher.apply(get("/api/schedule/pdf")).param("scope", "self"))
        .andExpect(status().isOk());
    mvc.perform(teacher.apply(get("/api/statistics"))).andExpect(status().isForbidden());
    jdbc.update("UPDATE users SET auth_version=auth_version+1 WHERE role='TEACHER'");
    mvc.perform(teacher.apply(get("/api/classes"))).andExpect(status().isUnauthorized());
  }

  @Test
  void simultaneousEnablesSerializeAndKeepJustOnePair() throws Exception {
    Token other = login("admin@example.test");
    CountDownLatch start = new CountDownLatch(1);
    try (var pool = Executors.newFixedThreadPool(2)) {
      var jobs = new ArrayList<java.util.concurrent.Future<Integer>>();
      for (Token token : List.of(admin, other)) {
        jobs.add(pool.submit(() -> {
          assertThat(start.await(5, TimeUnit.SECONDS)).isTrue();
          return mvc.perform(token.apply(put("/api/subgroups/" + classId))
                  .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}"))
              .andReturn().getResponse().getStatus();
        }));
      }
      start.countDown();
      for (var job : jobs) {
        assertThat(job.get(10, TimeUnit.SECONDS)).isEqualTo(200);
      }
    }
    assertThat(jdbc.queryForList(
        "SELECT number FROM subgroups WHERE class_id=? ORDER BY number", Integer.class, classId))
        .containsExactly(1, 2);
  }

  @Test
  void concurrentDeleteWinsAfterReferenceCheck() throws Exception {
    long target = add("INSERT INTO school_classes(code) VALUES ('10Б') RETURNING id");
    try (Connection blocker = dataSource.getConnection();
        var pool = Executors.newSingleThreadExecutor()) {
      blocker.setAutoCommit(false);
      try {
        try (var delete = blocker.prepareStatement("DELETE FROM school_classes WHERE id=?")) {
          delete.setLong(1, target);
          delete.executeUpdate();
        }
        var pending = pool.submit(() -> mutate(post("/api/students"),
            json.createObjectNode().put("fullName", "Павел Воронов")
                .put("classId", target).putNull("subgroupNumber")).andReturn());
        awaitBlockedInsert();
        blocker.commit();
        var result = pending.get(10, TimeUnit.SECONDS).getResponse();
        assertThat(result.getStatus()).isEqualTo(409);
        assertThat(json.readTree(result.getContentAsString()).get("code").asText())
            .isEqualTo("REFERENCE_CHANGED");
      } finally {
        blocker.rollback();
      }
    }
  }

  private void awaitBlockedInsert() throws InterruptedException {
    for (int attempt = 0; attempt < 160; attempt++) {
      if (Boolean.TRUE.equals(jdbc.queryForObject("""
          SELECT EXISTS (SELECT 1 FROM pg_stat_activity WHERE wait_event_type='Lock'
              AND lower(query) LIKE 'insert into students%')
          """, Boolean.class))) {
        return;
      }
      Thread.sleep(25);
    }
    throw new IllegalStateException("Запрос до проверки внешнего ключа не дошёл");
  }

  private Token login(String email) throws Exception {
    Token guest = csrf(null);
    var result = mvc.perform(guest.apply(post("/api/auth/login"))
            .contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsBytes(Map.of("email", email, "password", PASSWORD))))
        .andExpect(status().isNoContent()).andReturn();
    return csrf((MockHttpSession) result.getRequest().getSession(false));
  }

  private Token csrf(MockHttpSession session) throws Exception {
    var request = get("/api/auth/csrf");
    if (session != null) {
      request.session(session);
    }
    var result = mvc.perform(request).andExpect(status().isOk()).andReturn();
    JsonNode token = json.readTree(result.getResponse().getContentAsString());
    return new Token((MockHttpSession) result.getRequest().getSession(false),
        token.get("headerName").asText(), token.get("token").asText());
  }

  private ResultActions setSubgroups(long id, boolean enabled) throws Exception {
    return mutate(put("/api/subgroups/" + id), Map.of("enabled", enabled));
  }

  private ResultActions mutate(MockHttpServletRequestBuilder request, Object value) throws Exception {
    return mutateRaw(request, json.writeValueAsString(value));
  }

  private ResultActions mutateRaw(MockHttpServletRequestBuilder request, String value) throws Exception {
    return mvc.perform(admin.apply(request).contentType(MediaType.APPLICATION_JSON).content(value));
  }

  private Object input(String directory, String key, String value) {
    return "students".equals(directory)
        ? json.createObjectNode().put(key, value).put("classId", classId).putNull("subgroupNumber")
        : Map.of(key, value);
  }

  private long add(String sql, Object... parameters) {
    return jdbc.queryForObject(sql, Long.class, parameters);
  }

  private record Token(MockHttpSession session, String header, String value) {
    MockHttpServletRequestBuilder apply(MockHttpServletRequestBuilder request) {
      return request.session(session).header(header, value);
    }
  }
}
