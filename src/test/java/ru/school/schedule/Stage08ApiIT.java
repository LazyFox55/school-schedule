package ru.school.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import ru.school.schedule.service.SchedulePdfService;
import ru.school.schedule.service.StatisticsService;

/** Проверяет статистику, фильтрацию PDF и защищённую страницу автора в PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class Stage08ApiIT {
  private static final String PASSWORD = UUID.randomUUID().toString();
  private static final String SCHEDULE = "/api/schedule";
  private static final String PDF = SCHEDULE + "/pdf";
  private static final String STATS = "/api/statistics";
  private static final String MONDAY = "2026-12-07";

  @Container
  private static final PostgreSQLContainer<?> DATABASE =
      new PostgreSQLContainer<>(System.getProperty("postgres.image")).withDatabaseName("report_test");

  @Autowired private JdbcTemplate jdbc;
  @Autowired private DataSource dataSource;
  @Autowired private MockMvc mvc;
  @Autowired private ObjectMapper json;
  @Autowired private PasswordEncoder passwords;
  @Autowired private StatisticsService statistics;
  @MockitoSpyBean private SchedulePdfService pdf;

  private long a;
  private long b;
  private long pupil;
  private long teacher;
  private long otherTeacher;
  private long idleTeacher;
  private long room;
  private long otherRoom;
  private long idleRoom;
  private long common;
  private long first;
  private long second;
  private String hash;

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry registry) {
    registry.add("spring.datasource.url", DATABASE::getJdbcUrl);
    registry.add("spring.datasource.username", DATABASE::getUsername);
    registry.add("spring.datasource.password", DATABASE::getPassword);
  }

  @BeforeEach
  void seed() {
    jdbc.execute("""
        TRUNCATE users, students, teachers, school_classes, subgroups,
            lessons, subjects, classrooms RESTART IDENTITY
        """);
    a = add("INSERT INTO school_classes(code) VALUES ('9А') RETURNING id");
    b = add("INSERT INTO school_classes(code) VALUES ('8Б') RETURNING id");
    jdbc.update("INSERT INTO subgroups(class_id, number) VALUES (?,1),(?,2)", a, a);
    pupil = add("""
        INSERT INTO students(full_name, class_id, subgroup_number)
        VALUES ('Кирилл Белов', ?, 1) RETURNING id
        """, a);
    teacher = add("INSERT INTO teachers(full_name) VALUES ('Анна Липова') RETURNING id");
    otherTeacher = add("INSERT INTO teachers(full_name) VALUES ('Ирина Лесная') RETURNING id");
    idleTeacher = add("INSERT INTO teachers(full_name) VALUES ('Людмила Ветрова') RETURNING id");
    room = add("INSERT INTO classrooms(code) VALUES ('101') RETURNING id");
    otherRoom = add("INSERT INTO classrooms(code) VALUES ('102') RETURNING id");
    idleRoom = add("INSERT INTO classrooms(code) VALUES ('103') RETURNING id");
    common = subject("Алгебра");
    first = subject("Рисование");
    second = subject("Астрономия");
    hash = passwords.encode(PASSWORD);
    account("admin", "ACTIVE", "ADMIN", null, null);
    account("student", "ACTIVE", "STUDENT", pupil, null);
    account("teacher", "ACTIVE", "TEACHER", null, teacher);
    account("pending", "PENDING", null, null, null);
    account("blocked", "BLOCKED", "TEACHER", null, otherTeacher);
    account("blocked-unassigned", "BLOCKED", null, null, null);
  }

  @Test
  void statisticsCountsAllStatusesAndReflectsChangesToLessons() throws Exception {
    Session admin = login("admin");
    insert(1, 1, a, null, common, teacher, room);
    long update = insert(1, 2, b, null, second, teacher, room);
    insert(1, 2, a, 1, first, otherTeacher, otherRoom);
    JsonNode before = result(mvc.perform(admin.apply(get(STATS)))
        .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store")));
    JsonNode overview = before.get("overview");
    assertThat(overview.get("usersTotal").asInt()).isEqualTo(6);
    assertThat(overview.get("usersWithoutRole").asInt()).isEqualTo(2);
    assertThat(overview.get("usersByRole").size()).isEqualTo(3);
    assertThat(overview.get("usersByRole").get("ADMIN").asInt()).isEqualTo(1);
    assertThat(overview.get("usersByRole").get("STUDENT").asInt()).isEqualTo(1);
    assertThat(overview.get("usersByRole").get("TEACHER").asInt()).isEqualTo(2);
    assertThat(overview.get("classes").asInt()).isEqualTo(2);
    assertThat(overview.get("teachers").asInt()).isEqualTo(3);
    assertThat(overview.get("subjects").asInt()).isEqualTo(3);
    assertThat(overview.get("classrooms").asInt()).isEqualTo(3);
    assertThat(before.get("teacherLoad").get(0).get("lessonsPerWeek").asInt()).isEqualTo(2);
    assertThat(before.get("teacherLoad").get(2).get("teacherId").asLong()).isEqualTo(idleTeacher);
    assertThat(before.get("teacherLoad").get(2).get("lessonsPerWeek").asInt()).isZero();
    assertThat(before.get("classroomUsage").get(1).get("usagePercent").asDouble()).isEqualTo(3.33);
    assertThat(before.get("classroomUsage").get(2).get("usagePercent").asDouble()).isZero();
    assertThat(before.get("classroomUsage").get(0).get("totalSlots").asInt()).isEqualTo(30);
    mvc.perform(admin.apply(delete(SCHEDULE + "/" + update)).param("expectedVersion", "0"))
        .andExpect(status().isNoContent());
    mvc.perform(admin.apply(get(STATS))).andExpect(status().isOk())
        .andExpect(jsonPath("$.teacherLoad[0].lessonsPerWeek").value(1))
        .andExpect(jsonPath("$.classroomUsage[0].occupiedSlots").value(1))
        .andExpect(jsonPath("$.classroomUsage[0].usagePercent").value(3.33));
  }

  @Test
  void handlesEmptyDirectoriesAFullRoomAndMissingBellCapacity() {
    for (int weekday = 1; weekday <= 5; weekday++) {
      for (int number = 1; number <= 6; number++) {
        insert(weekday, number, a, null, common, teacher, room);
      }
    }
    assertThat(statistics.read().classroomUsage().getFirst().usagePercent())
        .isEqualByComparingTo("100.00");
    jdbc.update("DELETE FROM lessons");
    jdbc.update("DELETE FROM lesson_slots");
    try {
      assertThat(statistics.read().classroomUsage().getFirst().totalSlots()).isZero();
      assertThat(statistics.read().classroomUsage().getFirst().usagePercent()).isNull();
      jdbc.execute("TRUNCATE users, students, subgroups, school_classes, teachers, "
          + "subjects, classrooms, lessons");
      var empty = statistics.read();
      assertThat(empty.overview().usersTotal()).isZero();
      assertThat(empty.overview().classes()).isZero();
      assertThat(empty.overview().teachers()).isZero();
      assertThat(empty.overview().subjects()).isZero();
      assertThat(empty.overview().classrooms()).isZero();
      assertThat(empty.overview().usersByRole().student()).isZero();
      assertThat(empty.teacherLoad()).isEmpty();
      assertThat(empty.classroomUsage()).isEmpty();
    } finally {
      new ResourceDatabasePopulator(
          new ClassPathResource("db/migration/V2__insert_lesson_slots.sql")).execute(dataSource);
    }
  }

  @Test
  void enforcesActiveRolesAndRedirectsGuestsAndRevokedSessionsFromAuthor() throws Exception {
    mvc.perform(get(STATS)).andExpect(status().isUnauthorized());
    mvc.perform(get(PDF).param("scope", "self")).andExpect(status().isUnauthorized());
    mvc.perform(get("/about.html")).andExpect(status().isFound())
        .andExpect(redirectedUrl("/login.html"));
    for (String user : List.of("admin", "teacher", "student")) {
      Session session = login(user);
      mvc.perform(session.apply(get("/about.html"))).andExpect(status().isOk())
          .andExpect(content().string(org.hamcrest.Matchers.allOf(
              org.hamcrest.Matchers.containsString("Жданова Милана Алексеевна"),
              org.hamcrest.Matchers.containsString("ТРПО24-1"),
              org.hamcrest.Matchers.containsString("Эбрахим Али"),
              org.hamcrest.Matchers.containsString("15.11.2026"),
              org.hamcrest.Matchers.containsString("Плановое завершение"),
              org.hamcrest.Matchers.containsString("16.12.2026"))));
      if (!user.equals("admin")) {
        mvc.perform(session.apply(get(STATS))).andExpect(status().isForbidden());
      }
    }
    Session student = login("student");
    mvc.perform(student.apply(get(PDF)).param("scope", "class").param("classId", "" + a))
        .andExpect(status().isForbidden());
    mvc.perform(student.apply(get(PDF)).param("scope", "classroom").param("classroomId", "" + room))
        .andExpect(status().isForbidden());
    jdbc.update("UPDATE users SET status='BLOCKED', auth_version=auth_version+1 "
        + "WHERE email='student@example.test'");
    mvc.perform(student.apply(get("/about.html"))).andExpect(status().isFound())
        .andExpect(redirectedUrl("/login.html"));
  }

  @Test
  void pdfMatchesJsonForEveryAllowedScopeAndPreservesCyrillicOrder() throws Exception {
    insert(1, 1, a, null, common, teacher, room);
    insert(1, 2, a, 1, first, teacher, room);
    insert(1, 2, a, 2, second, otherTeacher, otherRoom);
    insert(2, 1, b, null, second, teacher, room);
    Session pupil = login("student");
    Session teacherSession = login("teacher");
    Session admin = login("admin");
    String pupilText = compare(pupil, "self", null, 0, "day");
    assertThat(pupilText).contains("Школьное расписание", "Расписание ученика: класс 9А",
        "Понедельник, 07.12.2026", "08:30 - 09:15", "Кабинет 101", "Подгруппа 1")
        .doesNotContain("Подгруппа 2", "Астрономия", "Кирилл Белов", "@example.test", "password");
    compare(pupil, "self", null, 0, "week");
    assertThat(compare(teacherSession, "self", null, 0, "week"))
        .contains("Расписание преподавателя: Анна Липова", "Класс 8Б")
        .doesNotContain("Ирина Лесная");
    for (Session session : List.of(teacherSession, admin)) {
      assertThat(compare(session, "class", "classId", a, "day"))
          .contains("Подгруппа 1", "Подгруппа 2");
      assertThat(compare(session, "classroom", "classroomId", otherRoom, "week"))
          .contains("Кабинет 102").doesNotContain("Кабинет 101");
    }
    mvc.perform(admin.apply(get(PDF)).param("scope", "self")).andExpect(status().isForbidden());
    mvc.perform(admin.apply(get(PDF)).param("scope", "class").param("classId", "999"))
        .andExpect(status().isNotFound());
    mvc.perform(pupil.apply(get(PDF)).param("scope", "self").param("date", "2026-02-29"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void exportsEmptyDaysWeekendAndUnassignedNotice() throws Exception {
    jdbc.update("UPDATE students SET subgroup_number=NULL WHERE id=?", pupil);
    insert(1, 1, a, null, common, teacher, room);
    insert(1, 2, a, 1, first, teacher, room);
    Session student = login("student");
    assertThat(compare(student, "self", null, 0, "day"))
        .contains("Подгруппа не назначена. Обратитесь к администратору.", "Алгебра")
        .doesNotContain("Рисование");
    for (String date : List.of("2026-12-09", "2026-12-12", "2026-12-13")) {
      String text = text(pdf(student, "self", null, 0, "day", date), false);
      assertThat(text).contains("Занятий нет", "Подгруппа не назначена.")
          .doesNotContain("Кирилл Белов", "Алгебра");
    }
  }

  @Test
  void wrapsLongCyrillicTextAndRepeatsHeadersWithPageNumbers() throws Exception {
    String band = "Междисциплинарноеназваниедляпроверкипереноса";
    String label = band.repeat(2);
    String instructor = "ДлиннаяТестоваяФамилияПреподавателя".repeat(4);
    long subject = subject(label);
    jdbc.update("UPDATE teachers SET full_name=? WHERE id IN (?, ?)", instructor, teacher,
        otherTeacher);
    for (int bell = 1; bell <= 6; bell++) {
      insert(1, bell, a, 1, subject, teacher, room);
      insert(1, bell, a, 2, subject, otherTeacher, otherRoom);
    }
    String document = text(pdf(login("admin"), "class", "classId", a, "week", MONDAY), true);
    assertThat(document.replaceAll("\\s", "")).contains(label, instructor);
    assertThat(document).contains("Страница 1", "Страница 2", "(продолжение)");
    assertThat(document.split("Урок и время", -1).length).isGreaterThanOrEqualTo(3);
  }

  @Test
  void reportsGenerationFailureAsProblemJsonWithoutPartialFile() throws Exception {
    Session admin = login("admin");
    doThrow(new IOException("internal-invalid-font")).when(pdf).render(any());
    mvc.perform(admin.apply(get(PDF).param("scope", "class").param("classId", "" + a))
            .accept(MediaType.APPLICATION_PDF))
        .andExpect(status().isInternalServerError())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
        .andExpect(header().doesNotExist("Content-Disposition"))
        .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
        .andExpect(content().string(org.hamcrest.Matchers.not(
            org.hamcrest.Matchers.containsString("internal-invalid-font"))));
  }

  private String compare(Session user, String scope, String key, long id, String period)
      throws Exception {
    JsonNode schedule = result(mvc.perform(user.apply(query(SCHEDULE, scope, key, id, period,
        MONDAY))).andExpect(status().isOk()));
    List<String> subjects = new ArrayList<>();
    schedule.get("days").forEach(day ->
        day.get("lessons").forEach(lesson -> subjects.add(lesson.get("subjectName").asText())));
    String document = text(pdf(user, scope, key, id, period, MONDAY), false);
    int position = 0;
    for (String subject : subjects) {
      int next = document.indexOf(subject, position);
      assertThat(next).as(subject).isGreaterThanOrEqualTo(position);
      position = next + subject.length();
    }
    return document;
  }

  private byte[] pdf(Session session, String scope, String key, long id, String period, String date)
      throws Exception {
    return mvc.perform(session.apply(query(PDF, scope, key, id, period, date)))
        .andExpect(status().isOk()).andExpect(content().contentType(MediaType.APPLICATION_PDF))
        .andExpect(header().string("Content-Disposition",
            "attachment; filename=\"schedule-" + date + ".pdf\""))
        .andExpect(header().string("Cache-Control", "no-store"))
        .andReturn().getResponse().getContentAsByteArray();
  }

  private MockHttpServletRequestBuilder query(String path, String scope, String key, long id,
      String period, String date) {
    var request = get(path).param("scope", scope).param("period", period).param("date", date);
    return key == null ? request : request.param(key, "" + id);
  }

  private String text(byte[] bytes, boolean multiPage) throws Exception {
    try (var document = Loader.loadPDF(bytes)) {
      if (multiPage) assertThat(document.getNumberOfPages()).isGreaterThan(1);
      assertThat(document.getPage(0).getMediaBox().getWidth()).isEqualTo(PDRectangle.A4.getWidth());
      assertThat(document.getPage(0).getMediaBox().getHeight()).isEqualTo(PDRectangle.A4.getHeight());
      assertThat(document.getPage(0).getResources().getFontNames()).allSatisfy(name ->
          assertThat(document.getPage(0).getResources().getFont(name).isEmbedded()).isTrue());
      return new PDFTextStripper() {
        @Override
        protected void processTextPosition(TextPosition glyph) {
          assertThat(glyph.getXDirAdj()).isBetween(43f, 553f);
          assertThat(glyph.getXDirAdj() + glyph.getWidthDirAdj()).isLessThan(554f);
          assertThat(glyph.getYDirAdj()).isBetween(38f, 810f);
          super.processTextPosition(glyph);
        }
      }.getText(document);
    }
  }

  private long subject(String name) {
    return add("INSERT INTO subjects(name) VALUES (?) RETURNING id", name);
  }

  private long insert(int weekday, int bell, long classId, Integer subgroup, long subjectId,
      long teacherId, long roomId) {
    return add("""
        INSERT INTO lessons(weekday,lesson_slot_number,class_id,subgroup_number,subject_id,
            teacher_id,classroom_id)
        VALUES (?,?,?,?,?,?,?) RETURNING id
        """, weekday, bell, classId, subgroup, subjectId, teacherId, roomId);
  }

  private long add(String sql, Object... args) {
    return jdbc.queryForObject(sql, Long.class, args);
  }

  private void account(String name, String status, String role, Long studentId, Long teacherId) {
    jdbc.update("""
        INSERT INTO users(email, password_hash, status, role, student_id, teacher_id)
        VALUES (?,?,?,?,?,?)
        """, name + "@example.test", hash, status, role, studentId, teacherId);
  }

  private JsonNode result(ResultActions actions) throws Exception {
    return json.readTree(actions.andReturn().getResponse().getContentAsString());
  }

  private Session login(String alias) throws Exception {
    var guest = mvc.perform(get("/api/auth/csrf")).andExpect(status().isOk()).andReturn();
    JsonNode csrf = json.readTree(guest.getResponse().getContentAsByteArray());
    var login = mvc.perform(post("/api/auth/login")
            .session((MockHttpSession) guest.getRequest().getSession(false))
            .header(csrf.get("headerName").asText(), csrf.get("token").asText())
            .contentType(MediaType.APPLICATION_JSON)
            .content(json.createObjectNode().put("email", alias + "@example.test")
                .put("password", PASSWORD).toString()))
        .andExpect(status().isNoContent()).andReturn();
    MockHttpSession session = (MockHttpSession) login.getRequest().getSession(false);
    JsonNode token = result(mvc.perform(get("/api/auth/csrf").session(session)));
    return new Session(session, token.get("headerName").asText(), token.get("token").asText());
  }

  private record Session(MockHttpSession session, String header, String token) {
    MockHttpServletRequestBuilder apply(MockHttpServletRequestBuilder request) {
      return request.session(session).header(header, token);
    }
  }
}
