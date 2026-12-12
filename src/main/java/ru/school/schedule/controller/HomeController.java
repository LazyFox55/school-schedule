package ru.school.schedule.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** Направляет посетителя на экран входа. */
@Controller
class HomeController {
  @GetMapping("/")
  String open() {
    return "redirect:/login.html";
  }
}
