# Материалы для пояснительной записки

Реализованы регистрация и вход, управление ролями, пять справочников, недельное расписание с подгруппами, проверка конфликтов, подбор свободного времени, статистика, экспорт PDF, личный кабинет и страница автора. Согласованные требования перечислены в [матрице](../testing/REQUIREMENTS_TRACEABILITY.md).

Стек проекта включает Java 21, Spring Boot 3.5.16, PostgreSQL 17.12, Flyway, Spring Security, Maven 3.10.3, PDFBox 3.0.8, Chart.js 4.6.3, JavaScript, Docker Compose, JUnit 5, Mockito, Testcontainers, Playwright 1.66.0 и Postman. Клиент обращается к REST API, сервисы выполняют правила и транзакции, репозитории сохраняют данные в PostgreSQL. [Архитектурная диаграмма](../design/diagrams/architecture.mmd), [ER-диаграмма](../design/diagrams/database.mmd).

Девять таблиц включают `school_classes`, `students`, `teachers`, `subjects`, `classrooms`, `subgroups`, `users`, `lesson_slots`, `lessons`. Класс и номер задают подгруппу, номер звонка определяет время, урок ссылается на справочники. [Подробности БД](../design/DATABASE.md).

Основные алгоритмы вычисляют учебную неделю в часовом поясе `Europe/Moscow`, фильтруют уроки по роли и подгруппе, проверяют конфликт по классу, преподавателю и кабинету, выбирают свободные слоты и блокируют строки при конкурентной записи. Версия урока исключает потерянное обновление. [Описание алгоритмов](../design/ALGORITHMS.md).

Для иллюстраций подходят [расписание ученика](../screenshots/stage07-01-student-light.png), [редактор урока](../screenshots/stage07-07-editor.png), [подбор](../screenshots/stage07-09-options.png), [статистика](../screenshots/stage08-statistics-light.png), [PDF](../screenshots/stage08-pdf-download.png) и [отчёт тестирования](../screenshots/stage09-postman-runner.png). В итоговый текст следует выбрать умеренное число изображений.

Проверены 84 Java-теста, 29 браузерных сценариев и 111 запросов Postman с 441 успешным утверждением. Покрытие строк Java составило 94,94%. [Результаты](../testing/TEST_RESULTS.md), [исправленные дефекты](../testing/DEFECTS.md). Ограничения связаны с одной школой, фиксированными шестью звонками и отсутствием массового импорта расписания.

## Использованные официальные источники

- Google Java Style Guide, https://google.github.io/styleguide/javaguide.html
- Документация Spring Boot, https://docs.spring.io/spring-boot/reference/
- Документация PostgreSQL, https://www.postgresql.org/docs/17/
- Документация Flyway, https://documentation.red-gate.com/fd/
- Документация Apache PDFBox, https://pdfbox.apache.org/
- Документация Chart.js, https://www.chartjs.org/docs/latest/
- Документация Playwright, https://playwright.dev/docs/intro
- Документация Postman Collection Runner, https://learning.postman.com/docs/collections/running-collections/intro-to-collection-runs/
- Предоставленные методические указания СТП и приказ № 1583/о от 02.07.2021, локальные файлы пользователя без публичного URL
