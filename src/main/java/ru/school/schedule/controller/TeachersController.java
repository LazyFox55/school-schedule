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
import ru.school.schedule.dto.DirectoryDtos.TeacherInput;
import ru.school.schedule.dto.DirectoryDtos.DirectoryPage;
import ru.school.schedule.dto.DirectoryDtos.TeacherEntry;
import ru.school.schedule.service.DirectoryService;

/** HTTP-интерфейс справочника "Учителя". */
@RestController
@RequestMapping("/api/teachers")
@Tag(name = "Учителя")
class TeachersController {
  private final DirectoryService directories;

  TeachersController(DirectoryService directories) {
    this.directories = directories;
  }

  @GetMapping
  @Operation(summary = "Получить страницу справочника")
  DirectoryPage<TeacherEntry> list(
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size,
      @RequestParam(defaultValue = "fullName,asc") String sort) {
    return directories.list(directories.teachers(), q, page, size, sort);
  }

  @GetMapping("/{id}")
  @Operation(summary = "Получить запись")
  TeacherEntry get(@PathVariable long id) {
    return directories.get(directories.teachers(), id);
  }

  @PostMapping
  @Operation(summary = "Создать запись")
  @ApiResponse(responseCode = "201", description = "Запись создана")
  ResponseEntity<TeacherEntry> create(@RequestBody TeacherInput input) {
    TeacherEntry created = directories.create(directories.teachers(), input);
    return ResponseEntity.created(URI.create("/api/teachers/" + created.id())).body(created);
  }

  @PutMapping("/{id}")
  @Operation(summary = "Обновить запись")
  TeacherEntry update(@PathVariable long id, @RequestBody TeacherInput input) {
    return directories.update(directories.teachers(), id, input);
  }

  @DeleteMapping("/{id}")
  @Operation(summary = "Удалить запись без зависимостей")
  @ApiResponse(responseCode = "204", description = "Запись удалена")
  ResponseEntity<Void> delete(@PathVariable long id) {
    directories.delete(directories.teachers(), id);
    return ResponseEntity.noContent().build();
  }
}
