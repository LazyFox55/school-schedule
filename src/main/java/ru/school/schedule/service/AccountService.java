package ru.school.schedule.service;

import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import ru.school.schedule.dto.AccountDtos.AccountUpdate;
import ru.school.schedule.dto.AccountDtos.Accounts;
import ru.school.schedule.dto.AccountDtos.Credentials;
import ru.school.schedule.dto.AccountDtos.PasswordChange;
import ru.school.schedule.dto.AccountDtos.Profile;
import ru.school.schedule.dto.AccountDtos.StudentProfile;
import ru.school.schedule.dto.AccountDtos.TeacherProfile;
import ru.school.schedule.dto.AccountDtos.UserAdmin;
import ru.school.schedule.entity.AccountStatus;
import ru.school.schedule.entity.Student;
import ru.school.schedule.entity.Teacher;
import ru.school.schedule.entity.User;
import ru.school.schedule.entity.UserRole;
import ru.school.schedule.exception.ApiError;
import ru.school.schedule.exception.ApiFailure;
import ru.school.schedule.repository.StudentRepository;
import ru.school.schedule.repository.TeacherRepository;
import ru.school.schedule.repository.UserRepository;
import ru.school.schedule.security.SessionPrincipal;

/** Управляет заявками, назначениями и сменой пароля. */
@Service
public class AccountService {
  private static final Set<String> SORT_FIELDS = Set.of("email", "status", "role", "id");

  private final UserRepository users;
  private final StudentRepository students;
  private final TeacherRepository teachers;
  private final PasswordEncoder passwordEncoder;

  /**
   * Связывает операции с репозиториями и BCrypt.
   *
   * @param users репозиторий аккаунтов
   * @param students репозиторий учеников
   * @param teachers репозиторий учителей
   * @param passwordEncoder кодировщик паролей
   */
  public AccountService(UserRepository users, StudentRepository students,
      TeacherRepository teachers, PasswordEncoder passwordEncoder) {
    this.users = users;
    this.students = students;
    this.teachers = teachers;
    this.passwordEncoder = passwordEncoder;
  }

  /**
   * Регистрирует заявку без роли и привязок.
   *
   * @param request адрес и пароль
   * @return представление созданного аккаунта
   */
  @Transactional
  public UserAdmin register(Credentials request) {
    String email = AccountInput.normalizeEmail(request.email());
    AccountInput.validateNewPassword(request.password(), "password");
    return toAdmin(save(new User(email, passwordEncoder.encode(request.password()))));
  }

  /**
   * Возвращает страницу аккаунтов для администратора.
   *
   * @param query фрагмент адреса
   * @param status фильтр по состоянию
   * @param roleFilter роль или UNASSIGNED
   * @param page номер страницы
   * @param size размер
   * @param sort порядок сортировки
   * @return страница записей
   */
  @Transactional(readOnly = true)
  public Accounts list(String query, AccountStatus status, String roleFilter, int page, int size,
      String sort) {
    String text = query.strip().toLowerCase(Locale.ROOT);
    String[] order = sort.split(",", -1);
    if (page < 0 || page > 10000 || size < 1 || size > 100
        || text.codePointCount(0, text.length()) > 100
        || order.length != 2 || !SORT_FIELDS.contains(order[0])
        || (!order[1].equals("asc") && !order[1].equals("desc"))) {
      throw new ApiFailure(ApiError.INVALID_QUERY);
    }
    boolean unassigned = "UNASSIGNED".equals(roleFilter);
    UserRole role = parseRole(roleFilter, unassigned);
    Sort ordering = Sort.by(Sort.Direction.fromString(order[1]), order[0]);
    if (!order[0].equals("id")) {
      ordering = ordering.and(Sort.by("id"));
    }
    String pattern = "%" + text.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
    Page<User> matches =
        users.findAccounts(pattern, status, role, unassigned, PageRequest.of(page, size, ordering));
    return new Accounts(matches.getContent().stream().map(AccountService::toAdmin).toList(),
        page, size, matches.getTotalElements(), matches.getTotalPages());
  }

  /**
   * Возвращает административную карточку аккаунта.
   *
   * @param id идентификатор
   * @return карточка без технических и секретных полей
   */
  @Transactional(readOnly = true)
  public UserAdmin get(long id) {
    return toAdmin(users.findById(id).orElseThrow(() -> new ApiFailure(ApiError.NOT_FOUND)));
  }

  /**
   * Проверяет полномочия и обновляет состояние и назначение аккаунта.
   *
   * @param actor сессия администратора
   * @param id идентификатор изменяемого аккаунта
   * @param update новое состояние, роль и привязки
   * @return итоговая карточка
   */
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public UserAdmin update(SessionPrincipal actor, long id, AccountUpdate update) {
    users.lockAdministration();
    boolean editingSelf = id == actor.userId();
    User administrator = (editingSelf ? users.findForUpdate(id) : users.findById(actor.userId()))
        .filter(actor::isCurrent)
        .orElseThrow(() -> new ApiFailure(ApiError.AUTH_REQUIRED));
    if (administrator.getRole() != UserRole.ADMIN) {
      throw new ApiFailure(ApiError.ACCESS_DENIED);
    }

    User target = editingSelf ? administrator
        : users.findForUpdate(id).orElseThrow(() -> new ApiFailure(ApiError.NOT_FOUND));
    checkTransition(target, update);
    if (target.getStatus() == AccountStatus.ACTIVE && target.getRole() == UserRole.ADMIN
        && (update.status() != AccountStatus.ACTIVE || update.role() != UserRole.ADMIN)
        && users.countByStatusAndRole(AccountStatus.ACTIVE, UserRole.ADMIN) == 1) {
      throw new ApiFailure(ApiError.LAST_ACTIVE_ADMIN);
    }
    Student student = update.studentId() == null ? null : students.findById(update.studentId())
        .orElseThrow(() -> new ApiFailure(ApiError.INVALID_REFERENCE));
    Teacher teacher = update.teacherId() == null ? null : teachers.findById(update.teacherId())
        .orElseThrow(() -> new ApiFailure(ApiError.INVALID_REFERENCE));
    target.assign(update.status(), update.role(), student, teacher);
    return toAdmin(save(target));
  }

  /**
   * Возвращает собственные данные текущего пользователя.
   *
   * @param principal действующая сессия
   * @return личный профиль
   */
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Profile profile(SessionPrincipal principal) {
    User user = users.findById(principal.userId())
        .filter(principal::isCurrent)
        .orElseThrow(() -> new ApiFailure(ApiError.AUTH_REQUIRED));
    Student student = user.getStudent();
    Teacher teacher = user.getTeacher();
    StudentProfile studentProfile = student == null ? null : new StudentProfile(
        student.getFullName(), student.getSchoolClass().getCode(), student.getSubgroupNumber());
    TeacherProfile teacherProfile =
        teacher == null ? null : new TeacherProfile(teacher.getFullName());
    return new Profile(user.getEmail(), user.getRole(), studentProfile, teacherProfile);
  }

  /**
   * Меняет пароль под блокировкой аккаунта и увеличивает версию сессий.
   *
   * @param principal действующая сессия
   * @param request действующий и новый пароли
   */
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public void changePassword(SessionPrincipal principal, PasswordChange request) {
    User user = users.findForUpdate(principal.userId())
        .filter(principal::isCurrent)
        .orElseThrow(() -> new ApiFailure(ApiError.AUTH_REQUIRED));
    if (!AccountInput.isComparablePassword(request.currentPassword())
        || !passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
      throw new ApiFailure(ApiError.INVALID_CURRENT_PASSWORD);
    }
    AccountInput.validateNewPassword(request.newPassword(), "newPassword");
    user.changePassword(passwordEncoder.encode(request.newPassword()));
  }

  /**
   * Создаёт первого администратора после явного разрешения.
   *
   * @param enabled разрешение начальной настройки
   * @param inputEmail адрес администратора
   * @param password начальный пароль
   * @return true, если создан новый аккаунт
   */
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public boolean bootstrap(boolean enabled, String inputEmail, String password) {
    if (!enabled) {
      return false;
    }
    users.lockAdministration();
    if (users.countByStatusAndRole(AccountStatus.ACTIVE, UserRole.ADMIN) > 0) {
      return false;
    }
    String email = AccountInput.normalizeEmail(inputEmail);
    AccountInput.validateNewPassword(password, "password");
    if (users.existsByEmail(email)) {
      throw new ApiFailure(ApiError.EMAIL_TAKEN);
    }
    save(User.administrator(email, passwordEncoder.encode(password)));
    return true;
  }

  private User save(User user) {
    try {
      return users.saveAndFlush(user);
    } catch (DataIntegrityViolationException failure) {
      for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
        if (cause instanceof ConstraintViolationException constraint) {
          String name = constraint.getConstraintName();
          if ("uq_users_email".equals(name)) {
            throw new ApiFailure(ApiError.EMAIL_TAKEN);
          }
          if ("uq_users_student".equals(name) || "uq_users_teacher".equals(name)) {
            throw new ApiFailure(ApiError.PROFILE_ALREADY_LINKED);
          }
          if ("23503".equals(constraint.getSQLState())) {
            throw new ApiFailure(ApiError.REFERENCE_CHANGED);
          }
        }
      }
      throw failure;
    }
  }

  private static void checkTransition(User target, AccountUpdate update) {
    AccountStatus before = target.getStatus();
    AccountStatus next = update.status();
    UserRole role = update.role();
    if ((next == AccountStatus.ACTIVE && role == null)
        || (next == AccountStatus.PENDING && (role != null || before == AccountStatus.ACTIVE
            || (before == AccountStatus.BLOCKED && target.getRole() != null)))) {
      throw new ApiFailure(ApiError.INVALID_ACCOUNT_TRANSITION);
    }

    if ((role == UserRole.STUDENT) != (update.studentId() != null)
        || (role == UserRole.TEACHER) != (update.teacherId() != null)) {
      throw new ApiFailure(ApiError.INVALID_REFERENCE);
    }
    if (next == AccountStatus.BLOCKED && before != AccountStatus.BLOCKED
        && (role != target.getRole()
            || !Objects.equals(update.studentId(), studentId(target))
            || !Objects.equals(update.teacherId(), teacherId(target)))) {
      throw new ApiFailure(ApiError.INVALID_ACCOUNT_TRANSITION);
    }
  }

  private static UserRole parseRole(String role, boolean unassigned) {
    if (role == null || unassigned) {
      return null;
    }
    try {
      return UserRole.valueOf(role);
    } catch (IllegalArgumentException ex) {
      throw new ApiFailure(ApiError.INVALID_QUERY);
    }
  }

  private static UserAdmin toAdmin(User user) {
    return new UserAdmin(user.getId(), user.getEmail(), user.getStatus(), user.getRole(),
        studentId(user), teacherId(user));
  }

  private static Long studentId(User user) {
    return user.getStudent() == null ? null : user.getStudent().getId();
  }

  private static Long teacherId(User user) {
    return user.getTeacher() == null ? null : user.getTeacher().getId();
  }
}
