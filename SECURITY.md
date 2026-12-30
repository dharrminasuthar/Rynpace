# Security Policy

## Supported Versions

Security fixes are maintained on the latest `main` branch and current release series (`1.x`, Android 10 / API 29+).

| Version | Supported |
| --- | :---: |
| `1.x` (`main`) | Yes |
| `< 1.0.0` | No — pre-release builds are unsupported |

## Reporting a Vulnerability

**Please do not open a public GitHub issue for security vulnerabilities.**

Instead, report vulnerabilities privately using **GitHub Private Vulnerability Reporting** (*Security → Advisories → Report a vulnerability* in this repository). If private advisories are unavailable, open a minimal issue asking the maintainer for a private security contact without disclosing exploit details.

### What to Include
- Affected component (e.g., AI Keystore vault, Privacy Lock PIN/lockout, encrypted backup format, local MCP/REST bridge, SSRF/URL filtering, Health Connect permission handling, or CSV export).
- Android API level and app version (`versionName` / `versionCode` or commit SHA).
- Minimal reproduction steps using **synthetic / fictional test data only** (never include real API keys, real health diaries, or personal photos).

### Response Expectations
- **Acknowledgement**: Within 3–5 business days.
- **Triage & fix plan**: Shared privately with the reporter once reproduced.
- **Disclosure**: Coordinated after a fix is merged to `main` and release notes are prepared.

## Security Design Principles in Rynpace
- **Local-first storage**: Health records stay in app-private Room/DataStore storage; Android Auto Backup and automatic device transfer are disabled (`allowBackup="false"` + explicit domain exclusions).
- **Encrypted secrets & backups**: AI provider credentials are protected via Android Keystore (`AiVaultRepository`); manual backups use password-derived AES-GCM encryption (`BackupRestoreManager`).
- **Explicit write approvals**: AI agents and the optional local MCP/REST bridge cannot mutate local logs without explicit user approval (`AgentApprovalCoordinator`), constant-time token verification, Host/Origin validation, and SSRF DNS protections (`IntegrationTransportPolicy`).
