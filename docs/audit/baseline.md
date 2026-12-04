# Baseline

- CI on `main`: green (checked by the lead, not re-checked here).
- Worker: `cd worker && npm test` - 107 pass, 0 fail. `npm ci` fails with EUSAGE because `worker/package-lock.json` is missing (no dependencies, so tests still run).
- Windows: `ELECTRON_SKIP_BINARY_DOWNLOAD=1 npm ci --ignore-scripts && npm test` - 447 pass, 0 fail. Node here is v22 while `engines` asks for >=24 (EBADENGINE warning only).
- Windows `npm audit --omit=dev`: 0 vulnerabilities.
- Locale parity: 6 Windows locale files have the same 662 keys; Android values-de/es/fr/it/nl have the same 544 keys each.
- Git: working tree clean before and after; history is one squashed import commit; no private keys or client secrets found by pattern search.
- Not run: Gradle (forbidden), lint, emulator, screenshots, any network call to production.
