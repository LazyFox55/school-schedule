package ru.school.schedule.security;

import java.io.Serializable;
import ru.school.schedule.entity.AccountStatus;
import ru.school.schedule.entity.User;
import ru.school.schedule.entity.UserRole;

/**
 * Данные аутентификации, сохраняемые в HTTP-сессии.
 *
 * @param userId идентификатор аккаунта
 * @param authVersion версия на момент входа
 * @param role роль на момент входа
 */
public record SessionPrincipal(long userId, long authVersion, UserRole role)
    implements Serializable {

  /**
   * Сверяет сессию с текущим состоянием аккаунта.
   *
   * @param user учётная запись из БД
   * @return является ли сессия действующей
   */
  public boolean isCurrent(User user) {
    return user.getId() == userId
        && user.getStatus() == AccountStatus.ACTIVE
        && user.getAuthVersion() == authVersion
        && user.getRole() == role;
  }
}
