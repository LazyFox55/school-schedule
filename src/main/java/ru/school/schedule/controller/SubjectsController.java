package ru.school.schedule.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.school.schedule.dto.DirectoryDtos.SubjectInput;
import ru.school.schedule.dto.DirectoryDtos.DirectoryPage;
import ru.school.schedule.dto.DirectoryDtos.SubjectEntry;
import ru.school.schedule.service.DirectoryService;

/** HTTP-интерфейс справочника "Предметы". */
@RestController
@RequestMapping("/api/subjects")
@Tag(name = "Предметы")
class SubjectsController {
  private final DirectoryService directories;

  SubjectsController(DirectoryService directories) {
    this.directories = directories;
  }

  @GetMapping
  @Operation(summary = "Получить страницу справочника")
  DirectoryPage<SubjectEntry> list(
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size,
      @RequestParam(defaultValue = "name,asc") String sort) {
    return directories.list(directories.subjects(), q, page, size, sort);
  }

  @GetMapping("/{id}")
  @Operation(summary = "Получить запись")
  SubjectEntry get(@PathVariable long id) {
    return directories.get(directories.subjects(), id);
  }

  @PostMapping
  @Operation(summary = "Создать запись")
  @ApiResponse(responseCode = "201", description = "Запись создана")
  ResponseEntity<SubjectEntry> create(@RequestBody SubjectInput input) {
    SubjectEntry created = directories.create(directories.subjects(), input);
    return ResponseEntity.created(URI.create("/api/subjects/" + created.id())).body(created);
  }

  @PutMapping("/{id}")
  @Operation(summary = "Обновить запись")
  SubjectEntry update(@PathVariable long id, @RequestBody SubjectInput input) {
    return directories.update(directories.subjects(), id, input);
  }

  @DeleteMapping("/{id}")
  @Operation(summary = "Удалить запись без зависимостей")
  @ApiResponse(responseCode = "204", description = "Запись удалена")
  ResponseEntity<Void> delete(@PathVariable long id) {
    directories.delete(directories.subjects(), id);
    return ResponseEntity.noContent().build();
  }
}
