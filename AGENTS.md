# Agent Instructions

## Toolchain
- Use the Maven Wrapper: `./mvnw` on Unix and `./mvnw.cmd` on Windows.
- Build with Maven `>= ${mavenVersion}` in `pom.xml` (currently `3.9.16`) and Java 11+; production bytecode and APIs must remain Java 8 compatible (`maven-enforcer-plugin` and `animal-sniffer-maven-plugin` enforce this, and `maven-compiler-plugin` builds with `-Xlint:all`).

## Project Model
- This is a Maven plugin (`maven-plugin` packaging, goal prefix `gplus`); Mojo metadata comes from `@Mojo` and `@Parameter` annotations, which generate the plugin descriptor and `HelpMojo`.
- Preserve each Mojo's goal, default lifecycle phase, dependency-resolution scope, and parameter compatibility (including both standalone and Maven Site report Mojos) unless the change explicitly alters plugin behavior.
- Preserve `AbstractGenerateStubsMojo.resetStubModifiedDates` (`0L` stub timestamps, MGROOVY-187) so `maven-compiler-plugin` does not overwrite compiled Groovy classes with stub bytecode on forked or non-clean builds.
- Do not edit generated files in `target/`.

## Groovy and Compatibility
- Do not add production compile-time dependencies on Groovy APIs; Groovy is supplied by the consuming project at runtime (Groovy dependencies in `pom.xml` are `test`-scoped only).
- Use `ClassWrangler`, the existing classloader boundaries (`IncludeClasspath`), version checks, and `ReflectionUtils` to call version-dependent Groovy APIs.
- Keep `ForkedGroovyCompiler` and the serializable configuration models in `src/main/java/org/codehaus/gmavenplus/model` aligned when changing compilation, stub-generation, or Groovydoc options.
- Preserve clear exception translation around reflective calls; unwrap `InvocationTargetException` via `AbstractGroovyMojo.unwrapInvocationTargetException` before throwing `MojoExecutionException` (or `RuntimeException`) so Maven and IDEs surface the real underlying cause, and never replace a compatibility fallback with a hard dependency on one Groovy version.
- Preserve the Groovy coordinate split: `org.codehaus.groovy` for Groovy 2/3 and `org.apache.groovy` for Groovy 4+.
- Changes to reflection or compatibility code need focused tests and must pass the Groovy 2.5, 3, 4, 5.0, 5.1, 6, and 7 CI matrix in `.github/workflows/ci.yaml`.
- Treat `src/main/java/org/codehaus/gmavenplus/groovyworkarounds` as a compatibility boundary: preserve version guards and their rationale; update focused unit tests and an Invoker test when compiler behavior changes.
- Treat `src/main/java/org/codehaus/gmavenplus/javaparser` as upstream-derived compatibility code: retain provenance and update related language-level constants and feature mappings together.

## Tests
- Put isolated Mojo behavior, parameters, version gates, reflection failures, and utility behavior in `src/test/java` unit tests (JUnit 4 and Mockito).
- `src/it` intentionally contains one flat Maven Invoker project per distinct consuming-build workflow; it covers lifecycle wiring, classpaths, Groovy compilation, generated stubs, forked execution, Maven Site reports, reactor builds, and packaging boundaries that unit tests cannot establish.
- Add an Invoker project only for a new user-visible workflow or a regression whose consuming-build boundary is absent from `src/it/README.md`; otherwise extend the existing fixture that owns that boundary.
- Before running forked Invoker tests locally, generate `src/it/toolchains.xml` as documented in `DEVELOPER_NOTES.md`.
- Keep parameter-only changes without consuming-build output, version gates, and reflection failures in focused unit tests; do not add configuration cross-products mechanically.

## References
| Need | File |
|---|---|
| Build, plugin metadata, enforcer/animal-sniffer, and Invoker configuration | `pom.xml` |
| CI compatibility matrix | `.github/workflows/ci.yaml` |
| Common local, forked-IT, release, and maintenance commands | `DEVELOPER_NOTES.md` |
| Invoker workflow coverage and add-test criteria | `src/it/README.md` |
| Project and user documentation | `README.md` |
| Refreshing Groovy, Maven, and IT POM versions | `.agents/skills/update-all-versions/SKILL.md` |
