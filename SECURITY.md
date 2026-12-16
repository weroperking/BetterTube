# Security Policy

BetterTube takes security and user privacy seriously.

## Supported Versions

Security fixes are applied to the latest released version and the current `main` branch. Please update to the latest release before reporting an issue that may already be fixed.

## Reporting a Vulnerability

**Do not open a public issue for security vulnerabilities.**

Report privately through GitHub by opening a [Security Advisory](https://github.com/weroperking/BetterTube/security/advisories/new) for this repository if private reporting is enabled, or contact the maintainer directly via GitHub ([@weroperking](https://github.com/weroperking)) with:

- A description of the vulnerability and affected version/commit
- Steps to reproduce or a proof of concept
- Potential impact and any suggested mitigation
- Whether you would like attribution in the fix announcement

Please avoid accessing or modifying other users’ data, avoid public disclosure until a fix is available, and give the maintainer a reasonable opportunity to respond.

## What We Consider in Scope

- Vault encryption, PIN/backup handling, and key management
- Update APK download/signature/installation paths and public Downloads handling
- In-app browser/media sniffer and extractor handling of untrusted content
- File path handling, FileProvider exposure, backups, and export/import flows
- Authentication/session/cookie handling and any release/build supply-chain configuration

## Out of Scope / Please Be Careful

- Reports that depend on a compromised device, rooted device, or physical access to an unlocked device
- Denial-of-service from extreme inputs or resource exhaustion on the user’s own device
- Issues in third-party platforms or sites themselves
- Public issues containing sensitive reproduction data (tokens, cookies, vault files, personal media)

## Hardening Guidelines for Contributors

- Never log secrets, cookies, PINs, backup passwords, or encryption keys.
- Validate file paths, MIME types, deep-link parameters, and downloaded APKs before use.
- Keep update installs behind FileProvider/MediaStore URIs with temporary read grants; do not expose arbitrary files.
- Keep release signing keys and keystores out of source control.

Thank you for helping keep BetterTube and its users safe.
