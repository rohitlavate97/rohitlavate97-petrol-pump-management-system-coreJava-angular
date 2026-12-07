# Progress

Legend: ✅ done · 🔄 in progress · ⏳ not started

| Phase | Status | Notes |
|-------|--------|-------|
| 1A Backend scaffold & configuration | ✅ | 31 unit tests passing |
| 1B Architecture & design docs | ⏳ | Next |
| 2 – 28 | ⏳ | See [DEVELOPMENT_PLAN.md](DEVELOPMENT_PLAN.md) |

## Phase 1A — Backend scaffold & configuration ✅

| Commit | Functionality |
|--------|---------------|
| `chore: initialize monorepo with git and editor settings` | `.gitignore`, `.gitattributes`, `.editorconfig`, frontend placeholder |
| `build(backend): add Maven project descriptor for Java 21` | `pom.xml` |
| `feat(core): scaffold layered package structure` | 15 documented packages, `AppConstants` |
| `feat(logging): configure SLF4J with Logback` | `logback.xml`, `logback-test.xml` |
| `feat(config): add layered application properties loader` | `ApplicationProperties`, `ConfigurationException`, `.env.example` + 13 tests |
| `feat(config): add typed ApplicationInfo and ServerConfig records` | `Environment`, `ApplicationInfo`, `ServerConfig` + 13 tests |
| `feat(core): add application bootstrap with lifecycle and shutdown hook` | `PetrolPumpApplication` + 5 tests |
| `docs: add README with setup, configuration and author guide` | `README.md` |
| `docs(plan): add development roadmap with sub-phase split` | `DEVELOPMENT_PLAN.md` |
| `docs(java): add Core Java concepts reference for Phase 1A` | `docs/CORE_JAVA_CONCEPTS.md` |
| `docs: update progress and changelog for Phase 1A` | this file, `CHANGELOG.md` |

Acceptance criteria: all met (see DEVELOPMENT_PLAN.md).
