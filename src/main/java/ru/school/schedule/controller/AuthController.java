package ru.school.schedule.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ru.school.schedule.dto.AccountDtos.Credentials;
import ru.school.schedule.dto.AccountDtos.Csrf;
import ru.school.schedule.dto.AccountDtos.Registration;
import ru.school.schedule.dto.AccountDtos.UserAdmin;
import ru.school.schedule.security.AccountSessions;
import ru.school.schedule.service.AccountService;

/** Предоставляет регистрацию, вход, выход и получение CSRF-токена. */
@RestController
@RequestMapping("/api/auth")
class AuthController {
  private final AccountService accounts;
  private final AuthenticationManager authenticationManager;
  private final AccountSessions sessions;

  AuthController(AccountService accounts, AuthenticationManager authenticationManager,
      AccountSessions sessions) {
    this.accounts = accounts;
    this.authenticationManager = authenticationManager;
    this.sessions = sessions;
  }

  @GetMapping("/csrf")
  @Operation(summary = "Получить CSRF-токен")
  Csrf csrf(@Parameter(hidden = true) CsrfToken token) {
    return new Csrf(token.getHeaderName(), token.getToken());
  }

  @PostMapping("/register")
  @Operation(summary = "Подать заявку на регистрацию")
  @ApiResponse(responseCode = "201", description = "Заявка ожидает подтверждения")
  ResponseEntity<Registration> register(@RequestBody Credentials credentials) {
    UserAdmin created = accounts.register(credentials);
    return ResponseEntity.created(URI.create("/api/users/" + created.id()))
        .body(new Registration(created.email(), created.status()));
  }

  @PostMapping("/login")
  @Operation(summary = "Войти по электронной почте и паролю")
  @ApiResponse(responseCode = "204", description = "Рабочая сессия создана")
  ResponseEntity<Void> login(@RequestBody Credentials credentials, HttpServletRequest request,
      HttpServletResponse response) {
    Authentication authentication = authenticationManager.authenticate(
        UsernamePasswordAuthenticationToken.unauthenticated(
            credentials.email(), credentials.password()));
    sessions.signIn(authentication, request, response);
    return ResponseEntity.noContent().build();
  }

  @PostMapping("/logout")
  @Operation(summary = "Завершить текущую сессию")
  @ApiResponse(responseCode = "204", description = "Сессия завершена")
  ResponseEntity<Void> logout(HttpServletRequest request, HttpServletResponse response) {
    sessions.signOut(request, response);
    return ResponseEntity.noContent().build();
  }
}
