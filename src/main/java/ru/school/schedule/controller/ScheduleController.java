package ru.school.schedule.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.util.Set;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.school.schedule.dto.ScheduleDtos.LessonDetail;
import ru.school.schedule.dto.ScheduleDtos.LessonInput;
import ru.school.schedule.dto.ScheduleDtos.LessonUpdate;
import ru.school.schedule.dto.ScheduleDtos.Options;
import ru.school.schedule.dto.ScheduleDtos.ScheduleQuery;
import ru.school.schedule.dto.ScheduleDtos.ScheduleView;
import ru.school.schedule.exception.ApiError;
import ru.school.schedule.exception.ApiFailure;
import ru.school.schedule.security.SessionPrincipal;
import ru.school.schedule.service.SchedulePdfService;
import ru.school.schedule.service.ScheduleReadService;
import ru.school.schedule.service.ScheduleReadService.ScheduleDocument;
import ru.school.schedule.service.ScheduleWriteService;

/** HTTP-маршруты просмотра, подбора и изменения расписания. */
@RestController
@RequestMapping("/api/schedule")
@Tag(name = "Расписание")
class ScheduleController {
  private final ScheduleReadService read;
  private final ScheduleWriteService write;

  private final SchedulePdfService pdf;

  ScheduleController(ScheduleReadService read, ScheduleWriteService write, SchedulePdfService pdf) {
    this.read = read;
    this.write = write;
    this.pdf = pdf;
  }

  /** Возвращает календарное расписание в пределах прав текущей сессии. */
  @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
  @Operation(summary = "Посмотреть расписание на день или неделю")
  @ApiResponse(responseCode = "200", description = "Расписание", useReturnTypeSchema = true)
  @ApiResponse(responseCode = "404", description = "Класс или кабинет не найден")
  ResponseEntity<ScheduleView> schedule(@AuthenticationPrincipal SessionPrincipal principal,
      @Parameter(description = "self, class или classroom", example = "class")
      @RequestParam String scope,
      @Parameter(description = "Обязателен только для scope=class")
      @RequestParam(required = false) Long classId,
      @Parameter(description = "Обязателен только для scope=classroom")
      @RequestParam(required = false) Long classroomId,
      @Parameter(description = "Дата YYYY-MM-DD. По умолчанию текущая дата школы")
      @RequestParam(required = false) String date,
      @Parameter(description = "day или week. По умолчанию week")
      @RequestParam(required = false) String period,
      HttpServletRequest request) {
    return noStore(read.schedule(principal, query(request, scope, classId, classroomId, date,
        period)));
  }

  /** Возвращает PDF того же разрешённого расписания после успешной генерации. */
  @GetMapping(path = "/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
  @Operation(summary = "Скачать расписание на день или неделю в PDF")
  @ApiResponse(responseCode = "200", description = "Файл расписания", content = @Content(
      mediaType = MediaType.APPLICATION_PDF_VALUE, schema = @Schema(type = "string", format = "binary")))
  @ApiResponse(responseCode = "400", description = "Некорректные параметры", content = @Content(
      mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
      schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(responseCode = "401", description = "Сессия отсутствует", content = @Content(
      mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
      schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(responseCode = "403", description = "Область недоступна", content = @Content(
      mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
      schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(responseCode = "404", description = "Класс или кабинет не найден", content = @Content(
      mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
      schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(responseCode = "500", description = "Ошибка генерации PDF", content = @Content(
      mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
      schema = @Schema(implementation = ProblemDetail.class)))
  ResponseEntity<byte[]> export(@AuthenticationPrincipal SessionPrincipal principal,
      @RequestParam String scope, @RequestParam(required = false) Long classId,
      @RequestParam(required = false) Long classroomId, @RequestParam(required = false) String date,
      @RequestParam(required = false) String period, HttpServletRequest request,
      HttpServletResponse response) throws IOException {
    ScheduleDocument document = read.document(principal,
        query(request, scope, classId, classroomId, date, period));
    byte[] content = pdf.render(document);
    response.setCharacterEncoding(null);
    String filename = "schedule-" + document.view().date() + ".pdf";
    return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
        .header(HttpHeaders.CONTENT_DISPOSITION,
            ContentDisposition.attachment().filename(filename).build().toString())
        .cacheControl(CacheControl.noStore()).body(content);
  }

  /** Возвращает урок и его версию для редактирования. */
  @GetMapping(path = "/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
  @Operation(summary = "Получить административную карточку урока")
  @ApiResponse(responseCode = "200", description = "Карточка", useReturnTypeSchema = true)
  @ApiResponse(responseCode = "404", description = "Урок не найден")
  ResponseEntity<LessonDetail> detail(@PathVariable long id) {
    return noStore(read.detail(id));
  }

  /** Возвращает свободные варианты для заданных ресурсов. */
  @GetMapping(path = "/options", produces = MediaType.APPLICATION_JSON_VALUE)
  @Operation(summary = "Подобрать свободные звонки и кабинеты")
  @ApiResponse(responseCode = "200", description = "Свободные варианты",
      useReturnTypeSchema = true)
  @ApiResponse(responseCode = "404", description = "Редактируемый урок не найден")
  ResponseEntity<Options> options(@RequestParam long classId,
      @RequestParam(required = false) Short subgroupNumber, @RequestParam long subjectId,
      @RequestParam long teacherId, @RequestParam(required = false) Long excludeLessonId,
      HttpServletRequest request) {
    queryFields(request, Set.of("classId", "subgroupNumber", "subjectId", "teacherId",
        "excludeLessonId"));
    return noStore(read.options(classId, subgroupNumber, subjectId, teacherId, excludeLessonId));
  }

  /** Сохраняет новый урок и возвращает ссылку на его карточку. */
  @PostMapping(produces = MediaType.APPLICATION_JSON_VALUE)
  @Operation(summary = "Создать урок")
  @ApiResponse(responseCode = "201", description = "Урок создан", useReturnTypeSchema = true)
  @ApiResponse(responseCode = "409", description = "Конфликт расписания или изменение справочника")
  @ApiResponse(responseCode = "503", description = "Повторите запрос после освобождения блокировки")
  ResponseEntity<LessonDetail> create(@RequestBody LessonInput input) {
    LessonDetail lesson = write.create(input);
    return ResponseEntity.created(URI.create("/api/schedule/" + lesson.id()))
        .cacheControl(CacheControl.noStore()).body(lesson);
  }

  /** Заменяет поля урока после проверки версии и целевого слота. */
  @PutMapping(path = "/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
  @Operation(summary = "Редактировать или перенести урок")
  @ApiResponse(responseCode = "200", description = "Урок изменён", useReturnTypeSchema = true)
  @ApiResponse(responseCode = "404", description = "Урок не найден")
  @ApiResponse(responseCode = "409", description = "Конфликт расписания, версии или справочника")
  @ApiResponse(responseCode = "503", description = "Повторите запрос после освобождения блокировки")
  ResponseEntity<LessonDetail> update(@PathVariable long id, @RequestBody LessonUpdate input) {
    return noStore(write.update(id, input));
  }

  /** Удаляет урок, если версия совпала. */
  @DeleteMapping("/{id}")
  @Operation(summary = "Удалить урок")
  @ApiResponse(responseCode = "204", description = "Урок удалён")
  @ApiResponse(responseCode = "404", description = "Урок не найден")
  @ApiResponse(responseCode = "409", description = "Версия устарела")
  @ApiResponse(responseCode = "503", description = "Повторите запрос после освобождения блокировки")
  ResponseEntity<Void> delete(@PathVariable long id, @RequestParam long expectedVersion,
      HttpServletRequest request) {
    queryFields(request, Set.of("expectedVersion"));
    write.delete(id, expectedVersion);
    return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
  }

  private static ScheduleQuery query(HttpServletRequest request, String scope, Long classId,
      Long classroomId, String date, String period) {
    queryFields(request, Set.of("scope", "classId", "classroomId", "date", "period"));
    return new ScheduleQuery(scope, classId, classroomId, date, period);
  }

  private static <T> ResponseEntity<T> noStore(T data) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(data);
  }

  private static void queryFields(HttpServletRequest request, Set<String> allowed) {
    request.getParameterMap().forEach((key, values) -> {
      if (!allowed.contains(key) || values.length != 1 || values[0].isBlank()) {
        throw new ApiFailure(ApiError.INVALID_QUERY);
      }
    });
  }
}
