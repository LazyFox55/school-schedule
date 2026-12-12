package ru.school.schedule.exception;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockHttpServletRequest;

/** Проверяет, что журнал не раскрывает данные из запроса и причины ошибки. */
@ExtendWith(OutputCaptureExtension.class)
class ApiExceptionHandlerTest {
  @Test
  void logsExceptionTypeWithoutRequestOrExceptionDetails(CapturedOutput output) {
    var handler = new ApiExceptionHandler(new ApiProblems(new ObjectMapper()));
    var request = new MockHttpServletRequest("POST", "/example.test");
    request.setQueryString("email=private@example.test");
    request.setContent("confidential-body".getBytes(java.nio.charset.StandardCharsets.UTF_8));
    request.addHeader("Cookie", "JSESSIONID=sample-cookie");
    request.addHeader("X-CSRF-TOKEN", "sample-csrf");

    var response = handler.handleUnexpected(
        new IllegalStateException("private-password private-hash"), request);
    assertThat(response.getStatusCode().value()).isEqualTo(500);
    assertThat(response.getBody().getProperties()).containsEntry("code", "INTERNAL_ERROR");
    assertThat(output.getAll()).contains("Неожиданная ошибка API", "java.lang.IllegalStateException")
        .doesNotContain("private@example.test", "confidential-body", "sample-cookie", "sample-csrf",
            "private-password", "private-hash", "/example.test");
  }
}
