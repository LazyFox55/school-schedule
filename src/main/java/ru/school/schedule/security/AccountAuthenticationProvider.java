package ru.school.schedule.security;

import java.util.List;
import java.util.UUID;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import ru.school.schedule.entity.AccountStatus;
import ru.school.schedule.entity.User;
import ru.school.schedule.exception.ApiError;
import ru.school.schedule.exception.ApiFailure;
import ru.school.schedule.repository.UserRepository;
import ru.school.schedule.service.AccountInput;

/** Проверяет почту и пароль до раскрытия состояния аккаунта. */
final class AccountAuthenticationProvider implements AuthenticationProvider {
  private final UserRepository users;
  private final PasswordEncoder passwordEncoder;
  private final String dummyHash;

  AccountAuthenticationProvider(UserRepository users, PasswordEncoder passwordEncoder) {
    this.users = users;
    this.passwordEncoder = passwordEncoder;
    this.dummyHash = passwordEncoder.encode(UUID.randomUUID().toString());
  }

  @Override
  public Authentication authenticate(Authentication authentication) {
    String email = AccountInput.normalizeEmail(authentication.getName());
    String password = (String) authentication.getCredentials();
    if (!AccountInput.isComparablePassword(password)) {
      throw ApiFailure.invalidField("password", "Введите допустимый пароль");
    }

    User user = users.findByEmail(email).orElse(null);
    String hash = user == null ? dummyHash : user.getPasswordHash();
    if (!passwordEncoder.matches(password, hash) || user == null) {
      throw new ApiFailure(ApiError.INVALID_CREDENTIALS);
    }
    if (user.getStatus() == AccountStatus.PENDING) {
      throw new ApiFailure(ApiError.ACCOUNT_PENDING);
    }
    if (user.getStatus() == AccountStatus.BLOCKED) {
      throw new ApiFailure(ApiError.ACCOUNT_BLOCKED);
    }

    SessionPrincipal principal =
        new SessionPrincipal(user.getId(), user.getAuthVersion(), user.getRole());
    return UsernamePasswordAuthenticationToken.authenticated(principal, null,
        List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name())));
  }

  @Override
  public boolean supports(Class<?> authentication) {
    return UsernamePasswordAuthenticationToken.class.isAssignableFrom(authentication);
  }
}
