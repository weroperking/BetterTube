## Summary

<!-- What changed and why? Link related issues with "Fixes #123". -->


## Type of Change

- [ ] Bug fix
- [ ] New feature / UI improvement
- [ ] Extractor / platform support
- [ ] Documentation / screenshots
- [ ] Build / CI / maintenance

## How Was This Tested?

<!-- Paste exact commands and outcomes. Example:
./gradlew :app:testDebugUnitTest --no-daemon -> BUILD SUCCESSFUL
./gradlew :app:assembleDebug --no-daemon -> BUILD SUCCESSFUL
python3 .github/ci/run_engine_matrix.py --validate-only -> passed
-->


## Screenshots / Recording (UI changes)

<!-- Add before/after or new screenshots under docs/screenshots/ if permanent. -->


## Checklist

- [ ] Focused change; unrelated files/refactors are not included.
- [ ] All user-facing strings are in `app/src/main/res/values/strings.xml` and use resources.
- [ ] Colors use theme tokens (no hardcoded UI colors).
- [ ] Existing `Modifier.testTag(...)` contracts are preserved or tests were updated intentionally.
- [ ] Regression tests added/updated; existing tests were not weakened.
- [ ] Full `:app:testDebugUnitTest` suite passes.
- [ ] `:app:assembleDebug` succeeds for build/UI changes.
- [ ] Engine workflow checks pass when extractors/catalog/engine code changed.
- [ ] Docs/README/screenshots updated when behavior or UI changed.
- [ ] No secrets, keystores, `.env`, or `local.properties` committed.
- [ ] Signing configuration blocks in `app/build.gradle.kts` were not modified.
- [ ] `git diff --check` passes and diff has been reviewed.

## Notes / Limitations

<!-- Anything reviewers should know, follow-up issues, or intentional tradeoffs. -->
