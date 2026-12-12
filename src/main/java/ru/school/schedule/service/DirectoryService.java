package ru.school.schedule.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import ru.school.schedule.dto.DirectoryDtos.CodeEntry;
import ru.school.schedule.dto.DirectoryDtos.CodeInput;
import ru.school.schedule.dto.DirectoryDtos.DirectoryPage;
import ru.school.schedule.dto.DirectoryDtos.StudentEntry;
import ru.school.schedule.dto.DirectoryDtos.StudentInput;
import ru.school.schedule.dto.DirectoryDtos.SubgroupEntry;
import ru.school.schedule.dto.DirectoryDtos.Subgroups;
import ru.school.schedule.dto.DirectoryDtos.SubjectEntry;
import ru.school.schedule.dto.DirectoryDtos.SubjectInput;
import ru.school.schedule.dto.DirectoryDtos.TeacherEntry;
import ru.school.schedule.dto.DirectoryDtos.TeacherInput;
import ru.school.schedule.entity.Classroom;
import ru.school.schedule.entity.SchoolClass;
import ru.school.schedule.entity.Student;
import ru.school.schedule.entity.Subgroup;
import ru.school.schedule.entity.SubgroupId;
import ru.school.schedule.entity.Subject;
import ru.school.schedule.entity.Teacher;
import ru.school.schedule.exception.ApiError;
import ru.school.schedule.exception.ApiFailure;
import ru.school.schedule.repository.ClassroomRepository;
import ru.school.schedule.repository.DirectoryRepository;
import ru.school.schedule.repository.SchoolClassRepository;
import ru.school.schedule.repository.StudentRepository;
import ru.school.schedule.repository.SubgroupRepository;
import ru.school.schedule.repository.SubjectRepository;
import ru.school.schedule.repository.TeacherRepository;

/** Выполняет операции справочников и управляет парой подгрупп в транзакции. */
@Service
public class DirectoryService {
  private static final Map<String, String> CODE_SORT = Map.of("code", "code", "id", "id");
  private final SchoolClassRepository schoolClasses;
  private final SubgroupRepository subgroups;
  private final Catalog<Student, StudentInput, StudentEntry> students;
  private final Catalog<Teacher, TeacherInput, TeacherEntry> teachers;
  private final Catalog<SchoolClass, CodeInput, CodeEntry> classes;
  private final Catalog<Subject, SubjectInput, SubjectEntry> subjects;
  private final Catalog<Classroom, CodeInput, CodeEntry> classrooms;

  /**
   * Связывает операции каждого справочника с его моделью и валидацией.
   *
   * @param students репозиторий учеников
   * @param teachers репозиторий учителей
   * @param schoolClasses репозиторий классов
   * @param subgroups репозиторий подгрупп
   * @param subjects репозиторий предметов
   * @param classrooms репозиторий кабинетов
   */
  public DirectoryService(StudentRepository students, TeacherRepository teachers,
      SchoolClassRepository schoolClasses, SubgroupRepository subgroups,
      SubjectRepository subjects, ClassroomRepository classrooms) {
    this.schoolClasses = schoolClasses;
    this.subgroups = subgroups;
    this.students = new Catalog<>(students, "fullName",
        Map.of("fullName", "fullName", "classId", "schoolClass.id",
            "subgroupNumber", "subgroupNumber", "id", "id"),
        input -> new Student(fullName(input.fullName()), assignment(input), input.subgroupNumber()),
        (student, input) -> student.update(
            fullName(input.fullName()), assignment(input), input.subgroupNumber()),
        student -> new StudentEntry(student.getId(), student.getFullName(),
            student.getSchoolClass().getId(), student.getSubgroupNumber()));
    this.teachers = new Catalog<>(teachers, "fullName", Map.of("fullName", "fullName", "id", "id"),
        input -> new Teacher(fullName(input.fullName())),
        (teacher, input) -> teacher.rename(fullName(input.fullName())),
        teacher -> new TeacherEntry(teacher.getId(), teacher.getFullName()));
    this.classes = new Catalog<>(schoolClasses, "code", CODE_SORT,
        input -> new SchoolClass(code(input.code())),
        (schoolClass, input) -> schoolClass.rename(code(input.code())),
        schoolClass -> new CodeEntry(schoolClass.getId(), schoolClass.getCode()));
    this.subjects = new Catalog<>(subjects, "name", Map.of("name", "name", "id", "id"),
        input -> new Subject(subjectName(input.name())),
        (subject, input) -> subject.rename(subjectName(input.name())),
        subject -> new SubjectEntry(subject.getId(), subject.getName()));
    this.classrooms = new Catalog<>(classrooms, "code", CODE_SORT,
        input -> new Classroom(code(input.code())),
        (classroom, input) -> classroom.rename(code(input.code())),
        classroom -> new CodeEntry(classroom.getId(), classroom.getCode()));
  }

  /**
   * Возвращает типизированный справочник учеников.
   *
   * @return типизированный справочник учеников
   */
  public Catalog<Student, StudentInput, StudentEntry> students() {
    return students;
  }

  /**
   * Возвращает типизированный справочник учителей.
   *
   * @return типизированный справочник учителей
   */
  public Catalog<Teacher, TeacherInput, TeacherEntry> teachers() {
    return teachers;
  }

  /**
   * Возвращает типизированный справочник классов.
   *
   * @return типизированный справочник классов
   */
  public Catalog<SchoolClass, CodeInput, CodeEntry> classes() {
    return classes;
  }

  /**
   * Возвращает типизированный справочник предметов.
   *
   * @return типизированный справочник предметов
   */
  public Catalog<Subject, SubjectInput, SubjectEntry> subjects() {
    return subjects;
  }

  /**
   * Возвращает типизированный справочник кабинетов.
   *
   * @return типизированный справочник кабинетов
   */
  public Catalog<Classroom, CodeInput, CodeEntry> classrooms() {
    return classrooms;
  }

  /**
   * Ищет записи справочника с сортировкой и пагинацией в PostgreSQL.
   *
   * @param <E> тип сущности
   * @param <O> тип строки в ответе
   * @param catalog правила справочника
   * @param q фрагмент для поиска
   * @param page номер страницы
   * @param size размер страницы
   * @param sort поле и направление
   * @return страница строк
   */
  @Transactional(readOnly = true)
  public <E, O> DirectoryPage<O> list(
      Catalog<E, ?, O> catalog, String q, int page, int size, String sort) {
    return search(catalog, q, page, size, sort, Specification.unrestricted());
  }

  /**
   * Ищет учеников с необязательными фильтрами класса и подгруппы.
   *
   * @param q фрагмент ФИО
   * @param page номер страницы
   * @param size размер страницы
   * @param sort поле и направление
   * @param classId идентификатор класса
   * @param subgroup значение 1, 2 или NONE
   * @return страница учеников
   */
  @Transactional(readOnly = true)
  public DirectoryPage<StudentEntry> listStudents(
      String q, int page, int size, String sort, Long classId, String subgroup) {
    if ((classId != null && classId <= 0) || (subgroup != null && classId == null)
        || (subgroup != null && !List.of("1", "2", "NONE").contains(subgroup))) {
      throw new ApiFailure(ApiError.INVALID_QUERY);
    }
    Specification<Student> filters = Specification.unrestricted();
    if (classId != null) {
      filters = filters.and((root, query, cb) -> cb.equal(root.get("schoolClass").get("id"), classId));
    }
    if ("NONE".equals(subgroup)) {
      filters = filters.and((root, query, cb) -> root.get("subgroupNumber").isNull());
    } else if (subgroup != null) {
      short number = Short.parseShort(subgroup);
      filters = filters.and((root, query, cb) -> cb.equal(root.get("subgroupNumber"), number));
    }
    return search(students, q, page, size, sort, filters);
  }

  /**
   * Читает одну карточку.
   *
   * @param <E> тип сущности
   * @param <O> тип строки в ответе
   * @param catalog правила справочника
   * @param id идентификатор записи
   * @return карточка из справочника
   */
  @Transactional(readOnly = true)
  public <E, O> O get(Catalog<E, ?, O> catalog, long id) {
    return catalog.output().apply(find(catalog, id));
  }

  /**
   * Добавляет новую запись.
   *
   * @param <E> тип сущности
   * @param <I> тип запроса
   * @param <O> тип ответа
   * @param catalog правила справочника
   * @param input поля новой записи
   * @return сохранённая карточка
   */
  @Transactional
  public <E, I, O> O create(Catalog<E, I, O> catalog, I input) {
    E entity = catalog.create().apply(input);
    return write(() -> catalog.output().apply(catalog.repository().saveAndFlush(entity)), false);
  }

  /**
   * Полностью обновляет запись. Для ученика класс и подгруппа сохраняются вместе.
   *
   * @param <E> тип сущности
   * @param <I> тип запроса
   * @param <O> тип ответа
   * @param catalog правила справочника
   * @param id идентификатор записи
   * @param input новые значения
   * @return обновлённая карточка
   */
  @Transactional
  public <E, I, O> O update(Catalog<E, I, O> catalog, long id, I input) {
    E entity = find(catalog, id);
    catalog.update().accept(entity, input);
    return write(() -> {
      catalog.repository().flush();
      return catalog.output().apply(entity);
    }, false);
  }

  /**
   * Удаляет запись, если на неё нет ссылок.
   *
   * @param <E> тип сущности
   * @param catalog правила справочника
   * @param id идентификатор записи
   */
  @Transactional
  public <E> void delete(Catalog<E, ?, ?> catalog, long id) {
    E entity = find(catalog, id);
    write(() -> {
      catalog.repository().delete(entity);
      catalog.repository().flush();
      return null;
    }, true);
  }

  /**
   * Читает состояние подгрупп класса.
   *
   * @param classId идентификатор класса
   * @return состояние пары
   */
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Subgroups subgroups(long classId) {
    find(classes, classId);
    return subgroupResponse(classId, subgroups.findForClass(classId));
  }

  /**
   * Целиком включает или отключает пару подгрупп.
   *
   * @param classId идентификатор класса
   * @param enabled новое состояние
   * @return состояние пары после операции
   */
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public Subgroups setSubgroups(long classId, Boolean enabled) {
    positiveId(classId);
    if (enabled == null) {
      throw ApiFailure.invalidField("enabled", "Укажите true или false");
    }
    SchoolClass schoolClass = schoolClasses.lockForSubgroups(classId)
        .orElseThrow(() -> new ApiFailure(ApiError.NOT_FOUND));
    List<Subgroup> present = subgroups.findForClass(classId);
    return write(() -> {
      if (enabled) {
        List<Subgroup> result = new ArrayList<>(present);
        for (short number = 1; number <= 2; number++) {
          short candidate = number;
          if (present.stream().noneMatch(group -> group.getNumber() == candidate)) {
            result.add(subgroups.saveAndFlush(new Subgroup(schoolClass, number)));
          }
        }
        return subgroupResponse(classId, result);
      }
      for (Subgroup group : present) {
        subgroups.delete(group);
        subgroups.flush();
      }
      return subgroupResponse(classId, List.of());
    }, !enabled);
  }

  private static Subgroups subgroupResponse(long classId, List<Subgroup> groups) {
    if (groups.size() == 1) {
      throw new IllegalStateException("Неполная пара подгрупп");
    }
    List<SubgroupEntry> entries = groups.stream()
        .map(Subgroup::getNumber).sorted()
        .map(number -> new SubgroupEntry(number, "Подгруппа " + number)).toList();
    return new Subgroups(classId, !entries.isEmpty(), entries);
  }

  private SchoolClass assignment(StudentInput input) {
    if (input.classId() == null || input.classId() <= 0) {
      throw ApiFailure.invalidField("classId", "Укажите положительный идентификатор класса");
    }
    Short number = input.subgroupNumber();
    if (number != null && number != 1 && number != 2) {
      throw ApiFailure.invalidField("subgroupNumber", "Укажите 1, 2 или null");
    }
    SchoolClass schoolClass = schoolClasses.findById(input.classId())
        .orElseThrow(() -> new ApiFailure(ApiError.INVALID_REFERENCE));
    if (number != null && !subgroups.existsById(new SubgroupId(input.classId(), number))) {
      throw new ApiFailure(ApiError.INVALID_REFERENCE);
    }
    return schoolClass;
  }

  private static <E, O> DirectoryPage<O> search(
      Catalog<E, ?, O> catalog, String q, int page, int size, String sort, Specification<E> filters) {
    String text = q.strip();
    String[] order = sort.split(",", -1);
    if (page < 0 || page > 10000 || size < 1 || size > 100
        || text.codePointCount(0, text.length()) > 100
        || order.length != 2 || !catalog.sortFields().containsKey(order[0])
        || (!order[1].equals("asc") && !order[1].equals("desc"))) {
      throw new ApiFailure(ApiError.INVALID_QUERY);
    }
    Sort ordering = Sort.by(Sort.Direction.fromString(order[1]), catalog.sortFields().get(order[0]));
    if (!order[0].equals("id")) {
      ordering = ordering.and(Sort.by("id"));
    }
    if (!text.isEmpty()) {
      String pattern = "%" + text.toLowerCase(Locale.ROOT)
          .replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
      filters = filters.and((root, query, cb) ->
          cb.like(cb.lower(root.get(catalog.searchField())), pattern, '!'));
    }
    Pageable pageable = PageRequest.of(page, size, ordering);
    Page<E> result = catalog.repository().findAll(filters, pageable);
    return new DirectoryPage<>(result.getContent().stream().map(catalog.output()).toList(),
        page, size, result.getTotalElements(), result.getTotalPages());
  }

  private static <E> E find(Catalog<E, ?, ?> catalog, long id) {
    positiveId(id);
    return catalog.repository().findById(id).orElseThrow(() -> new ApiFailure(ApiError.NOT_FOUND));
  }

  private static void positiveId(long id) {
    if (id <= 0) {
      throw new ApiFailure(ApiError.INVALID_QUERY);
    }
  }

  private static <T> T write(Supplier<T> operation, boolean deleting) {
    try {
      return operation.get();
    } catch (OptimisticLockingFailureException conflict) {
      throw new ApiFailure(ApiError.NOT_FOUND);
    } catch (DataIntegrityViolationException failure) {
      for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
        if (cause instanceof ConstraintViolationException constraint) {
          if ("23503".equals(constraint.getSQLState())) {
            throw new ApiFailure(deleting ? ApiError.IN_USE : ApiError.REFERENCE_CHANGED);
          }
          if ("23505".equals(constraint.getSQLState())) {
            throw new ApiFailure(ApiError.DUPLICATE_VALUE);
          }
        }
      }
      throw failure;
    }
  }

  private static String fullName(String input) {
    return text(input, "fullName", 160, false);
  }

  private static String subjectName(String input) {
    return text(input, "name", 100, false);
  }

  private static String code(String input) {
    return text(input, "code", 12, true);
  }

  private static String text(String input, String field, int maximum, boolean upperCase) {
    String value = input == null ? "" : input.strip();
    if (upperCase) {
      value = value.toUpperCase(Locale.ROOT);
    }
    if (value.isEmpty() || value.codePointCount(0, value.length()) > maximum
        || value.indexOf('\0') >= 0) {
      throw ApiFailure.invalidField(field, "Введите от 1 до " + maximum + " символов");
    }
    return value;
  }

  /**
   * Связывает поля DTO и операции хранения одного справочника.
   *
   * @param <E> тип сущности
   * @param <I> тип запроса
   * @param <O> тип ответа
   * @param repository хранилище
   * @param searchField поле текстового поиска
   * @param sortFields допустимые поля сортировки и их соответствия в JPA
   * @param create преобразование запроса в сущность
   * @param update обновление полей сохранённой сущности
   * @param output преобразование сущности в ответ
   */
  public record Catalog<E, I, O>(
      DirectoryRepository<E> repository,
      String searchField,
      Map<String, String> sortFields,
      Function<I, E> create,
      BiConsumer<E, I> update,
      Function<E, O> output) {}
}
