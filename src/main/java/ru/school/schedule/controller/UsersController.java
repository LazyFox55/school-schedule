package ru.school.schedule.controller;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.school.schedule.dto.AccountDtos.AccountUpdate;
import ru.school.schedule.dto.AccountDtos.Accounts;
import ru.school.schedule.dto.AccountDtos.UserAdmin;
import ru.school.schedule.entity.AccountStatus;
import ru.school.schedule.exception.ApiError;
import ru.school.schedule.exception.ApiFailure;
import ru.school.schedule.security.SessionPrincipal;
import ru.school.schedule.service.AccountService;

/** Административные операции с учётными записями. */
@RestController
@RequestMapping("/api/users")
class UsersController {
  private final AccountService accounts;

  UsersController(AccountService accounts) {
    this.accounts = accounts;
  }

  @GetMapping
  @Operation(summary = "Найти учётные записи")
  Accounts list(@RequestParam(defaultValue = "") String q,
      @RequestParam(required = false) AccountStatus status,
      @RequestParam(required = false) String role, @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size,
      @RequestParam(defaultValue = "email,asc") String sort) {
    return accounts.list(q, status, role, page, size, sort);
  }

  @GetMapping("/{id}")
  @Operation(summary = "Получить карточку аккаунта")
  UserAdmin get(@PathVariable long id) {
    return accounts.get(requirePositive(id));
  }

  @PatchMapping("/{id}")
  @Operation(summary = "Изменить состояние и назначение аккаунта")
  UserAdmin update(@AuthenticationPrincipal SessionPrincipal principal, @PathVariable long id,
      @Valid @RequestBody AccountUpdate update) {
    return accounts.update(principal, requirePositive(id), update);
  }

  private static long requirePositive(long id) {
    if (id <= 0) {
      throw new ApiFailure(ApiError.INVALID_QUERY);
    }
    return id;
  }
}
