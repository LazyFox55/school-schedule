package ru.school.schedule.repository;

import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ru.school.schedule.entity.AccountStatus;
import ru.school.schedule.entity.User;
import ru.school.schedule.entity.UserRole;

/** Запросы к учётным записям. */
public interface UserRepository extends JpaRepository<User, Long> {

  /**
   * Ищет аккаунт по точному каноническому адресу.
   *
   * @param email нормализованный адрес
   * @return найденный аккаунт
   */
  Optional<User> findByEmail(String email);

  /**
   * Проверяет сессию по актуальным полям, не загружая хеш пароля.
   *
   * @param id идентификатор аккаунта
   * @param status ожидаемое активное состояние
   * @param authVersion версия из сессии
   * @param role роль из сессии
   * @return найден ли действующий аккаунт с этими параметрами
   */
  boolean existsByIdAndStatusAndAuthVersionAndRole(
      long id, AccountStatus status, long authVersion, UserRole role);

  /**
   * Проверяет наличие аккаунта по адресу.
   *
   * @param email нормализованный адрес
   * @return существует ли адрес
   */
  boolean existsByEmail(String email);

  /**
   * Считает аккаунты в указанном состоянии с заданной ролью.
   *
   * @param status состояние
   * @param role роль
   * @return количество аккаунтов
   */
  long countByStatusAndRole(AccountStatus status, UserRole role);

  /**
   * Читает актуальную строку и удерживает блокировку до завершения транзакции.
   *
   * @param id идентификатор аккаунта
   * @return найденный аккаунт
   */
  @Query(value = "SELECT * FROM users WHERE id = :id FOR UPDATE", nativeQuery = true)
  Optional<User> findForUpdate(long id);

  /**
   * Сериализует административные изменения и создание первого администратора.
   *
   * @return служебное значение после получения транзакционной блокировки
   */
  @Query(value = "SELECT 1 FROM pg_advisory_xact_lock(73004, 1)", nativeQuery = true)
  int lockAdministration();

  /**
   * Выбирает страницу по заданным фильтрам.
   *
   * @param pattern шаблон поиска с экранированными символами LIKE
   * @param status состояние или null
   * @param role роль или null
   * @param unassigned отбирать только аккаунты без роли
   * @param pageable границы страницы и сортировка
   * @return страница учётных записей
   */
  @Query("""
      SELECT u FROM Account u
      WHERE u.email LIKE :pattern ESCAPE '!'
        AND (:status IS NULL OR u.status = :status)
        AND (:role IS NULL OR u.role = :role)
        AND (:unassigned = false OR u.role IS NULL)
      """)
  Page<User> findAccounts(
      String pattern, AccountStatus status, UserRole role, boolean unassigned, Pageable pageable);
}
