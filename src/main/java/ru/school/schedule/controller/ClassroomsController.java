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
import ru.school.schedule.dto.DirectoryDtos.CodeInput;
import ru.school.schedule.dto.DirectoryDtos.DirectoryPage;
import ru.school.schedule.dto.DirectoryDtos.CodeEntry;
import ru.school.schedule.service.DirectoryService;

/** HTTP-интерфейс справочника "Кабинеты". */
@RestController
@RequestMapping("/api/classrooms")
@Tag(name = "Кабинеты")
class ClassroomsController {
  private final DirectoryService directories;

  ClassroomsController(DirectoryService directories) {
    this.directories = directories;
  }

  @GetMapping
  @Operation(summary = "Получить страницу справочника")
  DirectoryPage<CodeEntry> list(
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size,
      @RequestParam(defaultValue = "code,asc") String sort) {
    return directories.list(directories.classrooms(), q, page, size, sort);
  }

  @GetMapping("/{id}")
  @Operation(summary = "Получить запись")
  CodeEntry get(@PathVariable long id) {
    return directories.get(directories.classrooms(), id);
  }

  @PostMapping
  @Operation(summary = "Создать запись")
  @ApiResponse(responseCode = "201", description = "Запись создана")
  ResponseEntity<CodeEntry> create(@RequestBody CodeInput input) {
    CodeEntry created = directories.create(directories.classrooms(), input);
    return ResponseEntity.created(URI.create("/api/classrooms/" + created.id())).body(created);
  }

  @PutMapping("/{id}")
  @Operation(summary = "Обновить запись")
  CodeEntry update(@PathVariable long id, @RequestBody CodeInput input) {
    return directories.update(directories.classrooms(), id, input);
  }

  @DeleteMapping("/{id}")
  @Operation(summary = "Удалить запись без зависимостей")
  @ApiResponse(responseCode = "204", description = "Запись удалена")
  ResponseEntity<Void> delete(@PathVariable long id) {
    directories.delete(directories.classrooms(), id);
    return ResponseEntity.noContent().build();
  }
}
