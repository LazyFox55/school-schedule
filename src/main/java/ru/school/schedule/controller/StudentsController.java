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
import ru.school.schedule.dto.DirectoryDtos.StudentInput;
import ru.school.schedule.dto.DirectoryDtos.DirectoryPage;
import ru.school.schedule.dto.DirectoryDtos.StudentEntry;
import ru.school.schedule.service.DirectoryService;

/** HTTP-интерфейс справочника "Ученики". */
@RestController
@RequestMapping("/api/students")
@Tag(name = "Ученики")
class StudentsController {
  private final DirectoryService directories;

  StudentsController(DirectoryService directories) {
    this.directories = directories;
  }

  @GetMapping
  @Operation(summary = "Получить страницу справочника")
  DirectoryPage<StudentEntry> list(
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "20") int size,
      @RequestParam(defaultValue = "fullName,asc") String sort,
      @RequestParam(required = false) Long classId,
      @RequestParam(required = false) String subgroupNumber) {
    return directories.listStudents(q, page, size, sort, classId, subgroupNumber);
  }

  @GetMapping("/{id}")
  @Operation(summary = "Получить запись")
  StudentEntry get(@PathVariable long id) {
    return directories.get(directories.students(), id);
  }

  @PostMapping
  @Operation(summary = "Создать запись")
  @ApiResponse(responseCode = "201", description = "Запись создана")
  ResponseEntity<StudentEntry> create(@RequestBody StudentInput input) {
    StudentEntry created = directories.create(directories.students(), input);
    return ResponseEntity.created(URI.create("/api/students/" + created.id())).body(created);
  }

  @PutMapping("/{id}")
  @Operation(summary = "Обновить запись")
  StudentEntry update(@PathVariable long id, @RequestBody StudentInput input) {
    return directories.update(directories.students(), id, input);
  }

  @DeleteMapping("/{id}")
  @Operation(summary = "Удалить запись без зависимостей")
  @ApiResponse(responseCode = "204", description = "Запись удалена")
  ResponseEntity<Void> delete(@PathVariable long id) {
    directories.delete(directories.students(), id);
    return ResponseEntity.noContent().build();
  }
}
