# wsgd-codec

A Java library that decodes and encodes binary messages from descriptions in the
Wireshark Generic Dissector (WSGD) format: `.wsgd` and `.fdesc` files.

Status: build and checks in place (0.0.2). There is no usable code yet.

## Limits of use

`wsgd-codec` is not intended for critical use. It is neither designed nor
qualified for cases where an error could put people in danger. Integrators must
carry out their own safety analysis.

## Documentation

- [Context, stakeholders and actors](docs/requirements/context.md)
- [Glossary](docs/requirements/glossary.md)
- [Functional requirements](docs/requirements/functional-requirements.md)
- [Quality requirements](docs/requirements/quality-requirements.md)
- [Traceability matrix](docs/requirements/traceability-matrix.md)
- [Construct matrix](docs/requirements/construct-matrix.md)
- [Language ambiguities](docs/requirements/language-ambiguities.md)
- [Threat model](docs/security/threat-model.md)
- [Architecture](docs/architecture/README.md)
- [Architecture decisions](docs/adr/README.md)
- [Public API](docs/api/public-api.md)

## Build

With JDK 25: `./mvnw clean verify`. See [CONTRIBUTING.md](CONTRIBUTING.md), and
[SECURITY.md](SECURITY.md) to report a vulnerability.

## Relation to WSGD

This is an independent project. It is based on the public WSGD documentation
alone and reuses neither the code nor the examples of WSGD.

## License

[Apache License 2.0](LICENSE).
