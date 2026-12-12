package ru.school.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import ru.school.schedule.exception.ApiError;
import ru.school.schedule.exception.ApiFailure;
import ru.school.schedule.service.AccountService;

/** Проверяет маршруты аккаунтов с настоящими фильтрами и отдельной PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class AccountFlowIT {
  @Container
  private static final PostgreSQLContainer<?> DATABASE =
      new PostgreSQLContainer<>(System.getProperty("postgres.image"))
          .withDatabaseName("auth_integration");

  private static final String PASSWORD = UUID.randomUUID().toString();
  private static final String NEW_PASSWORD = UUID.randomUUID().toString();

  @Autowired private JdbcTemplate jdbc;
  @Autowired private MockMvc mvc;
  @Autowired private ObjectMapper json;
  @Autowired private PasswordEncoder passwords;
  @Autowired private AccountService accounts;
  private long adminId;
  private long studentId;
  private long teacherId;
  private String hash;

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", DATABASE::getJdbcUrl);
    registry.add("spring.datasource.username", DATABASE::getUsername);
    registry.add("spring.datasource.password", DATABASE::getPassword);
  }

  @BeforeEach
  void prepareDatabase() {
    jdbc.execute("""
        TRUNCATE users, students, teachers, school_classes, subgroups,
            lessons, subjects, classrooms RESTART IDENTITY
        """);
    hash = passwords.encode(PASSWORD);
    adminId = insertAccount("admin@example.test", "ACTIVE", "ADMIN", null, null);
    long classId = jdbc.queryForObject(
        "INSERT INTO school_classes (code) VALUES ('8А') RETURNING id", Long.class);
    jdbc.update("INSERT INTO subgroups (class_id, number) VALUES (?, 1), (?, 2)", classId, classId);
    studentId = jdbc.queryForObject("""
        INSERT INTO students (full_name, class_id, subgroup_number)
        VALUES ('Анна Белова', ?, 1) RETURNING id
        """, Long.class, classId);
    teacherId = jdbc.queryForObject(
        "INSERT INTO teachers (full_name) VALUES ('Ирина Петрова') RETURNING id", Long.class);
  }

  @Test
  void registrationRequiresActualCsrfAndWritesPending() throws Exception {
    ObjectNode body = credentials("  New+Tag@Example.Test  ", PASSWORD);
    mvc.perform(json(post("/api/auth/register"), body))
        .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CSRF_INVALID"));
    Token token = csrf(null);
    mvc.perform(json(post("/api/auth/register").session(token.session())
            .header(token.header(), "неверно"), body))
        .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CSRF_INVALID"));
    assertThat(jdbc.queryForObject("SELECT count(*) FROM users", Long.class)).isEqualTo(1);
    mvc.perform(json(token.apply(post("/api/auth/register")), body))
        .andExpect(status().isCreated())
        .andExpect(header().string("Location", "/api/users/2"))
        .andExpect(jsonPath("$.email").value("new+tag@example.test"))
        .andExpect(jsonPath("$.status").value("PENDING"))
        .andExpect(jsonPath("$.passwordHash").doesNotExist());
    var row = jdbc.queryForMap("SELECT * FROM users WHERE email = ?", "new+tag@example.test");
    assertThat(row.get("role")).isNull();
    assertThat(row.get("student_id")).isNull();
    assertThat(row.get("teacher_id")).isNull();
    assertThat(passwords.matches(PASSWORD, (String) row.get("password_hash"))).isTrue();
    mvc.perform(get("/api/profile").session(token.session())).andExpect(status().isUnauthorized());
  }

  @ParameterizedTest
  @ValueSource(strings = {"missing-at.example", "a..b@example.test", "a@bad-.test", "K@example.test"})
  void registrationValidatesEmail(String email) throws Exception {
    register(email, PASSWORD).andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors[0].field").value("email"));
  }

  @Test
  void passwordLimitsUseUnicodeAndUtf8() throws Exception {
    register("short@example.test", "🚀".repeat(11)).andExpect(status().isBadRequest());
    register("long@example.test", "🚀".repeat(19)).andExpect(status().isBadRequest());
    register("edge@example.test", "🚀".repeat(18)).andExpect(status().isCreated());
    register("minimum@example.test", "🚀".repeat(12)).andExpect(status().isCreated());
  }

  @Test
  void duplicateAndPrivilegeFieldsAreRejected() throws Exception {
    register("person@example.test", PASSWORD).andExpect(status().isCreated());
    register("person@example.test", PASSWORD).andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("EMAIL_TAKEN"));
    register("PERSON@EXAMPLE.TEST", PASSWORD).andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("EMAIL_TAKEN"));
    ObjectNode elevated = credentials("guest@example.test", PASSWORD).put("role", "ADMIN");
    Token token = csrf(null);
    mvc.perform(json(token.apply(post("/api/auth/register")), elevated))
        .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    assertThat(jdbc.queryForObject("SELECT count(*) FROM users", Long.class)).isEqualTo(2);
  }

  @Test
  void concurrentRegistrationHasOneWinner() throws Exception {
    List<Integer> statuses = race(
        () -> resultStatus(register("race@example.test", PASSWORD)),
        () -> resultStatus(register("Race@EXAMPLE.TEST", PASSWORD)));
    assertThat(statuses).containsExactlyInAnyOrder(201, 409);
    assertThat(jdbc.queryForObject(
        "SELECT count(*) FROM users WHERE email = 'race@example.test'", Long.class)).isEqualTo(1);
  }

  @Test
  void authenticationRevealsStateOnlyWithCorrectPassword() throws Exception {
    insertAccount("pending@example.test", "PENDING", null, null, null);
    insertAccount("blocked@example.test", "BLOCKED", null, null, null);
    for (String email : List.of("admin@example.test", "pending@example.test",
        "blocked@example.test", "unknown@example.test")) {
      loginRequest(email, NEW_PASSWORD, csrf(null))
          .andExpect(status().isUnauthorized())
          .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }
    for (String state : List.of("PENDING", "BLOCKED")) {
      Token token = csrf(null);
      loginRequest(state.toLowerCase(java.util.Locale.ROOT) + "@example.test", PASSWORD, token)
          .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCOUNT_" + state));
      mvc.perform(get("/api/profile").session(token.session()))
          .andExpect(status().isUnauthorized());
    }
    mvc.perform(get("/pending.html")).andExpect(status().isOk())
        .andExpect(content().string(org.hamcrest.Matchers.containsString("Подтверждение аккаунта")));
  }

  @Test
  void sessionIdAndCsrfRotateOnLoginAndLogout() throws Exception {
    Token preLogin = csrf(null);
    String anonymousId = preLogin.session().getId();
    MockHttpSession session = (MockHttpSession) loginRequest("ADMIN@EXAMPLE.TEST", PASSWORD, preLogin)
        .andExpect(status().isNoContent()).andReturn().getRequest().getSession(false);
    assertThat(session.getId()).isNotEqualTo(anonymousId);
    mvc.perform(get("/api/profile").session(session)).andExpect(status().isOk())
        .andExpect(jsonPath("$.email").value("admin@example.test"))
        .andExpect(jsonPath("$.role").value("ADMIN"));
    mvc.perform(post("/api/auth/logout").session(session)
            .header(preLogin.header(), preLogin.value()))
        .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CSRF_INVALID"));
    Token active = csrf(session);
    mvc.perform(active.apply(post("/api/auth/logout"))).andExpect(status().isNoContent());
    assertThat(session.isInvalid()).isTrue();
    mvc.perform(get("/api/profile")).andExpect(status().isUnauthorized());
    Token afterLogout = csrf(null);
    assertThat(afterLogout.session().getId()).isNotEqualTo(anonymousId);
    loginRequest("admin@example.test", PASSWORD, afterLogout).andExpect(status().isNoContent());
  }

  @Test
  void adminConfirmsEachRoleAndProfilesExposeOnlyOwnData() throws Exception {
    long student = insertAccount("student@example.test", "PENDING", null, null, null);
    long teacher = insertAccount("teacher@example.test", "PENDING", null, null, null);
    long administrator = insertAccount("admin2@example.test", "PENDING", null, null, null);
    Token admin = login("admin@example.test", PASSWORD);
    assign(admin, student, "ACTIVE", "STUDENT", studentId, null)
        .andExpect(status().isOk()).andExpect(jsonPath("$.studentId").value(studentId));
    assign(admin, teacher, "ACTIVE", "TEACHER", null, teacherId)
        .andExpect(status().isOk()).andExpect(jsonPath("$.teacherId").value(teacherId));
    assign(admin, administrator, "ACTIVE", "ADMIN", null, null)
        .andExpect(status().isOk()).andExpect(jsonPath("$.role").value("ADMIN"));

    Token pupil = login("student@example.test", PASSWORD);
    mvc.perform(get("/api/profile").session(pupil.session())).andExpect(status().isOk())
        .andExpect(jsonPath("$.student.fullName").value("Анна Белова"))
        .andExpect(jsonPath("$.student.classCode").value("8А"))
        .andExpect(jsonPath("$.student.subgroupNumber").value(1))
        .andExpect(jsonPath("$.teacher").isEmpty());
    Token instructor = login("teacher@example.test", PASSWORD);
    mvc.perform(get("/api/profile").session(instructor.session())).andExpect(status().isOk())
        .andExpect(jsonPath("$.teacher.fullName").value("Ирина Петрова"))
        .andExpect(jsonPath("$.student").isEmpty());
    mvc.perform(get("/api/users").session(pupil.session())).andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    assign(instructor, student, "BLOCKED", "STUDENT", studentId, null)
        .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    mvc.perform(get("/api/schedule/pdf").session(admin.session()).param("scope", "self")).andExpect(status().isForbidden());
    mvc.perform(get("/api/users").session(login("admin2@example.test", PASSWORD).session()))
        .andExpect(status().isOk());
  }

  @Test
  void servesWorkspaceOnlyToActiveAccountsAndKeepsAdminApiProtected() throws Exception {
    mvc.perform(get("/signed-in.html")).andExpect(status().isFound())
        .andExpect(header().string("Location", "/login.html"));
    mvc.perform(get("/ui/theme.js")).andExpect(status().isOk());
    mvc.perform(get("/pending.html")).andExpect(status().isOk());
    insertAccount("pupil@example.test", "ACTIVE", "STUDENT", studentId, null);
    insertAccount("instructor@example.test", "ACTIVE", "TEACHER", null, teacherId);
    for (String email : List.of("admin@example.test", "pupil@example.test",
        "instructor@example.test")) {
      Token active = login(email, PASSWORD);
      mvc.perform(get("/signed-in.html").session(active.session())).andExpect(status().isOk());
    }
    Token pupil = login("pupil@example.test", PASSWORD);
    mvc.perform(get("/api/users").session(pupil.session())).andExpect(status().isForbidden());
    jdbc.update("UPDATE users SET status='BLOCKED', auth_version=auth_version+1 WHERE email=?",
        "pupil@example.test");
    mvc.perform(get("/signed-in.html").session(pupil.session())).andExpect(status().isFound())
        .andExpect(header().string("Location", "/login.html"));
  }

  @Test
  void protectedRoutesEnforcePrincipalBeforeCallingControllers() throws Exception {
    insertAccount("matrix-student@example.test", "ACTIVE", "STUDENT", studentId, null);
    insertAccount("matrix-teacher@example.test", "ACTIVE", "TEACHER", null, teacherId);
    List<Route> routes = new ArrayList<>();
    for (String group : List.of("students", "teachers", "subjects", "classes", "classrooms")) {
      String path = "/api/" + group;
      String readers = List.of("classes", "classrooms").contains(group) ? "AT" : "A";
      routes.add(new Route(HttpMethod.GET, path, readers));
      routes.add(new Route(HttpMethod.GET, path + "/0", readers));
      routes.add(new Route(HttpMethod.POST, path, "A"));
      routes.add(new Route(HttpMethod.PUT, path + "/0", "A"));
      routes.add(new Route(HttpMethod.DELETE, path + "/0", "A"));
    }
    routes.addAll(List.of(
        new Route(HttpMethod.GET, "/api/subgroups?classId=0", "AT"),
        new Route(HttpMethod.PUT, "/api/subgroups/0", "A"),
        new Route(HttpMethod.GET, "/api/schedule?scope=class&classId=1", "AT"),
        new Route(HttpMethod.GET, "/api/schedule?scope=self", "ST"),
        new Route(HttpMethod.GET, "/api/schedule/pdf?scope=class&classId=1", "AT"),
        new Route(HttpMethod.GET, "/api/schedule/pdf?scope=self", "ST"),
        new Route(HttpMethod.GET, "/api/schedule/0", "A"),
        new Route(HttpMethod.GET, "/api/schedule/options?classId=0", "A"),
        new Route(HttpMethod.POST, "/api/schedule", "A"),
        new Route(HttpMethod.PUT, "/api/schedule/0", "A"),
        new Route(HttpMethod.DELETE, "/api/schedule/0", "A"),
        new Route(HttpMethod.GET, "/api/users", "A"),
        new Route(HttpMethod.GET, "/api/users/0", "A"),
        new Route(HttpMethod.PATCH, "/api/users/0", "A"),
        new Route(HttpMethod.GET, "/api/statistics", "A"),
        new Route(HttpMethod.GET, "/api/profile", "AST"),
        new Route(HttpMethod.POST, "/api/profile/password", "AST"),
        new Route(HttpMethod.POST, "/api/auth/logout", "AST")));
    Token guest = csrf(null);
    Token administrator = login("admin@example.test", PASSWORD);
    Token pupil = login("matrix-student@example.test", PASSWORD);
    Token instructor = login("matrix-teacher@example.test", PASSWORD);
    for (Route route : routes) {
      assertThat(resultStatus(mvc.perform(guest.apply(route.request())))).as(route.toString())
          .isEqualTo(401);
      assertRole(administrator, "A", route);
      assertRole(pupil, "S", route);
      assertRole(instructor, "T", route);
    }
    // Для каждой проверки восстанавливается ранее выданный контекст, который фильтр отзовёт.
    Token expired = login("admin@example.test", PASSWORD);
    Token blocked = login("matrix-student@example.test", PASSWORD);
    jdbc.update("UPDATE users SET auth_version=auth_version+1 WHERE id=?", adminId);
    jdbc.update("UPDATE users SET status='BLOCKED', auth_version=auth_version+1 "
        + "WHERE email='matrix-student@example.test'");
    for (Token invalid : List.of(expired, blocked)) {
      var attributes = new HashMap<String, Object>();
      for (String key : Collections.list(invalid.session().getAttributeNames())) {
        attributes.put(key, invalid.session().getAttribute(key));
      }
      for (Route route : routes) {
        MockHttpSession copy = new MockHttpSession();
        attributes.forEach(copy::setAttribute);
        var response = mvc.perform(new Token(copy, invalid.header(), invalid.value())
            .apply(route.request()));
        response.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code")
            .value("AUTH_REQUIRED"));
      }
    }
  }

  @Test
  void revokedRequestReturns401WhenAnotherRequestInvalidatesTheSessionDuringLogout()
      throws Exception {
    Token existing = login("admin@example.test", PASSWORD);
    MockHttpSession shared = new MockHttpSession() {
      @Override
      public void removeAttribute(String name) {
        invalidate();
        // Имитирует момент, когда контейнер получил ссылку на уже завершённую сессию.
        super.removeAttribute(name);
      }
    };
    for (String key : Collections.list(existing.session().getAttributeNames())) {
      shared.setAttribute(key, existing.session().getAttribute(key));
    }
    jdbc.update("UPDATE users SET auth_version=auth_version+1 WHERE id=?", adminId);
    mvc.perform(new Token(shared, existing.header(), existing.value()).apply(get("/api/profile")))
        .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("AUTH_REQUIRED"));
  }

  private void assertRole(Token token, String role, Route route) throws Exception {
    int code = resultStatus(mvc.perform(token.apply(route.request())));
    if (route.roles().contains(role)) {
      assertThat(code).as(route.toString() + " " + role).isIn(200, 204, 400, 404);
    } else {
      assertThat(code).as(route.toString() + " " + role).isEqualTo(403);
    }
  }

  private record Route(HttpMethod method, String path, String roles) {
    MockHttpServletRequestBuilder request() {
      var builder = org.springframework.test.web.servlet.request.MockMvcRequestBuilders
          .request(method, path);
      if (List.of(HttpMethod.POST, HttpMethod.PUT, HttpMethod.PATCH).contains(method)) {
        builder.contentType(MediaType.APPLICATION_JSON).content("{");
      }
      return builder;
    }
  }

  @Test
  void filtersAndSortsAdminPageWithoutLeakingSecrets() throws Exception {
    insertAccount("z_team@example.test", "PENDING", null, null, null);
    insertAccount("a_team@example.test", "PENDING", null, null, null);
    insertAccount("x-team@example.test", "PENDING", null, null, null);
    Token admin = login("admin@example.test", PASSWORD);
    mvc.perform(get("/api/users").session(admin.session()).param("q", "_TEAM")
            .param("status", "PENDING").param("role", "UNASSIGNED")
            .param("size", "1").param("sort", "email,desc"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[0].email").value("z_team@example.test"))
        .andExpect(jsonPath("$.items[0].passwordHash").doesNotExist())
        .andExpect(jsonPath("$.items[0].authVersion").doesNotExist())
        .andExpect(jsonPath("$.totalElements").value(2))
        .andExpect(jsonPath("$.totalPages").value(2));
    mvc.perform(get("/api/users/{id}", adminId).session(admin.session()))
        .andExpect(status().isOk()).andExpect(jsonPath("$.email").value("admin@example.test"))
        .andExpect(jsonPath("$.passwordHash").doesNotExist());
    for (String sort : List.of("passwordHash,asc", "email,bad", "email")) {
      mvc.perform(get("/api/users").session(admin.session()).param("sort", sort))
          .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_QUERY"));
    }
  }

  @Test
  void rejectsBadBindingAndIllegalTransitions() throws Exception {
    long first = insertAccount("first@example.test", "ACTIVE", "STUDENT", studentId, null);
    long second = insertAccount("second@example.test", "PENDING", null, null, null);
    Token admin = login("admin@example.test", PASSWORD);
    assign(admin, second, "ACTIVE", "TEACHER", null, 999L)
        .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_REFERENCE"));
    assign(admin, second, "ACTIVE", "STUDENT", studentId, null)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("PROFILE_ALREADY_LINKED"));
    assign(admin, first, "PENDING", null, null, null)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("INVALID_ACCOUNT_TRANSITION"));
    ObjectNode missingFields = json.createObjectNode().put("status", "ACTIVE").put("role", "ADMIN");
    mvc.perform(json(admin.apply(patch("/api/users/{id}", second)), missingFields))
        .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
  }

  @Test
  void protectsLastActiveAdministrator() throws Exception {
    Token admin = login("admin@example.test", PASSWORD);
    assign(admin, adminId, "ACTIVE", "TEACHER", null, teacherId)
        .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LAST_ACTIVE_ADMIN"));
    assign(admin, adminId, "BLOCKED", "ADMIN", null, null)
        .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LAST_ACTIVE_ADMIN"));
  }

  @Test
  void concurrentAdministratorsCannotBothLoseAccess() throws Exception {
    long otherId = insertAccount("peer@example.test", "ACTIVE", "ADMIN", null, null);
    Token first = login("admin@example.test", PASSWORD);
    Token second = login("peer@example.test", PASSWORD);
    List<Integer> outcomes = race(
        () -> resultStatus(assign(first, otherId, "BLOCKED", "ADMIN", null, null)),
        () -> resultStatus(assign(second, adminId, "BLOCKED", "ADMIN", null, null)));
    assertThat(outcomes).containsExactlyInAnyOrder(200, 401);
    assertThat(jdbc.queryForObject(
        "SELECT count(*) FROM users WHERE status = 'ACTIVE' AND role = 'ADMIN'", Long.class))
        .isEqualTo(1);
  }

  @Test
  void blockedAndReassignedSessionsStayRevokedAfterReactivation() throws Exception {
    long id = insertAccount("student@example.test", "ACTIVE", "STUDENT", studentId, null);
    Token old = login("student@example.test", PASSWORD);
    Token admin = login("admin@example.test", PASSWORD);
    assign(admin, id, "BLOCKED", "STUDENT", studentId, null).andExpect(status().isOk());
    mvc.perform(get("/api/profile").session(old.session())).andExpect(status().isUnauthorized());
    assign(admin, id, "ACTIVE", "STUDENT", studentId, null).andExpect(status().isOk());
    mvc.perform(get("/api/profile").session(old.session())).andExpect(status().isUnauthorized());

    Token reassigned = login("student@example.test", PASSWORD);
    assign(admin, id, "ACTIVE", "TEACHER", null, teacherId).andExpect(status().isOk());
    mvc.perform(get("/api/profile").session(reassigned.session()))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void changingPasswordChecksInputAndRevokesEverySession() throws Exception {
    Token first = login("admin@example.test", PASSWORD);
    Token other = login("admin@example.test", PASSWORD);
    change(first, NEW_PASSWORD, PASSWORD).andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_CURRENT_PASSWORD"));
    change(first, PASSWORD, "short").andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.fieldErrors[0].field").value("newPassword"));
    mvc.perform(get("/api/profile").session(other.session())).andExpect(status().isOk());
    change(first, PASSWORD, NEW_PASSWORD).andExpect(status().isNoContent());
    assertThat(first.session().isInvalid()).isTrue();
    mvc.perform(get("/api/profile").session(other.session())).andExpect(status().isUnauthorized());
    loginRequest("admin@example.test", PASSWORD, csrf(null)).andExpect(status().isUnauthorized());
    Token fresh = login("admin@example.test", NEW_PASSWORD);
    mvc.perform(get("/api/profile").session(fresh.session())).andExpect(status().isOk());
    assertThat(jdbc.queryForObject("SELECT auth_version FROM users WHERE id = ?", Long.class, adminId))
        .isEqualTo(1);
  }

  @Test
  void studentAndTeacherCanBothChangeOwnPasswords() throws Exception {
    insertAccount("student@example.test", "ACTIVE", "STUDENT", studentId, null);
    insertAccount("teacher@example.test", "ACTIVE", "TEACHER", null, teacherId);
    for (String email : List.of("student@example.test", "teacher@example.test")) {
      Token actor = login(email, PASSWORD);
      change(actor, PASSWORD, NEW_PASSWORD).andExpect(status().isNoContent());
      mvc.perform(get("/api/profile").session(login(email, NEW_PASSWORD).session()))
          .andExpect(status().isOk()).andExpect(jsonPath("$.email").value(email));
    }
  }

  @Test
  void concurrentPasswordChangesFromOldSessionsHaveOneWinner() throws Exception {
    Token first = login("admin@example.test", PASSWORD);
    Token second = login("admin@example.test", PASSWORD);
    assertThat(race(
        () -> resultStatus(change(first, PASSWORD, NEW_PASSWORD)),
        () -> resultStatus(change(second, PASSWORD, NEW_PASSWORD))))
        .containsExactlyInAnyOrder(204, 401);
    assertThat(jdbc.queryForObject("SELECT auth_version FROM users WHERE id = ?", Long.class, adminId))
        .isEqualTo(1);
  }

  @Test
  void bootstrapIsOptInAndPreservesExistingAccounts() {
    jdbc.update("DELETE FROM users");
    assertThat(accounts.bootstrap(false, "not-an-address", "short")).isFalse();
    assertThatThrownBy(() -> accounts.bootstrap(true, "bad-address", PASSWORD))
        .isInstanceOf(ApiFailure.class);
    assertThatThrownBy(() -> accounts.bootstrap(true, "first@example.test", "short"))
        .isInstanceOf(ApiFailure.class);
    long pending = insertAccount("occupied@example.test", "PENDING", null, null, null);
    assertThatThrownBy(() -> accounts.bootstrap(true, "OCCUPIED@example.test", PASSWORD))
        .isInstanceOfSatisfying(ApiFailure.class, failure ->
            assertThat(failure.error()).isEqualTo(ApiError.EMAIL_TAKEN));
    assertThat(jdbc.queryForObject("SELECT status FROM users WHERE id = ?", String.class, pending))
        .isEqualTo("PENDING");
    assertThat(accounts.bootstrap(true, "FIRST@EXAMPLE.TEST", PASSWORD)).isTrue();
    assertThat(accounts.bootstrap(true, "first@example.test", NEW_PASSWORD)).isFalse();
    String stored = jdbc.queryForObject(
        "SELECT password_hash FROM users WHERE email = 'first@example.test'", String.class);
    assertThat(passwords.matches(PASSWORD, stored)).isTrue();
  }

  @Test
  void bootstrapConcurrentCallsCreateOnlyOneAdministrator() throws Exception {
    jdbc.update("DELETE FROM users");
    List<Boolean> results = race(
        () -> accounts.bootstrap(true, "first@example.test", PASSWORD),
        () -> accounts.bootstrap(true, "second@example.test", PASSWORD));
    assertThat(results).containsExactlyInAnyOrder(true, false);
    assertThat(jdbc.queryForObject(
        "SELECT count(*) FROM users WHERE status = 'ACTIVE' AND role = 'ADMIN'", Long.class))
        .isEqualTo(1);
  }

  private ResultActions register(String email, String password) throws Exception {
    return mvc.perform(json(csrf(null).apply(post("/api/auth/register")), credentials(email, password)));
  }

  private Token login(String email, String password) throws Exception {
    MvcResult result = loginRequest(email, password, csrf(null)).andExpect(status().isNoContent())
        .andReturn();
    return csrf((MockHttpSession) result.getRequest().getSession(false));
  }

  private ResultActions loginRequest(String email, String password, Token token) throws Exception {
    return mvc.perform(json(token.apply(post("/api/auth/login")), credentials(email, password)));
  }

  private Token csrf(MockHttpSession session) throws Exception {
    MockHttpServletRequestBuilder request = get("/api/auth/csrf");
    if (session != null) {
      request.session(session);
    }
    MvcResult result = mvc.perform(request).andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
        .andReturn();
    JsonNode body = json.readTree(result.getResponse().getContentAsString());
    return new Token((MockHttpSession) result.getRequest().getSession(false),
        body.get("headerName").asText(), body.get("token").asText());
  }

  private ResultActions assign(Token admin, long id, String state, String role, Long student,
      Long teacher) throws Exception {
    ObjectNode body = json.createObjectNode().put("status", state).put("role", role)
        .put("studentId", student).put("teacherId", teacher);
    return mvc.perform(json(admin.apply(patch("/api/users/{id}", id)), body));
  }

  private ResultActions change(Token token, String oldPassword, String newPassword) throws Exception {
    return mvc.perform(json(token.apply(post("/api/profile/password")),
        json.createObjectNode().put("currentPassword", oldPassword).put("newPassword", newPassword)));
  }

  private ObjectNode credentials(String email, String password) {
    return json.createObjectNode().put("email", email).put("password", password);
  }

  private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, JsonNode body)
      throws Exception {
    return request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body));
  }

  private long insertAccount(String email, String state, String role, Long student, Long teacher) {
    return jdbc.queryForObject("""
        INSERT INTO users (email, password_hash, status, role, student_id, teacher_id)
        VALUES (?, ?, ?, ?, ?, ?) RETURNING id
        """, Long.class, email, hash, state, role, student, teacher);
  }

  private static int resultStatus(ResultActions response) {
    return response.andReturn().getResponse().getStatus();
  }

  private static <T> List<T> race(Callable<T> first, Callable<T> second) throws Exception {
    CountDownLatch start = new CountDownLatch(1);
    CountDownLatch ready = new CountDownLatch(2);
    try (var pool = Executors.newFixedThreadPool(2)) {
      var jobs = new ArrayList<java.util.concurrent.Future<T>>();
      for (Callable<T> task : List.of(first, second)) {
        jobs.add(pool.submit(() -> {
          ready.countDown();
          if (!start.await(5, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Не получен сигнал запуска транзакций");
          }
          return task.call();
        }));
      }
      assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
      start.countDown();
      return List.of(jobs.get(0).get(15, TimeUnit.SECONDS), jobs.get(1).get(15, TimeUnit.SECONDS));
    }
  }

  private record Token(MockHttpSession session, String header, String value) {
    MockHttpServletRequestBuilder apply(MockHttpServletRequestBuilder request) {
      return request.session(session).header(header, value);
    }
  }
}
