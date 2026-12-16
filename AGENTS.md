# ChessX — project notes

Android chess game-review app (Kotlin + Jetpack Compose) with bundled Stockfish 19 over UCI.

- Remote: https://github.com/AranDevX/ChessX (private)
- Main branch: `main`. Release `v1.0` carries the debug APK.

## Backup rule for this repo

Follow the global rule: **back up before risky changes.**
Concretely, before a refactor or anything that could break the app:

```
git tag -a backup-<YYYY-MM-DD-HHMM> -m "before <change>"   # or a wip/ branch
git push origin backup-<YYYY-MM-DD-HHMM>
```

`backup-2026-12-16` is the known-good 1.0 baseline (also tagged `v1.0`).
Restore with `git switch -c restore backup-2026-12-16` — never `reset --hard` over work that is not
already backed up.

## Do not commit / do not delete

- `ideas/` — reference APKs of other chess apps (265 MB, local only, git-ignored). Not ours; keep.
- `local.properties`, `app/build/`, `.gradle/`, `.kotlin/` — machine/build data, ignored.
- The APK is a build output; it belongs in a GitHub Release, not in git.

## Build & verify (Windows)

```
$env:JAVA_HOME="E:\AI\Android Studio\jbr"
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
```

- 102 unit tests must pass; `:app:lintDebug` must stay free of code-level warnings
  (ignore only `GradleDependency`, `NewerVersionAvailable`, `UnusedResources`, `ObsoleteLintCustomCheck`).
- APK: `app\build\outputs\apk\debug\app-debug.apk` (~89 MB, dominated by the Stockfish binary).
- 16 KB check: `zipalign -c -P 16 -v 4 <apk>` must print "Verification successful".

## Engine / licence facts

- `app/src/main/jniLibs/arm64-v8a/libstockfish.so` is Stockfish 19 (GPLv3), rebuilt from official
  `sf_19` source with NDK r27c and `-Wl,-z,max-page-size=16384`, static, stripped.
- Rebuild instructions and source provenance live in `app/src/main/assets/stockfish/SOURCE.txt`;
  `COPYING.txt` is the GPL text. Keep both accurate when touching the binary.
- If the binary cannot run, the app falls back to the Kotlin `ChessEngine`; the UI shows which one
  ran ("Stockfish 19" vs "ChessX engine").
