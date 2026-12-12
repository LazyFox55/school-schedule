package db.demo;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import ru.school.schedule.exception.ApiFailure;
import ru.school.schedule.service.AccountInput;

/** Загружает воспроизводимое расписание и справочники только демонстрационной БД. */
public class V2_1__load_demo_data extends BaseJavaMigration {
  private static final Set<Integer> SPLIT_CLASSES = Set.of(12, 14, 16);
  private static final List<String> SUBJECTS = List.of(
      "Математика", "Русский язык", "Английский язык", "Литература", "История", "География",
      "Биология", "Физика", "Химия", "Информатика", "Обществознание", "Музыка", "Изобразительное искусство",
      "Физическая культура", "Труд", "Окружающий мир", "Алгебра", "Геометрия");
  private static final List<String> SURNAMES = List.of(
      "Белов", "Волков", "Голубев", "Данилов", "Егоров", "Зайцев", "Ильин", "Казаков", "Крылов",
      "Лебедев", "Морозов", "Новиков", "Орлов", "Петров", "Романов", "Соколов", "Тихонов",
      "Фомин", "Харитонов", "Цветков", "Шаров", "Яковлев");
  private static final List<String> FIRST_NAMES = List.of(
      "Анна", "Иван", "Вера", "Артём", "Дарья", "Михаил", "Ирина", "Павел", "Кира", "Роман",
      "Лилия", "Никита", "Мария", "Олег", "Нина", "Сергей", "Ольга", "Тимур", "Юлия", "Юрий");
  private static final List<String> PATRONYMICS = List.of(
      "Андреев", "Алексеев", "Викторов", "Ильич", "Михайлов", "Олегов");

  /**
   * Заполняет пустые предметные таблицы через соединение Flyway.
   *
   * @param context подключение и закрытые параметры демонстрационного запуска
   * @throws SQLException при нарушении согласованной схемы или связей
   */
  @Override
  public void migrate(Context context) throws SQLException {
    Map<String, String> parameters = context.getConfiguration().getPlaceholders();
    BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder(10);
    String admin = hash(parameters, "demoAdminPassword", bcrypt);
    String student = hash(parameters, "demoStudentPassword", bcrypt);
    String teacher = hash(parameters, "demoTeacherPassword", bcrypt);
    String pending = requirePassword(parameters, "demoPendingPassword");

    Connection connection = context.getConnection();
    checkEmpty(connection);
    List<Long> classes = new ArrayList<>();
    List<Long> teachers = new ArrayList<>();
    List<Long> subjects = new ArrayList<>();
    List<Long> classrooms = new ArrayList<>();

    long studentInNineA = seedClasses(connection, classes);
    for (int i = 0; i < 25; i++) {
      teachers.add(insertId(connection, "INSERT INTO teachers(full_name) VALUES (?) RETURNING id",
          fullName(500 + i)));
    }
    for (String name : SUBJECTS) {
      subjects.add(insertId(connection, "INSERT INTO subjects(name) VALUES (?) RETURNING id", name));
    }
    for (int i = 0; i < 30; i++) {
      classrooms.add(insertId(connection, "INSERT INTO classrooms(code) VALUES (?) RETURNING id",
          Integer.toString(101 + i)));
    }

    seedLessons(connection, classes, teachers, subjects, classrooms);
    insertUser(connection, "admin@example.test", admin, "ACTIVE", "ADMIN", null, null);
    insertUser(connection, "student@example.test", student, "ACTIVE", "STUDENT", studentInNineA, null);
    insertUser(connection, "teacher@example.test", teacher, "ACTIVE", "TEACHER", null, teachers.get(20));
    for (int i = 1; i <= 3; i++) {
      insertUser(connection, "pending" + i + "@example.test", bcrypt.encode(pending),
          "PENDING", null, null, null);
    }
  }

  private static long seedClasses(Connection connection, List<Long> classes) throws SQLException {
    long studentInNineA = 0;
    for (int index = 0; index < 22; index++) {
      String code = (index / 2 + 1) + (index % 2 == 0 ? "А" : "Б");
      long classId = insertId(connection,
          "INSERT INTO school_classes(code) VALUES (?) RETURNING id", code);
      classes.add(classId);
      boolean split = SPLIT_CLASSES.contains(index);
      if (split) {
        execute(connection, "INSERT INTO subgroups(class_id, number) VALUES (?, 1), (?, 2)",
            classId, classId);
      }
      for (int pupil = 0; pupil < 20; pupil++) {
        Integer subgroup = split ? 1 + pupil / 10 : null;
        long studentId = insertId(connection, """
            INSERT INTO students(full_name, class_id, subgroup_number)
            VALUES (?, ?, ?) RETURNING id
            """, fullName(index * 20 + pupil), classId, subgroup);
        if (index == 16 && pupil == 0) {
          studentInNineA = studentId;
        }
      }
    }
    return studentInNineA;
  }

  private static void seedLessons(Connection connection, List<Long> classes, List<Long> teachers,
      List<Long> subjects, List<Long> rooms) throws SQLException {
    try (PreparedStatement insert = connection.prepareStatement("""
        INSERT INTO lessons(weekday, lesson_slot_number, class_id, subgroup_number,
            subject_id, teacher_id, classroom_id)
        VALUES (?, ?, ?, ?, ?, ?, ?)
        """)) {
      for (int slot = 0; slot < 30; slot++) {
        boolean[] busyTeachers = new boolean[teachers.size()];
        for (int index = 0; index < classes.size(); index++) {
          if (slot == 29 && index == 16) {
            continue;
          }
          int teacher = (index + slot) % teachers.size();
          Integer subgroup = slot == 11 && SPLIT_CLASSES.contains(index) ? 1 : null;
          addLesson(insert, slot, classes.get(index), subgroup, subjects.get(teacher % 18),
              teachers.get(teacher), rooms.get(index));
          busyTeachers[teacher] = true;
        }
        if (slot == 11) {
          int room = 22;
          int teacher = 0;
          for (int index : SPLIT_CLASSES.stream().sorted().toList()) {
            while (busyTeachers[teacher]) {
              teacher++;
            }
            addLesson(insert, slot, classes.get(index), 2, subjects.get(teacher % 18),
                teachers.get(teacher), rooms.get(room));
            teacher++;
            room++;
          }
        }
      }
      insert.executeBatch();
    }
  }

  private static void addLesson(PreparedStatement insert, int slot, long classId, Integer subgroup,
      long subject, long teacher, long room) throws SQLException {
    bind(insert, slot / 6 + 1, slot % 6 + 1, classId, subgroup, subject, teacher, room);
    insert.addBatch();
  }

  private static void insertUser(Connection connection, String email, String hash, String status,
      String role, Long student, Long teacher) throws SQLException {
    execute(connection, """
        INSERT INTO users(email, password_hash, status, role, student_id, teacher_id)
        VALUES (?, ?, ?, ?, ?, ?)
        """, email, hash, status, role, student, teacher);
  }

  private static String hash(Map<String, String> params, String key, BCryptPasswordEncoder bcrypt) {
    return bcrypt.encode(requirePassword(params, key));
  }

  private static String requirePassword(Map<String, String> params, String key) {
    String value = params.get(key);
    try {
      AccountInput.validateNewPassword(value, key);
      return value;
    } catch (ApiFailure failure) {
      throw new IllegalStateException("Отсутствует или недопустим пароль демоаккаунта: " + key);
    }
  }

  private static String fullName(int index) {
    int first = index % FIRST_NAMES.size();
    boolean female = first % 2 == 0;
    String surname = SURNAMES.get((index + index / 20) % SURNAMES.size());
    String stem = PATRONYMICS.get((index + index / 22) % PATRONYMICS.size());
    String patronymic = stem.equals("Ильич") ? (female ? "Ильинична" : "Ильич")
        : stem + (female ? "на" : "ич");
    return surname + (female ? "а" : "") + " " + FIRST_NAMES.get(first) + " " + patronymic;
  }

  private static void checkEmpty(Connection connection) throws SQLException {
    try (var statement = connection.createStatement();
        var rows = statement.executeQuery("""
            SELECT NOT (
                EXISTS (SELECT 1 FROM users) OR EXISTS (SELECT 1 FROM school_classes)
                OR EXISTS (SELECT 1 FROM students) OR EXISTS (SELECT 1 FROM subgroups)
                OR EXISTS (SELECT 1 FROM teachers) OR EXISTS (SELECT 1 FROM classrooms)
                OR EXISTS (SELECT 1 FROM lessons) OR EXISTS (SELECT 1 FROM subjects)
            )
            """)) {
      if (!rows.next() || !rows.getBoolean(1)) {
        throw new IllegalStateException("Для первого демонаполнения нужна пустая демонстрационная БД");
      }
    }
  }

  private static long insertId(Connection connection, String sql, Object... values)
      throws SQLException {
    try (PreparedStatement statement = connection.prepareStatement(sql)) {
      bind(statement, values);
      try (var result = statement.executeQuery()) {
        result.next();
        return result.getLong(1);
      }
    }
  }

  private static void execute(Connection connection, String sql, Object... values)
      throws SQLException {
    try (PreparedStatement statement = connection.prepareStatement(sql)) {
      bind(statement, values);
      statement.executeUpdate();
    }
  }

  private static void bind(PreparedStatement statement, Object... values) throws SQLException {
    for (int index = 0; index < values.length; index++) {
      statement.setObject(index + 1, values[index]);
    }
  }
}
