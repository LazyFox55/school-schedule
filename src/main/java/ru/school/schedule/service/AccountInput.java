package ru.school.schedule.service;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Pattern;
import ru.school.schedule.exception.ApiFailure;

/** Валидация адреса и ограничения BCrypt для учётных данных. */
public final class AccountInput {
  private static final String ATOM = "[a-z0-9!#$%&'*+/=?^_`{|}~-]+";
  private static final String LABEL = "[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?";
  private static final Pattern EMAIL =
      Pattern.compile(ATOM + "(?:[.]" + ATOM + ")*@" + LABEL + "(?:[.]" + LABEL + ")+");

  private AccountInput() {}

  /**
   * Нормализует допустимый адрес с помощью Locale.ROOT.
   *
   * @param input введённый адрес
   * @return адрес в канонической форме
   */
  public static String normalizeEmail(String input) {
    if (input == null) {
      throw invalidEmail();
    }
    String trimmed = input.strip();
    if (trimmed.length() > 254 || !StandardCharsets.US_ASCII.newEncoder().canEncode(trimmed)) {
      throw invalidEmail();
    }
    String email = trimmed.toLowerCase(Locale.ROOT);
    if (email.indexOf('@') > 64 || !EMAIL.matcher(email).matches()) {
      throw invalidEmail();
    }
    return email;
  }

  /**
   * Проверяет новый пароль без обрезки и нормализации.
   *
   * @param password пароль
   * @param field имя поля запроса
   */
  public static void validateNewPassword(String password, String field) {
    if (!isComparablePassword(password) || password.codePointCount(0, password.length()) < 12) {
      throw ApiFailure.invalidField(field, "Введите не менее 12 символов и не более 72 байт UTF-8");
    }
  }

  /**
   * Проверяет, что BCrypt может безопасно сравнить пароль.
   *
   * @param password пароль из запроса
   * @return true, если пароль непуст и укладывается в предел BCrypt
   */
  public static boolean isComparablePassword(String password) {
    return password != null
        && !password.isEmpty()
        && StandardCharsets.UTF_8.newEncoder().canEncode(password)
        && password.getBytes(StandardCharsets.UTF_8).length <= 72;
  }

  private static ApiFailure invalidEmail() {
    return ApiFailure.invalidField("email", "Введите корректный адрес электронной почты");
  }
}
