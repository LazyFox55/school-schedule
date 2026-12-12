package ru.school.schedule.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import ru.school.schedule.entity.User;
import ru.school.schedule.exception.ApiError;
import ru.school.schedule.exception.ApiFailure;
import ru.school.schedule.repository.UserRepository;

/** Проверяет выбор хеша и порядок проверки пароля и состояния. */
@ExtendWith(MockitoExtension.class)
class AccountAuthenticationProviderTest {
  @Mock private UserRepository users;
  @Mock private PasswordEncoder encoder;
  private AccountAuthenticationProvider provider;
  private final String password = UUID.randomUUID().toString();

  @BeforeEach
  void prepareProvider() {
    when(encoder.encode(anyString())).thenReturn("dummy-hash");
    provider = new AccountAuthenticationProvider(users, encoder);
  }

  @Test
  void unknownAddressStillPerformsPasswordComparison() {
    when(users.findByEmail("guest@example.test")).thenReturn(Optional.empty());
    assertFailure("GUEST@example.test", ApiError.INVALID_CREDENTIALS);
    verify(encoder).matches(password, "dummy-hash");
  }

  @Test
  void pendingStatusIsOnlyReturnedAfterPasswordComparisonSucceeds() {
    User pending = new User("guest@example.test", "stored-hash");
    when(users.findByEmail(pending.getEmail())).thenReturn(Optional.of(pending));
    assertFailure(pending.getEmail(), ApiError.INVALID_CREDENTIALS);
    verify(encoder).matches(password, "stored-hash");
    when(encoder.matches(password, "stored-hash")).thenReturn(true);
    assertFailure(pending.getEmail(), ApiError.ACCOUNT_PENDING);
  }

  private void assertFailure(String email, ApiError error) {
    assertThatThrownBy(() -> provider.authenticate(
        UsernamePasswordAuthenticationToken.unauthenticated(email, password)))
        .isInstanceOfSatisfying(ApiFailure.class, failure -> assertThat(failure.error()).isEqualTo(error));
  }
}
