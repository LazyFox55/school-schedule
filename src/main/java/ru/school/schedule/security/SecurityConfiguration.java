package ru.school.schedule.security;

import java.util.ArrayList;
import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.AndRequestMatcher;
import org.springframework.security.web.util.matcher.NegatedRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import ru.school.schedule.exception.ApiError;
import ru.school.schedule.exception.ApiProblems;
import ru.school.schedule.repository.UserRepository;

/** Настраивает разрешённые маршруты, защиту запросов и аутентификацию по почте. */
@Configuration
public class SecurityConfiguration {
  /** Создаёт экземпляр для Spring или Flyway. */
  public SecurityConfiguration() {}


  /**
   * Создаёт BCrypt-кодировщик для регистрации, входа и смены пароля.
   *
   * @return кодировщик со стоимостью 10
   */
  @Bean
  public PasswordEncoder passwordEncoder() {
    return new BCryptPasswordEncoder(10);
  }

  /**
   * Создаёт менеджер аутентификации для JSON-входа.
   *
   * @param users репозиторий аккаунтов
   * @param encoder BCrypt-кодировщик
   * @return менеджер Spring Security
   */
  @Bean
  public AuthenticationManager authenticationManager(
      UserRepository users, PasswordEncoder encoder) {
    return new ProviderManager(new AccountAuthenticationProvider(users, encoder));
  }

  /**
   * Открывает только маршруты текущего этапа и проверяет роль для управления аккаунтами.
   *
   * @param http конфигурация HTTP-безопасности
   * @param environment активные профили приложения
   * @param users репозиторий для проверки действующих сессий
   * @param sessions репозитории контекста и CSRF
   * @param problems преобразователь ошибок
   * @return цепочка фильтров приложения
   * @throws Exception при ошибке сборки цепочки
   */
  @Bean
  public SecurityFilterChain securityFilterChain(HttpSecurity http, Environment environment,
      UserRepository users, AccountSessions sessions, ApiProblems problems) throws Exception {
    PathPatternRequestMatcher.Builder paths = PathPatternRequestMatcher.withDefaults();
    RequestMatcher admin = new OrRequestMatcher(
        paths.matcher("/api/users"), paths.matcher("/api/users/{id}"));
    RequestMatcher directories = directoryRoutes(paths, null,
        "students", "teachers", "classes", "subjects", "classrooms");
    RequestMatcher subgroup = new OrRequestMatcher(
        paths.matcher(HttpMethod.GET, "/api/subgroups"),
        paths.matcher(HttpMethod.PUT, "/api/subgroups/{classId}"));
    RequestMatcher teacherReads = new OrRequestMatcher(
        directoryRoutes(paths, HttpMethod.GET, "classes", "classrooms"),
        paths.matcher(HttpMethod.GET, "/api/subgroups"));
    RequestMatcher profile = new OrRequestMatcher(
        paths.matcher("/api/profile"), paths.matcher("/api/profile/password"),
        paths.matcher("/api/auth/logout"));
    RequestMatcher workspace = new OrRequestMatcher(
        paths.matcher(HttpMethod.GET, "/signed-in.html"),
        paths.matcher(HttpMethod.GET, "/about.html"));
    RequestMatcher schedulePdf = paths.matcher("/api/schedule/pdf");
    RequestMatcher scheduleView = new OrRequestMatcher(
        paths.matcher(HttpMethod.GET, "/api/schedule"),
        paths.matcher(HttpMethod.GET, "/api/schedule/pdf"));
    RequestMatcher statistics = paths.matcher(HttpMethod.GET, "/api/statistics");
    RequestMatcher scheduleAdmin = new AndRequestMatcher(new NegatedRequestMatcher(schedulePdf),
        new OrRequestMatcher(paths.matcher("/api/schedule"), paths.matcher("/api/schedule/{id}")));
    RequestMatcher protectedRoutes = new OrRequestMatcher(
        admin, profile, directories, subgroup, scheduleView, scheduleAdmin, statistics);

    http.csrf(csrf -> csrf.csrfTokenRepository(sessions.tokens()))
        .securityContext(context -> context.securityContextRepository(sessions.contexts()))
        .addFilterAfter(new SessionVersionFilter(users, sessions, problems, protectedRoutes),
            SecurityContextHolderFilter.class)
        .requestCache(AbstractHttpConfigurer::disable)
        .logout(AbstractHttpConfigurer::disable)
        .headers(headers -> headers.contentSecurityPolicy(csp -> csp.policyDirectives(
            "default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; "
                + "img-src 'self' data:; object-src 'none'; base-uri 'none'; "
                + "frame-ancestors 'none'; form-action 'self'")))
        .exceptionHandling(errors -> errors
            .authenticationEntryPoint((req, res, ex) -> {
              if (workspace.matches(req)) {
                res.sendRedirect("/login.html");
              } else {
                problems.write(res, req.getRequestURI(), protectedRoutes.matches(req)
                    ? ApiError.AUTH_REQUIRED : ApiError.ACCESS_DENIED);
              }
            })
            .accessDeniedHandler((req, res, ex) -> problems.write(res, req.getRequestURI(),
                ex instanceof CsrfException ? ApiError.CSRF_INVALID : ApiError.ACCESS_DENIED)))
        .authorizeHttpRequests(authorization -> {
          authorization.requestMatchers(HttpMethod.GET, "/api/health", "/", "/login.html",
              "/register.html", "/pending.html", "/auth.css", "/auth.js", "/ui/**",
              "/api/auth/csrf").permitAll();
          authorization.requestMatchers(workspace).hasAnyRole("STUDENT", "TEACHER", "ADMIN");
          authorization.requestMatchers("/api/auth/register", "/api/auth/login").anonymous();
          authorization.requestMatchers(scheduleView).hasAnyRole("STUDENT", "TEACHER", "ADMIN");
          authorization.requestMatchers(admin, scheduleAdmin, statistics).hasRole("ADMIN");
          authorization.requestMatchers(teacherReads).hasAnyRole("TEACHER", "ADMIN");
          authorization.requestMatchers(directories, subgroup).hasRole("ADMIN");
          authorization.requestMatchers(profile).hasAnyRole("STUDENT", "TEACHER", "ADMIN");
          if (environment.acceptsProfiles(Profiles.of("local & !demo & !test"))) {
            authorization
                .requestMatchers(HttpMethod.GET, "/swagger-ui.html", "/swagger-ui/**",
                    "/v3/api-docs", "/v3/api-docs/**")
                .permitAll();
          }
          authorization.anyRequest().denyAll();
        });
    return http.build();
  }

  private static RequestMatcher directoryRoutes(
      PathPatternRequestMatcher.Builder paths, HttpMethod method, String... names) {
    List<RequestMatcher> routes = new ArrayList<>();
    for (String name : names) {
      routes.add(paths.matcher(method, "/api/" + name));
      routes.add(paths.matcher(method, "/api/" + name + "/{id}"));
    }
    return new OrRequestMatcher(routes);
  }
}
