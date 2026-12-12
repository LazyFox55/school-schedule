package ru.school.schedule.repository;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ru.school.schedule.entity.Subgroup;
import ru.school.schedule.entity.SubgroupId;

/** Управляет фиксированными подгруппами класса. */
public interface SubgroupRepository extends JpaRepository<Subgroup, SubgroupId> {
  /**
   * Возвращает записи класса по возрастанию номера.
   *
   * @param classId идентификатор класса
   * @return подгруппы класса
   */
  @Query("SELECT s FROM Subgroup s WHERE s.id.classId = :classId ORDER BY s.id.number")
  List<Subgroup> findForClass(long classId);
}
