# Contributing

Code, comments, documents and file names are in English.

## Nothing from WSGD

WSGD is under the GNU GPL, version 2 or later. This project is under the Apache
License 2.0 and works from the public WSGD documentation alone.

Each pull request confirms that it contains **no code and no example taken from
WSGD** (QR-LEG-001). Test descriptions and messages must be original.

## Build

You need JDK 25. The Maven Wrapper downloads the right version of Maven.

| Command | Use |
|---|---|
| `./mvnw clean verify` | Every check of an ordinary build |
| `./mvnw license:format` | Adds missing licence headers |
| `./mvnw clean verify -P release-check` | Adds the mutation score and the bill of materials |
| `./mvnw clean test -P fuzz` | Fuzzing, one hour for each class of `src/fuzz/java` |

On Windows, use `mvnw.cmd`.

## Rules checked by the build

- At least 90% of branches covered, and 95% in the core.
- A comment on every class and method, tests included.
- No cycle between internal packages, and only the dependencies of
  [structure.sysml](docs/architecture/structure.sysml).
- No network, process or reflection. Files are read by the loader only.
- No compiler warning, and no SpotBugs finding.
- A licence header in every source file.

A release also needs a mutation score of 80%, and 90% in the core.

## Tests

- Cite the identifier of the requirement that a test verifies.
- For a rule that must hold for any value, use `PropertyRunner.forAll`. A failure
  gives its seed. To replay it:
  `./mvnw test -Dtest=<class> -Dwsgd.property.seed=<seed>`.
- A fuzz test is one class, named `*Fuzz`, with one method annotated with
  `@FuzzTest(maxDuration = "1h")`. Keep an input that reveals a fault as an
  ordinary test.

## Commits and versions

- Commit messages follow [Conventional Commits](https://www.conventionalcommits.org/en/v1.0.0/),
  for example `feat(parser): parse enum definitions`.
- Versions follow [Semantic Versioning](https://semver.org/). Tags have no `v`
  prefix.
