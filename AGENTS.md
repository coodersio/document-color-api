# Repository Guidelines

## Project Structure & Module Organization

The Spring Boot source lives under `src/main/java/com/example/pdfcmyk`. `controller/` exposes the public HTTP API, `service/` contains PDF/ICC/Ghostscript/iText processing, `dto/` holds request and response payloads, `config/` contains runtime configuration helpers, and `exception/` centralizes error responses. Standard ICC profiles live in `icc/`; uploaded custom profiles are runtime data and should not be committed.

## Build, Test, and Development Commands

- `mvn -DskipTests compile`: compile/type-check without packaging.
- `mvn test`: run unit and integration tests.
- `mvn -DskipTests package`: build the runnable Spring Boot jar.

Do not commit logs, generated PDFs, temporary workspaces, or custom uploaded ICC files.

## Coding Style & Naming Conventions

Use Java 17 with 4-space indentation and Spring’s annotation-driven wiring. Keep packages lowercase, classes in PascalCase, and public request/response objects under `dto/`. Prefer descriptive camelCase method names. New tunables should be exposed through `application.yml` and environment variables.

## Testing Guidelines

JUnit 5 ships with the Spring Boot parent. Place tests under `src/test/java` mirroring the main package. Use focused unit tests for path safety, ICC mapping, and request validation. Use MockMvc or integration tests when endpoint behavior changes. Keep `mvn test` green before publishing.

## Configuration & Operations Notes

Set `ICC_PROFILES_DIR` for bundled profiles and `CUSTOM_ICC_DIR` for uploaded custom profiles in container deployments. Keep custom ICC files out of git. The source/version endpoints should be populated with build metadata when publishing container images.
