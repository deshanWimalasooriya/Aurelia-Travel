## What and why

<!-- One or two sentences. Reference the finding ID(s) from docs/AUDIT_FINDINGS.md, e.g. "Fixes SEC-01". -->

## How it was tested

<!-- Tests added or updated; manual steps if any. -->

## Checklist

- [ ] Finding ID(s) in the title, e.g. `fix(auth): ... (SEC-01)`
- [ ] Bug/security fix includes a regression test that failed before the fix
- [ ] CI is green
- [ ] Authorization: every new or changed endpoint checks who may call it and who owns the data
- [ ] No secrets, tokens, or hardcoded URLs; new config added to `.env.example`
- [ ] Schema change is a **new** migration with a working `down()` (no edits to applied migrations)
- [ ] `docs/AUDIT_FINDINGS.md` updated (mark fixed findings ✅)
