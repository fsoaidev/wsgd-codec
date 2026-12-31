# Contributing

Code, comments, documents and file names are in English.

## Nothing from WSGD

WSGD is under the GNU GPL, version 2 or later. This project is under the Apache
License 2.0 and works from the public WSGD documentation alone.

Each pull request confirms that it contains **no code and no example taken from
WSGD** (QR-LEG-001). Test descriptions and messages must be original. The texts that
WSGD shows are not copied either: tell its results in your own words. A test checks the
words of the tables in `src/test/resources/wsgd-comparison`.

## Build

You need JDK 25. The Maven Wrapper downloads the right version of Maven.

| Command | Use |
|---|---|
| `./mvnw clean verify` | Every check of an ordinary build |
| `./mvnw license:format` | Adds missing licence headers |
| `./mvnw clean verify -P release-check` | Adds the mutation score and the bill of materials |
| `config/sysml/check-model.sh` | Checks the SysML model, on Linux |
| `config/release/try-publication.sh` | Rehearses the publication on Linux, with a key made for the trial. Sends nothing |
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
- Dependencies only under the licences accepted by
  [ADR 0024](docs/adr/0024-dependency-licences.md) (QR-LEG-002).

A release also needs a mutation score of 80%, and 90% in the core.

## Tests

- Cite the identifier of the requirement that a test verifies.
- For a rule that must hold for any value, use `PropertyRunner.forAll`. A failure
  gives its seed. To replay it:
  `./mvnw test -Dtest=<class> -Dwsgd.property.seed=<seed>`.
- A fuzz test is one class, named `*Fuzz`, with one method annotated with
  `@FuzzTest(maxDuration = "1h")`. Keep an input that reveals a fault as an
  ordinary test.

## Defects

A defect is any result that differs from a requirement or from the documentation,
whoever finds it: a user, a review, fuzzing or a release check.

1. **Ticket.** Open one with the form "Defect". A vulnerability follows
   [SECURITY.md](SECURITY.md) instead. A defect of code that is not merged yet needs
   no ticket.
2. **Cause.** Write in the ticket why the result is wrong, and why no check found it.
   Look for the same cause elsewhere.
3. **Test.** Add a test that fails because of the defect. It stays as a
   non-regression test, and cites the requirement.
4. **Correction.** Correct the code in the same pull request, with a commit `fix(...)`
   and `Closes #<ticket>`. If a requirement or a document was wrong, correct it too.
5. **Closure.** The ticket closes when the pull request is merged. The changelog
   mentions the correction if a released version had the defect.

## Commits and versions

- Commit messages follow [Conventional Commits](https://www.conventionalcommits.org/en/v1.0.0/),
  for example `feat(parser): parse enum definitions`.
- Versions follow [Semantic Versioning](https://semver.org/). Tags have no `v`
  prefix.

## Release

For the project owner.

### Every version

1. Merge the pull request that sets the version in the POM, the date of the archives
   and the changelog.
2. Start the workflow `release-check` on `main`, and wait until every job succeeds.
3. Tag this commit, and publish the release on GitHub. The workflow `release` builds
   the tag, attests the library and its bill of materials, and attaches them. It refuses a
   commit without a successful `release-check`.
4. Check and install the attached library as the [README](README.md) says, and try it from
   an empty project. Build the tag too, and compare.

### Version for Maven Central

Only 0.3.0, then 1.0.0 ([ADR 0027](docs/adr/0027-publication.md)). A version published on
Maven Central can never be changed nor removed. The workflow `release-check` rehearses
this procedure for every version, so that it stays ready.

1. Follow the steps above.
2. Start the workflow `publish`. In "Use workflow from", keep the branch `main`: the tag
   goes in the field below. The workflow refuses another branch, a tag that differs from
   the version of the POM, a `SNAPSHOT` version, and a commit without a successful
   `release-check`.
3. Approve the job in the environment `maven-central`. It signs the files, sends them,
   and waits until Maven Central has checked them.
4. Look at the deployment on the [portal](https://central.sonatype.com/publishing/deployments),
   then click on "Publish". If the workflow failed or if something is wrong, click on
   "Drop" instead: nothing is public yet.
5. Try the version of Maven Central from an empty project.

Two launches failed before version 0.3.0 was sent. Neither sent anything:

| Failure | Cause | Correction |
|---|---|---|
| The job "Check the tag" refuses to start | The workflow was started from the tag, not from `main` | Start it again from `main` |
| `premature end of stream in PartialInputStream` when signing | `MAVEN_GPG_KEY` held only a part of the private key | Copy the whole key, from its `BEGIN` line to its `END` line, then use "Re-run failed jobs" |

The environment `maven-central` holds four secrets, `MAVEN_GPG_KEY`,
`MAVEN_GPG_PASSPHRASE`, `CENTRAL_USERNAME` and `CENTRAL_PASSWORD`, and one variable,
`GPG_KEY_FINGERPRINT`. It needs the approval of the project owner, and accepts the
branch `main` only.
