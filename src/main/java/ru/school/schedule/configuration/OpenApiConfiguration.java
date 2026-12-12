package ru.school.schedule.configuration;

import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.HeaderParameter;
import java.util.Set;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Описывает CSRF-заголовок для выполнения изменений в локальном Swagger UI. */
@Configuration
class OpenApiConfiguration {
  private static final Set<PathItem.HttpMethod> WRITES = Set.of(
      PathItem.HttpMethod.POST, PathItem.HttpMethod.PUT, PathItem.HttpMethod.PATCH,
      PathItem.HttpMethod.DELETE);

  @Bean
  OpenApiCustomizer describeCsrfHeader() {
    return api -> api.getPaths().forEach((path, item) -> {
      if (path.startsWith("/api/")) {
        item.readOperationsMap().forEach((method, operation) -> {
          if (WRITES.contains(method)) {
            operation.addParametersItem(new HeaderParameter()
                .name("X-CSRF-TOKEN")
                .description("Токен из GET /api/auth/csrf для текущей сессии")
                .required(true)
                .schema(new StringSchema()));
          }
        });
      }
    });
  }
}
