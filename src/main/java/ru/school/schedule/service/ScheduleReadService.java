package ru.school.schedule.service;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import ru.school.schedule.configuration.SchoolTime;
import ru.school.schedule.dto.ScheduleDtos.LessonDetail;
import ru.school.schedule.dto.ScheduleDtos.LessonView;
import ru.school.schedule.dto.ScheduleDtos.Notice;
import ru.school.schedule.dto.ScheduleDtos.Option;
import ru.school.schedule.dto.ScheduleDtos.Options;
import ru.school.schedule.dto.ScheduleDtos.ScheduleDay;
import ru.school.schedule.dto.ScheduleDtos.ScheduleQuery;
import ru.school.schedule.dto.ScheduleDtos.ScheduleView;
import ru.school.schedule.dto.ScheduleDtos.Slot;
import ru.school.schedule.entity.Classroom;
import ru.school.schedule.entity.LessonSlot;
import ru.school.schedule.entity.Student;
import ru.school.schedule.entity.User;
import ru.school.schedule.entity.UserRole;
import ru.school.schedule.exception.ApiError;
import ru.school.schedule.exception.ApiFailure;
import ru.school.schedule.repository.ClassroomRepository;
import ru.school.schedule.repository.LessonRepository;
import ru.school.schedule.repository.LessonRepository.Display;
import ru.school.schedule.repository.LessonRepository.Occupancy;
import ru.school.schedule.repository.LessonSlotRepository;
import ru.school.schedule.repository.SchoolClassRepository;
import ru.school.schedule.repository.SubgroupRepository;
import ru.school.schedule.repository.UserRepository;
import ru.school.schedule.security.SessionPrincipal;
import ru.school.schedule.service.ScheduleConflicts.Candidate;
import ru.school.schedule.service.ScheduleConflicts.Position;

/** Собирает календарные представления и варианты из согласованного снимка БД. */
@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class ScheduleReadService {
  private static final Pattern DATE = Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}");
  private static final Notice UNASSIGNED = new Notice("SUBGROUP_NOT_ASSIGNED",
      "Подгруппа не назначена. Обратитесь к администратору.");

  private final LessonRepository lessons;
  private final LessonSlotRepository slots;
  private final UserRepository users;
  private final SchoolClassRepository classes;
  private final ClassroomRepository classrooms;
  private final SubgroupRepository subgroups;
  private final ScheduleReferences references;
  private final ScheduleConflicts conflicts;
  private final Clock clock;

  ScheduleReadService(LessonRepository lessons, LessonSlotRepository slots, UserRepository users,
      SchoolClassRepository classes, ClassroomRepository classrooms, SubgroupRepository subgroups,
      ScheduleReferences references, ScheduleConflicts conflicts, Clock clock) {
    this.lessons = lessons;
    this.slots = slots;
    this.users = users;
    this.classes = classes;
    this.classrooms = classrooms;
    this.subgroups = subgroups;
    this.references = references;
    this.conflicts = conflicts;
    this.clock = clock;
  }

  /**
   * Возвращает разрешённую область на день или ISO-неделю.
   *
   * @param principal действующая сессия
   * @param query область, дата и период
   * @return представление с ограничением по роли и назначению
   */
  public ScheduleView schedule(SessionPrincipal principal, ScheduleQuery query) {
    return readSchedule(principal, query).view();
  }

  /**
   * Возвращает то же расписание и разрешённое название области для документа.
   *
   * @param principal действующая сессия
   * @param query область, дата и период
   * @return снимок для экспорта
   */
  public ScheduleDocument document(SessionPrincipal principal, ScheduleQuery query) {
    return readSchedule(principal, query);
  }

  private ScheduleDocument readSchedule(SessionPrincipal principal, ScheduleQuery query) {
    Scope scope = scope(query.scope(), principal.role());
    LocalDate today = LocalDate.now(clock.withZone(SchoolTime.ZONE));
    LocalDate date = date(query.date(), today);
    String period = query.period() == null ? "week" : query.period();
    if (!"day".equals(period) && !"week".equals(period)) {
      throw new ApiFailure(ApiError.INVALID_QUERY);
    }
    SubjectOfView subject = subjectOfView(principal, query, scope);
    LocalDate monday = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    boolean week = "week".equals(period);
    int weekday = date.getDayOfWeek().getValue();
    Map<Short, List<LessonView>> byDay = !week && weekday > 5 ? Map.of()
        : lessons.schedule(week ? 0 : weekday, subject.classId(), subject.classroomId(),
            subject.teacherId(), subject.student(), subject.subgroupNumber()).stream()
            .collect(Collectors.groupingBy(Display::getWeekday,
                Collectors.mapping(ScheduleReadService::view, Collectors.toList())));
    List<ScheduleDay> days = week
        ? IntStream.range(0, 5).mapToObj(monday::plusDays).map(day -> day(day, byDay)).toList()
        : List.of(day(date, byDay));
    List<Slot> bells = slots.findAllByOrderByNumberAsc().stream()
        .map(slot -> new Slot(slot.getNumber(), slot.getStartsAt(), slot.getEndsAt())).toList();
    ScheduleView view = new ScheduleView(query.scope(), query.classId(), query.classroomId(),
        period, date, monday, today, SchoolTime.ZONE.getId(), bells, days, subject.notice());
    return new ScheduleDocument(view, subject.label());
  }

  /**
   * Возвращает административную карточку с версией.
   *
   * @param id урок
   * @return урок с версией
   */
  public LessonDetail detail(long id) {
    ScheduleWriteService.checkId(id);
    return detailOf(lessons, id);
  }

  /**
   * Подбирает варианты без изменения БД.
   *
   * @param classId класс
   * @param subgroupNumber номер подгруппы или null
   * @param subjectId предмет
   * @param teacherId учитель
   * @param excludeId текущий урок, если идёт редактирование
   * @return свободные позиции
   */
  public Options options(long classId, Short subgroupNumber,
      long subjectId, long teacherId, Long excludeId) {
    if (classId <= 0 || subjectId <= 0 || teacherId <= 0
        || !ScheduleWriteService.subgroupAllowed(subgroupNumber)) {
      throw new ApiFailure(ApiError.INVALID_QUERY);
    }
    references.check(classId, subgroupNumber, subjectId, teacherId);
    if (excludeId != null) {
      ScheduleWriteService.checkId(excludeId);
      require(lessons.existsById(excludeId));
    }
    List<LessonSlot> bells = slots.findAllByOrderByNumberAsc();
    List<Classroom> rooms = classrooms.findAll(Sort.by("code", "id"));
    Map<Position, List<Occupancy>> busy = lessons.weeklyOccupancy().stream()
        .collect(Collectors.groupingBy(l -> new Position(l.getWeekday(), l.getLessonNumber())));
    List<Option> result = new ArrayList<>();
    for (short weekday = 1; weekday <= 5; weekday++) {
      for (LessonSlot bell : bells) {
        Position position = new Position(weekday, bell.getNumber());
        List<Occupancy> occupants = busy.getOrDefault(position, List.of());
        for (Classroom room : rooms) {
          Candidate candidate =
              new Candidate(position, classId, subgroupNumber, teacherId, room.getId());
          if (conflicts.check(candidate, occupants, excludeId == null ? 0 : excludeId).isEmpty()) {
            result.add(new Option(weekday, bell.getNumber(), bell.getStartsAt(), bell.getEndsAt(),
                room.getId(), room.getCode()));
          }
        }
      }
    }
    return new Options(result, result.isEmpty() ? "Свободных вариантов нет" : null);
  }

  static LessonDetail detailOf(LessonRepository lessons, long id) {
    Display display = lessons.detail(id).orElseThrow(() -> new ApiFailure(ApiError.NOT_FOUND));
    return new LessonDetail(view(display), display.getVersion());
  }

  private static LessonView view(Display d) {
    return new LessonView(d.getId(), d.getWeekday(), d.getLessonNumber(), d.getClassId(),
        d.getSubgroupNumber(), d.getSubjectId(), d.getTeacherId(), d.getClassroomId(),
        LocalTime.parse(d.getStartsAt()), LocalTime.parse(d.getEndsAt()), d.getClassCode(),
        d.getSubjectName(), d.getTeacherName(), d.getClassroomCode());
  }

  private static ScheduleDay day(LocalDate date, Map<Short, List<LessonView>> byDay) {
    short weekday = (short) date.getDayOfWeek().getValue();
    List<LessonView> items = byDay.getOrDefault(weekday, List.of());
    return new ScheduleDay(date, weekday, items, items.isEmpty() ? "Занятий нет" : null);
  }

  private static LocalDate date(String raw, LocalDate today) {
    if (raw == null) {
      return today;
    }
    if (!DATE.matcher(raw).matches() || raw.startsWith("0000")) {
      throw new ApiFailure(ApiError.INVALID_QUERY);
    }
    try {
      return LocalDate.parse(raw);
    } catch (DateTimeParseException invalid) {
      throw new ApiFailure(ApiError.INVALID_QUERY);
    }
  }

  private static Scope scope(String raw, UserRole role) {
    Scope scope = switch (raw == null ? "" : raw) {
      case "self" -> Scope.SELF;
      case "class" -> Scope.CLASS;
      case "classroom" -> Scope.CLASSROOM;
      default -> throw new ApiFailure(ApiError.INVALID_QUERY);
    };
    if ((scope == Scope.SELF && role == UserRole.ADMIN)
        || (scope != Scope.SELF && role == UserRole.STUDENT)) {
      throw new ApiFailure(ApiError.ACCESS_DENIED);
    }
    return scope;
  }

  private SubjectOfView subjectOfView(SessionPrincipal principal, ScheduleQuery query, Scope scope) {
    if ((scope == Scope.CLASS ? !ScheduleWriteService.positive(query.classId())
        : query.classId() != null)
        || (scope == Scope.CLASSROOM ? !ScheduleWriteService.positive(query.classroomId())
            : query.classroomId() != null)) {
      throw new ApiFailure(ApiError.INVALID_QUERY);
    }
    User current = users.findById(principal.userId())
        .filter(principal::isCurrent)
        .orElseThrow(() -> new ApiFailure(ApiError.AUTH_REQUIRED));
    if (scope == Scope.CLASS) {
      String code = classes.findById(query.classId())
          .orElseThrow(() -> new ApiFailure(ApiError.NOT_FOUND)).getCode();
      return new SubjectOfView(query.classId(), 0, 0, false, (short) 0, null, "Класс " + code);
    }
    if (scope == Scope.CLASSROOM) {
      String code = classrooms.findById(query.classroomId())
          .orElseThrow(() -> new ApiFailure(ApiError.NOT_FOUND)).getCode();
      return new SubjectOfView(0, query.classroomId(), 0, false, (short) 0, null, "Кабинет " + code);
    }
    if (current.getRole() == UserRole.TEACHER) {
      return new SubjectOfView(0, 0, current.getTeacher().getId(), false, (short) 0, null,
          "Расписание преподавателя: " + current.getTeacher().getFullName());
    }
    Student student = current.getStudent();
    long classId = student.getSchoolClass().getId();
    Short number = student.getSubgroupNumber();
    Notice notice = number == null && !subgroups.findForClass(classId).isEmpty() ? UNASSIGNED : null;
    String label = "Расписание ученика: класс " + student.getSchoolClass().getCode()
        + (number == null ? "" : ", подгруппа " + number);
    return new SubjectOfView(classId, 0, 0, true, number == null ? 0 : number, notice, label);
  }

  private static void require(boolean exists) {
    if (!exists) {
      throw new ApiFailure(ApiError.NOT_FOUND);
    }
  }

  private enum Scope { SELF, CLASS, CLASSROOM }

  private record SubjectOfView(long classId, long classroomId, long teacherId, boolean student,
      short subgroupNumber, Notice notice, String label) {}

  /**
   * Порядок уроков и наименование области, разрешённой для PDF.
   *
   * @param view неизменённое представление расписания
   * @param label подпись области без данных аккаунта и ФИО ученика
   */
  public record ScheduleDocument(ScheduleView view, String label) {}
}
