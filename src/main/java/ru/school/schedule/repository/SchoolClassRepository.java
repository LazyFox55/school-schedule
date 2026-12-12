package ru.school.schedule.repository;

import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import ru.school.schedule.entity.SchoolClass;

/** Репозиторий справочника классов. */
public interface SchoolClassRepository extends DirectoryRepository<SchoolClass> {
  /**
   * Блокирует строку класса на время изменения пары подгрупп.
   *
   * @param id идентификатор класса
   * @return класс или пустой результат
   */
  @Query(value = "SELECT * FROM school_classes WHERE id = :id FOR NO KEY UPDATE",
      nativeQuery = true)
  Optional<SchoolClass> lockForSubgroups(long id);
}
