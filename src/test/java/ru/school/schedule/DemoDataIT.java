package ru.school.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Проверяет фактическое демонаполнение, изоляцию и вход в демонстрационные аккаунты. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"test", "demo"})
@Testcontainers
class DemoDataIT {
  @Container
  private static final PostgreSQLContainer<?> DATABASE =
      new PostgreSQLContainer<>(System.getProperty("postgres.image")).withDatabaseName("demo_test");
  private static final Map<String, String> PASSWORDS = Map.of(
      "admin", UUID.randomUUID().toString(),
      "student", UUID.randomUUID().toString(),
      "teacher", UUID.randomUUID().toString(),
      "pending", UUID.randomUUID().toString());

  @Autowired private JdbcTemplate jdbc;
  @Autowired private Flyway flyway;
  @Autowired private PasswordEncoder bcrypt;
  @Autowired private MockMvc mvc;
  @Autowired private ObjectMapper json;

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", DATABASE::getJdbcUrl);
    registry.add("spring.datasource.username", DATABASE::getUsername);
    registry.add("spring.datasource.password", DATABASE::getPassword);
    PASSWORDS.forEach((role, value) -> registry.add(
        "spring.flyway.placeholders.demo" + role.substring(0, 1).toUpperCase(java.util.Locale.ROOT)
            + role.substring(1) + "Password", () -> value));
  }

  @Test
  void auditsEveryLessonAndStudentSlotUsingPostgres() throws Exception {
    var audit = new ClassPathResource("demo-audit.sql").getContentAsString(StandardCharsets.UTF_8);
    Map<String, Object> values = jdbc.queryForMap(audit);
    assertThat(values)
        .containsEntry("classes", 22L)
        .containsEntry("students", 440L)
        .containsEntry("teachers", 25L)
        .containsEntry("subjects", 18L)
        .containsEntry("classrooms", 30L)
        .containsEntry("split_classes", 3L)
        .containsEntry("split_codes", "7А,8А,9А")
        .containsEntry("subgroups", 6L)
        .containsEntry("users", 6L)
        .containsEntry("admins", 1L)
        .containsEntry("student_accounts", 1L)
        .containsEntry("teacher_accounts", 1L)
        .containsEntry("pending", 3L)
        .containsEntry("lesson_slots", 6L)
        .containsEntry("lessons", 662L)
        .containsEntry("subgroup_lessons", 6L)
        .containsEntry("wrong_lessons", 0L)
        .containsEntry("conflicts", 0L)
        .containsEntry("wrong_distribution", 0L)
        .containsEntry("visibility_checks", 13200L)
        .containsEntry("wrong_visibility", 0L)
        .containsEntry("options", 9L)
        .containsEntry("wrong_options", 0L)
        .containsEntry("option_rooms", "117,123,124,125,126,127,128,129,130");
    assertThat(values.get("visible_lessons").toString()).isEqualTo("13180");
  }

  @Test
  void allHashesMatchInjectedPasswordsAndEachActiveRoleCanLogIn() throws Exception {
    var rows = jdbc.queryForList("SELECT email, password_hash FROM users");
    assertThat(rows).hasSize(6);
    rows.forEach(row -> {
      String email = (String) row.get("email");
      String name = email.substring(0, email.indexOf('@')).replaceAll("[0-9]+$", "");
      assertThat(bcrypt.matches(PASSWORDS.get(name), (String) row.get("password_hash"))).isTrue();
    });
    for (String role : java.util.List.of("admin", "student", "teacher")) {
      var result = mvc.perform(get("/api/auth/csrf")).andExpect(status().isOk()).andReturn();
      var token = json.readTree(result.getResponse().getContentAsString());
      var session = (MockHttpSession) result.getRequest().getSession(false);
      mvc.perform(post("/api/auth/login").session(session)
              .header(token.get("headerName").asText(), token.get("token").asText())
              .contentType(MediaType.APPLICATION_JSON)
              .content(json.writeValueAsBytes(Map.of(
                  "email", role + "@example.test", "password", PASSWORDS.get(role)))))
          .andExpect(status().isNoContent());
      mvc.perform(get("/api/profile").session(session)).andExpect(status().isOk())
          .andExpect(jsonPath("$.role").value(role.toUpperCase(java.util.Locale.ROOT)));
    }
  }

  @Test
  void repeatedMigrationPreservesTheExactData() {
    var snapshot = jdbc.queryForMap("""
        SELECT (SELECT max(id) FROM lessons) AS last_lesson,
            (SELECT count(*) FROM lessons) AS lessons,
            (SELECT count(*) FROM users) AS accounts,
            (SELECT count(*) FROM flyway_schema_history WHERE version IS NOT NULL) AS versions
        """);
    assertThat(snapshot).containsEntry("versions", 3L);
    assertThat(flyway.migrate().migrationsExecuted).isZero();
    assertThat(jdbc.queryForObject("SELECT count(*) FROM lessons", Long.class)).isEqualTo(662);
    assertThat(jdbc.queryForObject("SELECT max(id) FROM lessons", Long.class))
        .isEqualTo(snapshot.get("last_lesson"));
    assertThat(jdbc.queryForObject("SELECT count(*) FROM users", Long.class))
        .isEqualTo(snapshot.get("accounts"));
  }

  @Test
  void sharedLocationStaysEmptyAndMissingCredentialsCannotLoadDemo() {
    jdbc.execute("CREATE DATABASE without_demo");
    String url = DATABASE.getJdbcUrl().replace("/demo_test", "/without_demo");
    var dataSource = new DriverManagerDataSource(url, DATABASE.getUsername(), DATABASE.getPassword());
    var isolated = new JdbcTemplate(dataSource);
    Flyway shared = Flyway.configure().dataSource(dataSource).locations("classpath:db/migration")
        .load();
    assertThat(shared.migrate().migrationsExecuted).isEqualTo(2);
    assertThat(isolated.queryForObject("SELECT count(*) FROM users", Long.class)).isZero();
    Flyway withoutSecrets = Flyway.configure().dataSource(dataSource)
        .locations("classpath:db/migration", "classpath:db/demo").load();
    assertThatThrownBy(withoutSecrets::migrate).isInstanceOf(FlywayException.class);
    assertThat(isolated.queryForObject("SELECT count(*) FROM students", Long.class)).isZero();
    assertThat(isolated.queryForObject("SELECT count(*) FROM lessons", Long.class)).isZero();
  }
}
