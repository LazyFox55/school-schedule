package ru.school.schedule.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.CompositeSessionAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfLogoutHandler;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.stereotype.Component;

/** Сохраняет контекст и обновляет идентификатор сессии и CSRF при входе и выходе. */
@Component
public class AccountSessions {
  private final HttpSessionSecurityContextRepository contexts =
      new HttpSessionSecurityContextRepository();
  private final HttpSessionCsrfTokenRepository tokens = new HttpSessionCsrfTokenRepository();
  private final CompositeSessionAuthenticationStrategy signInStrategy =
      new CompositeSessionAuthenticationStrategy(List.of(
          new ChangeSessionIdAuthenticationStrategy(), new CsrfAuthenticationStrategy(tokens)));
  private final CsrfLogoutHandler csrfLogout = new CsrfLogoutHandler(tokens);
  private final SecurityContextLogoutHandler logout = new SecurityContextLogoutHandler();

  /** Настраивает сохранение пустого контекста при выходе в том же репозитории. */
  public AccountSessions() {
    logout.setSecurityContextRepository(contexts);
  }

  HttpSessionSecurityContextRepository contexts() {
    return contexts;
  }

  HttpSessionCsrfTokenRepository tokens() {
    return tokens;
  }

  /**
   * Превращает проверенную аутентификацию в новую рабочую сессию.
   *
   * @param authentication результат Spring AuthenticationManager
   * @param request текущий запрос
   * @param response текущий ответ
   */
  public void signIn(Authentication authentication, HttpServletRequest request,
      HttpServletResponse response) {
    signInStrategy.onAuthentication(authentication, request, response);
    SecurityContext context = SecurityContextHolder.createEmptyContext();
    context.setAuthentication(authentication);
    SecurityContextHolder.setContext(context);
    contexts.saveContext(context, request, response);
  }

  /**
   * Завершает текущую сессию и сбрасывает CSRF-токен.
   *
   * @param request текущий запрос
   * @param response текущий ответ
   */
  public void signOut(HttpServletRequest request, HttpServletResponse response) {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    try {
      csrfLogout.logout(request, response, authentication);
      logout.logout(request, response, authentication);
    } catch (IllegalStateException failure) {
      // Другой запрос мог завершить ту же сессию между чтением и удалением атрибута.
      if (request.getSession(false) != null) {
        throw failure;
      }
    } finally {
      SecurityContextHolder.clearContext();
    }
  }
}
