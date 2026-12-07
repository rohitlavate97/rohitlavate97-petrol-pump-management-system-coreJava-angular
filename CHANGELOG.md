# Changelog

All notable changes to this project are documented here.
Format: [Keep a Changelog](https://keepachangelog.com/en/1.1.0/); versioning: [SemVer](https://semver.org/).

## [Unreleased]

### Added — Phase 1A: backend scaffold & configuration
- Monorepo layout with `backend/` (Maven, Java 21) and reserved `frontend/`.
- Layered package structure under `com.petrolpump` with documented responsibilities.
- SLF4J + Logback logging with console and rolling file output.
- Layered configuration: `application.properties` → `PPMS_*` environment variables → `-D` system properties.
- Validated, immutable configuration records: `ApplicationInfo`, `ServerConfig`; `Environment` enum.
- `PetrolPumpApplication` bootstrap with fail-fast configuration errors and a JVM shutdown hook.
- 31 unit tests (JUnit 5).
- README, development plan with sub-phase roadmap, Core Java concepts reference.
