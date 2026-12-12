package ru.school.schedule.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.repository.NoRepositoryBean;

/**
 * Общие операции хранения и поиска для пяти справочников.
 *
 * @param <E> тип сущности справочника
 */
@NoRepositoryBean
public interface DirectoryRepository<E> extends JpaRepository<E, Long>,
    JpaSpecificationExecutor<E> {}
