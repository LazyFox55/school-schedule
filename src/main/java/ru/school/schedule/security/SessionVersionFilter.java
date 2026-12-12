package ru.school.schedule.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.dao.DataAccessException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import ru.school.schedule.entity.AccountStatus;
import ru.school.schedule.exception.ApiError;
import ru.school.schedule.exception.ApiProblems;
import ru.school.schedule.repository.UserRepository;

/** Проверяет текущее состояние аккаунта при восстановлении сессии. */
final class SessionVersionFilter extends OncePerRequestFilter {
  private final UserRepository users;
  private final AccountSessions sessions;
  private final ApiProblems problems;
  private final RequestMatcher protectedRoutes;

  SessionVersionFilter(UserRepository users, AccountSessions sessions, ApiProblems problems,
      RequestMatcher protectedRoutes) {
    this.users = users;
    this.sessions = sessions;
    this.problems = problems;
    this.protectedRoutes = protectedRoutes;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain chain)
      throws ServletException, IOException {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication != null
        && authentication.getPrincipal() instanceof SessionPrincipal principal) {
      boolean current;
      try {
        current = users.existsByIdAndStatusAndAuthVersionAndRole(
            principal.userId(), AccountStatus.ACTIVE, principal.authVersion(), principal.role());
      } catch (DataAccessException failure) {
        problems.write(response, request.getRequestURI(), ApiError.RETRY_LATER);
        return;
      }
      if (!current) {
        sessions.signOut(request, response);
        if (protectedRoutes.matches(request)) {
          problems.write(response, request.getRequestURI(), ApiError.AUTH_REQUIRED);
          return;
        }
      }
    }
    chain.doFilter(request, response);
  }
}
