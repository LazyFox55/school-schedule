package ru.school.schedule.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import ru.school.schedule.exception.ApiProblems;
import ru.school.schedule.repository.UserRepository;
import ru.school.schedule.security.AccountSessions;
import ru.school.schedule.security.SecurityConfiguration;

/** Проверяет технический маршрут и ограничения HTTP-доступа. */
@WebMvcTest(
    controllers = HealthController.class,
    excludeAutoConfiguration = UserDetailsServiceAutoConfiguration.class)
@Import({SecurityConfiguration.class, AccountSessions.class, ApiProblems.class})
class HealthControllerTest {

  @Autowired private MockMvc mvc;
  @MockitoBean private UserRepository users;

  @Test
  @DisplayName("Технический маршрут доступен без учётной записи")
  void returnsOnlyStatus() throws Exception {
    mvc.perform(get("/api/health"))
        .andExpect(status().isOk())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
        .andExpect(content().json("{\"status\":\"UP\"}", JsonCompareMode.STRICT));
  }

  @Test
  @DisplayName("Рабочие маршруты и Swagger закрыты без локального профиля")
  void rejectsOtherRoutes() throws Exception {
    mvc.perform(get("/api/schedule/pdf")).andExpect(status().isUnauthorized());
    mvc.perform(get("/v3/api-docs")).andExpect(status().isForbidden());
    mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isForbidden());
  }

  @Test
  @DisplayName("Технический маршрут доступен только на чтение")
  void rejectsPostWithoutCsrf() throws Exception {
    mvc.perform(post("/api/health")).andExpect(status().isForbidden());
  }
}
