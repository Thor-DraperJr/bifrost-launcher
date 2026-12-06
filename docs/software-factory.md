# Bifrost Launcher Software Factory

Deterministic build, test, and side-by-side device verification loop for Bifrost Launcher (reconciled from Kvaesitso fork branches `thor/s23-prep` and `fleet/phase2-prune`).

## Loop

1. Create an isolated Git worktree off `bifrost/main` per refactor or feature ticket.
2. Implement one bounded spec change (for example, `applicationId` cutover to `com.thordraperjr.bifrost` and Bifrost branding).
3. Run `./scripts/factory-verify.sh` to execute Gradle unit tests and debug APK assembly (`--release` for release APK).
4. Install side-by-side (`com.thordraperjr.bifrost`) on Galaxy S23 over `wg_mobile` ADB without replacing the active `HOME` role.
5. Human review gate before promoting to S23 `HOME` or Inga's Z Fold5.
