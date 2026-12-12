package ru.school.schedule.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.util.Objects;

/** Учётная запись с одним назначением и версией для отзыва сессий. */
@Entity(name = "Account")
@Table(name = "users")
public class User {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false, unique = true, length = 254, updatable = false)
  private String email;

  @Column(name = "password_hash", nullable = false, length = 100)
  private String passwordHash;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private AccountStatus status = AccountStatus.PENDING;

  @Enumerated(EnumType.STRING)
  @Column(length = 16)
  private UserRole role;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "student_id", unique = true)
  private Student student;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "teacher_id", unique = true)
  private Teacher teacher;

  @Column(name = "auth_version", nullable = false)
  private long authVersion;

  /** Создаёт объект для JPA. */
  protected User() {}

  /**
   * Создаёт неподтверждённую заявку.
   *
   * @param email канонический адрес электронной почты
   * @param passwordHash вычисленный BCrypt-хеш
   */
  public User(String email, String passwordHash) {
    this.email = email;
    this.passwordHash = passwordHash;
  }

  /**
   * Создаёт первого активного администратора.
   *
   * @param email канонический адрес электронной почты
   * @param passwordHash вычисленный BCrypt-хеш
   * @return новая учётная запись администратора
   */
  public static User administrator(String email, String passwordHash) {
    User user = new User(email, passwordHash);
    user.status = AccountStatus.ACTIVE;
    user.role = UserRole.ADMIN;
    return user;
  }

  /**
   * Возвращает идентификатор аккаунта.
   *
   * @return идентификатор аккаунта
   */
  public Long getId() {
    return id;
  }

  /**
   * Возвращает канонический адрес электронной почты.
   *
   * @return канонический адрес электронной почты
   */
  public String getEmail() {
    return email;
  }

  /**
   * Возвращает хеш для внутренней проверки пароля.
   *
   * @return хеш для внутренней проверки пароля
   */
  public String getPasswordHash() {
    return passwordHash;
  }

  /**
   * Возвращает текущее состояние аккаунта.
   *
   * @return текущее состояние аккаунта
   */
  public AccountStatus getStatus() {
    return status;
  }

  /**
   * Возвращает назначенная роль или null до подтверждения.
   *
   * @return назначенная роль или null до подтверждения
   */
  public UserRole getRole() {
    return role;
  }

  /**
   * Возвращает привязанная карточка ученика или null.
   *
   * @return привязанная карточка ученика или null
   */
  public Student getStudent() {
    return student;
  }

  /**
   * Возвращает привязанная карточка учителя или null.
   *
   * @return привязанная карточка учителя или null
   */
  public Teacher getTeacher() {
    return teacher;
  }

  /**
   * Возвращает текущая версия для проверки сессии.
   *
   * @return текущая версия для проверки сессии
   */
  public long getAuthVersion() {
    return authVersion;
  }

  /**
   * Сохраняет проверенное назначение и отзывает старые сессии при изменении.
   *
   * @param status новое состояние
   * @param role новая роль или null
   * @param student новая карточка ученика или null
   * @param teacher новая карточка учителя или null
   */
  public void assign(AccountStatus status, UserRole role, Student student, Teacher teacher) {
    if (this.status != status
        || this.role != role
        || !Objects.equals(idOf(this.student), idOf(student))
        || !Objects.equals(idOf(this.teacher), idOf(teacher))) {
      this.status = status;
      this.role = role;
      this.student = student;
      this.teacher = teacher;
      authVersion++;
    }
  }

  /**
   * Заменяет хеш пароля и отзывает старые сессии.
   *
   * @param passwordHash новый BCrypt-хеш
   */
  public void changePassword(String passwordHash) {
    this.passwordHash = passwordHash;
    authVersion++;
  }

  private static Long idOf(Student student) {
    return student == null ? null : student.getId();
  }

  private static Long idOf(Teacher teacher) {
    return teacher == null ? null : teacher.getId();
  }
}
