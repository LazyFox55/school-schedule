package ru.school.schedule.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ru.school.schedule.dto.AccountDtos.PasswordChange;
import ru.school.schedule.dto.AccountDtos.Profile;
import ru.school.schedule.security.AccountSessions;
import ru.school.schedule.security.SessionPrincipal;
import ru.school.schedule.service.AccountService;

/** Отдаёт собственный профиль и принимает смену пароля. */
@RestController
@RequestMapping("/api/profile")
class ProfileController {
  private final AccountService accounts;
  private final AccountSessions sessions;

  ProfileController(AccountService accounts, AccountSessions sessions) {
    this.accounts = accounts;
    this.sessions = sessions;
  }

  @GetMapping
  @Operation(summary = "Получить свой профиль")
  Profile profile(@AuthenticationPrincipal SessionPrincipal principal) {
    return accounts.profile(principal);
  }

  @PostMapping("/password")
  @Operation(summary = "Сменить собственный пароль")
  @ApiResponse(responseCode = "204", description = "Пароль изменён, прежние сессии отозваны")
  ResponseEntity<Void> changePassword(
      @AuthenticationPrincipal SessionPrincipal principal, @RequestBody PasswordChange change,
      HttpServletRequest request, HttpServletResponse response) {
    accounts.changePassword(principal, change);
    sessions.signOut(request, response);
    return ResponseEntity.noContent().build();
  }
}
