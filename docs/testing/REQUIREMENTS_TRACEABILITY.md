# Матрица требований

| Требование | Реализация | Тест | Результат |
|---|---|---|---|
| FR-01. Регистрация, нормализация, вход и ожидание | `AccountInput.java`, `AccountService.java`, `AuthController.java`, `auth.js` | `AccountFlowIT`, `auth.spec.js` | Подтверждено |
| FR-02. Подтверждение, блокировка, роли и привязки | `AccountService.java`, `UsersController.java`, `accounts.js` | `AccountFlowIT`, `accounts.spec.js` | Подтверждено |
| FR-03. Пять справочников и пары подгрупп | `DirectoryService.java`, `SubgroupsController.java`, `directories.js` | `DirectoryFlowIT`, `directories.spec.js` | Подтверждено |
| FR-04. Таблицы, поиск, сортировка, фильтры, пагинация | `DirectoryService.java`, `DirectoryRepository.java`, `list-view.js` | `DirectoryFlowIT`, `directories.spec.js`, `security.spec.js` | Подтверждено |
| FR-05. Учебная неделя, шесть звонков, выходные | `ScheduleReadService.java`, `schedule.js`, `V2__insert_lesson_slots.sql` | `ScheduleFlowIT`, `PostgreSqlSchemaIT`, `student.spec.js` | Подтверждено |
| FR-06. Фактическая дата, разделение выбора и сегодняшнего дня, темы | `SchoolTime.java`, `date.js`, `schedule.js`, `theme.js` | `ScheduleFlowIT`, `student.spec.js`, `responsive.spec.js`, проверка разметки кнопок дат | Подтверждено |
| FR-07. Области и фильтрация подгрупп | `ScheduleReadService.java`, `LessonRepository.java`, `subgroup-field.js` | `ScheduleFlowIT`, `Stage08ApiIT`, `student.spec.js`, `teacher.spec.js`, `security.spec.js` | Подтверждено |
| FR-08. Ручное планирование, конфликты, версия | `ScheduleWriteService.java`, `ScheduleConflicts.java`, `lesson-editor.js` | `ScheduleConflictsTest`, `ScheduleFlowIT`, `schedule.spec.js` | Подтверждено |
| FR-09. Подбор одного отдельного урока | `ScheduleReadService.java`, `ScheduleConflicts.java`, `lesson-editor.js` | `ScheduleFlowIT`, `DemoDataIT`, `schedule.spec.js` | Подтверждено |
| FR-10. Экспорт дня и недели | `ScheduleController.java`, `SchedulePdfService.java`, `schedule-pdf.js` | `Stage08ApiIT`, `pdf.spec.js`, образцы в `docs/examples/` | Подтверждено |
| FR-11. Три блока статистики | `StatisticsRepository.java`, `StatisticsService.java`, `statistics.js` | `StatisticsServiceTest`, `Stage08ApiIT`, `statistics.spec.js` | Подтверждено |
| FR-12. Профиль, смена пароля и отзыв сессии | `ProfileController.java`, `AccountService.java`, `AccountSessions.java`, `profile.js` | `AccountFlowIT`, `auth.spec.js`, `security.spec.js` | Подтверждено |
| FR-13. Отдельная защищённая страница автора | `about.html`, `app.js`, `SecurityConfiguration.java` | `Stage08ApiIT`, `pdf.spec.js`, `responsive.spec.js` | Подтверждено для опубликованных в приложении согласованных сведений. Дата завершения обозначена как плановая |
| FR-14. Ошибки, пустые результаты и восстановление | `ApiExceptionHandler.java`, `ApiProblems.java`, `components.js`, `http.js` | `ApiExceptionHandlerTest`, `Stage08ApiIT`, `resilience.spec.js` | Подтверждено для проверенных ошибок |
| Архитектура и одобренный стек | `pom.xml`, `compose.yaml`, `static/`, `repository/` | Maven, Smoke API, анализ структуры и запуска JAR | Три уровня и единый origin подтверждены |
| Адаптивный интерфейс, темы и клавиатура | `static/ui/base.css`, `themes.css`, `components.js`, `prototype/` | `responsive.spec.js`, Escape и возврат фокуса в `directories.spec.js`, сравнение прототипа | Подтверждено в Chromium на пяти ширинах |
| Безопасность | `SecurityConfiguration.java`, `AccountSessions.java`, `ApiExceptionHandler.java`, `http.js` | `AccountFlowIT`, `DirectoryFlowIT`, `Stage08ApiIT`, `security.spec.js` | Проверенные права, токены, безопасный вывод текста и журналирование подтверждены |
| Целостность и ограничения модели | `V1__create_school_schema.sql`, `AccountService.java`, `ScheduleWriteService.java` | `PostgreSqlSchemaIT`, `AccountFlowIT`, `ScheduleFlowIT` | Девять таблиц, ссылки, конкурентные записи, версии и откат подтверждены |
| Окружение и инструменты | `pom.xml`, `compose.yaml`, `application-demo.yml`, `static/ui/vendor/` | `DemoDataIT`, JAR в отдельном Compose, статистика, Swagger и PDF | Подтверждено для согласованного стека |
| Код, JavaDoc и сопровождение | `controller/`, `service/`, `repository/`, `exception/` | Выборочная вычитка изменённых классов, Maven, ошибки в MockMvc | Валидация и обработчики подтверждены. Сплошной автоматический аудит SOLID и Google Java Style Guide не проводился |
| Язык и терминология | `static/`, DTO и ошибки, проектные документы и миграция демоданных | Браузерные русскоязычные сообщения и ручная вычитка этапа | Подтверждено на проверенных экранах и в коде этапа |
| JUnit, интеграция, браузер, API и порог 90% | `src/test/`, `tests/e2e/`, `tests/postman/`, `pom.xml` | [Результаты](TEST_RESULTS.md) | Все уровни выполнены, включая подтверждённый скриншотом Postman Collection Runner |
| Методичка СТП: веб-приложение с CRUD, поиском, сортировкой и ролями | FR-01–FR-08 и FR-14 | Те же тесты функциональных требований | Подтверждено для согласованной предметной области |
| Методичка СТП: статистика и отдельная страница автора | FR-11, FR-13 | `statistics.spec.js`, `pdf.spec.js`, `Stage08ApiIT` | Подтверждено. Показатель ожидания из примера заменён согласованными метриками нагрузки и занятости |
| Методичка СТП: устойчивость, безопасность, трёхзвенная модель | FR-14, `SecurityConfiguration.java`, `compose.yaml` | Матрица доступа, сеть, ограничения PostgreSQL, инфраструктурный deadlock | Подтверждено в границах сценариев |
| Методичка СТП: актуальность оформления интерфейса | `prototype/`, `static/ui/` | Сверка прототипа и сквозные проверки | Рабочие экраны сверены с утверждённым оформлением |
| Методичка и бланк СТП: план, библиография, две главы, оформление, оригинальность, сроки и защита | Согласованные материалы этапов 00–02 и будущая пояснительная записка | Будущая проверка ПЗ, официальной оригинальности и защита | В этапе 09 не проверяется. Согласованный объём 35–38 страниц, ссылки [1], 60 баллов до защиты и 40 за защиту. Диапазон 50–69 соответствует оценке "удовлетворительно" |

Обозначения Java-файлов относятся к `src/main/java/ru/school/schedule/`, а JS-файлов к `src/main/resources/static/`. Файлы `*.spec.js` находятся в `tests/e2e/specs/`. Для методички использован предоставленный DOCX и отдельный специализированный бланк отзыва на 2026–2027 учебный год
