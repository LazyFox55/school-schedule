package ru.school.schedule.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ru.school.schedule.entity.LessonSlot;

/** Читает звонки и удерживает их строки на время записи расписания. */
public interface LessonSlotRepository extends JpaRepository<LessonSlot, Short> {
  /**
   * Возвращает звонки по возрастанию номера.
   *
   * @return звонки по возрастанию номера
   */
  List<LessonSlot> findAllByOrderByNumberAsc();

  /**
   * Блокирует один звонок отдельным запросом до завершения транзакции.
   *
   * @param number номер звонка
   * @return номер заблокированной строки
   */
  @Query(value = """
      SELECT lesson_number FROM lesson_slots WHERE lesson_number = :number FOR UPDATE
      """, nativeQuery = true)
  Optional<Short> lock(short number);
}
