# Releasing

Two environments, one branch each.

| | **dev** | **prod** |
|---|---|---|
| Branch | `dev` (long-lived) | `main` |
| Trigger | **on demand**: a `dev-N` tag pushed from the tip of `dev` (`tools/tag_dev.sh`) | a `vX.Y.Z` tag on `main` |
| Output | GitHub **pre-release** "Dev build N" with an APK, never marked Latest | GitHub **Release** with APK + AAB, optional Play upload |
| App on the phone | **Puck Dev** (`dev.danielclements.puck.dev`) | **Puck** (`dev.danielclements.puck`) |
| Signed with | a separate dev key (debug key on forks) | release key |
| Approval | none | optional reviewer gate on the `prod` environment |

The dev app has its own application id, so it installs *beside* the real one
and never touches its pairings. Dev builds get `versionCode` from the tag's
number (`dev-46` is 46), so each new one upgrades the last.

## Day to day

```
feature branch ──PR──▶ dev ──(test the dev APK on a phone)──PR──▶ main ──tag──▶ release
```

1. Branch from `dev`, open a PR **into `dev`**. CI runs tests and lint, a minified
   build, and commitlint on the PR (the first two in parallel).
2. Merge. Merging does **not** publish anything; CI only runs the checks. When
   you want a build to try on a phone, cut one:

   ```bash
   git checkout dev && git pull
   tools/tag_dev.sh          # tags the tip of dev as dev-N and pushes the tag
   ```

   That starts the **Dev release** workflow, which verifies the tag is on `dev`,
   runs the tests, and publishes a `dev-N` pre-release (the ten newest are
   kept). Install the APK from the
   [Releases page](https://github.com/iamclements/puck/releases) and try it.
   Dev builds are listed as pre-releases and are never "Latest", so the
   download link on the README keeps pointing at the real release.
3. When `dev` is good, open a PR `dev` → `main` (a merge commit or squash, as
   you prefer). CI runs again.
4. To release, bump `versionName` and `versionCode` in `app/build.gradle.kts`
   (on `dev`, so it is tested first), add
   `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`, and merge to
   `main`. Then tag main:

   ```bash
   git checkout main && git pull
   git tag v1.4.2 && git push origin v1.4.2
   ```

5. `Release` runs. **verify** refuses the tag unless it is `vX.Y.Z`, on `main`,
   equal to `versionName`, and has a higher `versionCode` than the last release
   (`tools/check_release.py`). Then **release** waits on the `prod`
   environment (if reviewers are set), tests, builds the signed APK and AAB, and
   publishes the GitHub Release with notes generated from Conventional Commits.
6. After release, merge `main` back into `dev` so they do not drift. `dev` is
   protected, so open a PR from `main` into `dev` and merge it with a merge
   commit.

## Distribution channels

- **GitHub Releases:** automatic, above.
- **IzzyOnDroid:** pulls the signed APK directly from tagged GitHub Releases
  (`vX.Y.Z`) and reads the store title, descriptions, changelogs, icon, feature
  graphic and screenshots from `fastlane/metadata/android/en-US/`.
- **F-Droid:** builds from the tag on its own servers; nothing to upload. The
  recipe's `UpdateCheckMode` only matches `vX.Y.Z` (with `AutoUpdateMode:
  Version v%v`), so `dev-N` pre-releases are never picked up. Store text and
  graphics come from `fastlane/metadata/android/en-US/`. Bump
  `CurrentVersion`/`CurrentVersionCode` in `docs/fdroid/` if you keep the local
  draft in sync by hand.
- **Google Play:** set the repository **variable** `PLAY_UPLOAD=true` and the
  **secret** `PLAY_SERVICE_ACCOUNT_JSON` (a Play Console service account with
  release permission). Each release then uploads the AAB to the **internal**
  track. Put that secret in the `prod` environment. Promote to
  closed/production by hand in Play Console. Do this only
  after the app has been created in Play Console and its first upload made
  manually.

## One-time repository setup

- **Environments** (Settings → Environments): `dev` and `prod`. On `prod`, add
  yourself under *Required reviewers* to approve every release.
  Under *Deployment branches and tags* choose *Selected*, and add a **tag**
  rule: `v*` for `prod`, `dev-*` for `dev`.
- **Secrets**, as **environment** secrets, never repository ones:
  `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`,
  `ANDROID_KEY_PASSWORD`. A repository secret can be read by any workflow
  anyone with push access adds to any branch, which skips the `prod` approval.
- **Two different keys.** `prod` holds the release key. `dev` holds its own:
  it has no approval step, and anyone who can push a tag can run an edited
  workflow there, so it must not hold anything that can sign the real app.
- Keep a copy of the release key and its passwords somewhere off the build
  machine. GitHub cannot show a secret again once it is saved.
- **Branch protection** (Settings → Branches), for `main` and `dev`: require a
  pull request (no approvals, so one maintainer can still merge) and the
  `Tests and lint`, `Minified build`, `commitlint` and `Analyze (java-kotlin)`
  checks. Block force pushes and deletion, and apply the rules to
  administrators too. Tags are not affected.
- Default branch can stay `main`.

## Automation that runs by itself

- **Dependabot** opens dependency PRs against **`dev`** (weekly, grouped, with
  `chore(deps)` / `ci(deps)` titles so commitlint passes). They are tried in a
  dev build before they can reach `main`.
- **CodeQL** scans the Kotlin code, the Python tooling and the workflows on every
  push and PR to `main`/`dev` and weekly. Findings are under Security →
  Code scanning.

Both of these are read from the **default branch**, so a change to
`.github/dependabot.yml` or the CodeQL schedule only takes effect once it has
been promoted from `dev` to `main`.

## Guardrails worth knowing

- Tags that are not `vX.Y.Z`, or are not on `main`, never publish.
- Re-running a failed `Release` job re-runs from the same tag; if it failed
  after the GitHub Release was created, delete that release before retrying.
- Dev builds are minified like production ones, so R8 problems show up on `dev`
  rather than on release day.
