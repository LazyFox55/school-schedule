package ru.school.schedule.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.Test;
import ru.school.schedule.exception.ApiFailure.Conflict;
import ru.school.schedule.repository.LessonRepository.Occupancy;
import ru.school.schedule.service.ScheduleConflicts.Candidate;
import ru.school.schedule.service.ScheduleConflicts.Position;

/** Проверяет защиту от повторов и исключение только выбранной строки. */
class ScheduleConflictsTest {
  @Test
  void reportsDistinctReasonsInContractOrderAndIgnoresRowsOutsideTheSlot() {
    Candidate target = new Candidate(new Position((short) 2, (short) 3), 10, (short) 1, 21, 31);
    Occupancy previousDay = occupancy(1, 1, 3, 10, null, 21, 31);
    Occupancy otherBell = occupancy(2, 2, 4, 10, null, 21, 31);
    Occupancy active = occupancy(3, 2, 3, 10, (short) 1, 21, 31);
    Occupancy sameTeacher = occupancy(4, 2, 3, 20, null, 21, 32);
    Occupancy overlap = occupancy(5, 2, 3, 10, null, 22, 32);
    var conflicts = new ScheduleConflicts();

    assertThat(conflicts.check(target, List.of(previousDay, otherBell), 0)).isEmpty();
    assertThat(conflicts.check(target, List.of(active, sameTeacher, overlap), 0))
        .extracting(Conflict::code)
        .containsExactly("TEACHER_BUSY", "CLASSROOM_BUSY", "CLASS_BUSY", "SUBGROUP_BUSY");
    assertThat(conflicts.check(target, List.of(active, sameTeacher, overlap), 3))
        .extracting(Conflict::code)
        .containsExactly("TEACHER_BUSY", "CLASS_BUSY");
  }

  private static Occupancy occupancy(long id, int day, int bell, long classId, Short subgroup,
      long teacher, long room) {
    Occupancy row = mock(Occupancy.class);
    when(row.getId()).thenReturn(id);
    when(row.getWeekday()).thenReturn((short) day);
    when(row.getLessonNumber()).thenReturn((short) bell);
    when(row.getClassId()).thenReturn(classId);
    when(row.getSubgroupNumber()).thenReturn(subgroup);
    when(row.getTeacherId()).thenReturn(teacher);
    when(row.getClassroomId()).thenReturn(room);
    return row;
  }
}
