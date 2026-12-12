package ru.school.schedule.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.school.schedule.dto.DirectoryDtos.SubgroupUpdate;
import ru.school.schedule.dto.DirectoryDtos.Subgroups;
import ru.school.schedule.service.DirectoryService;

/** Читает и меняет состояние пары подгрупп класса. */
@RestController
@RequestMapping("/api/subgroups")
@Tag(name = "Подгруппы")
class SubgroupsController {
  private final DirectoryService directories;

  SubgroupsController(DirectoryService directories) {
    this.directories = directories;
  }

  @GetMapping
  @Operation(summary = "Получить подгруппы класса")
  Subgroups get(@RequestParam long classId) {
    return directories.subgroups(classId);
  }

  @PutMapping("/{classId}")
  @Operation(summary = "Включить или отключить обе подгруппы")
  Subgroups set(@PathVariable long classId, @RequestBody SubgroupUpdate request) {
    return directories.setSubgroups(classId, request.enabled());
  }
}
