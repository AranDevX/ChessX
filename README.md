# ChessX

An Android chess game-analysis app written in Kotlin with Jetpack Compose.
It imports PGN games, shows them on an interactive board, and reviews them with
a real chess engine: **Stockfish 19**, built from the official source for
Android, bundled in the APK and driven over the Universal Chess Interface (UCI).
There is no external app and no engine binary to install separately. If
Stockfish cannot run on a device, a small built-in Kotlin engine takes over.
The one optional use of the network is importing your own recent games from
Chess.com, and only when you press that button.

## What works today

- **Import a PGN**: paste it, share it from another app, or open a `.pgn` file.
- **Interactive board**: legal moves only, castling, en passant, promotion
  picker, check and checkmate detection, board flipping.
- **Move navigation**: step controls, clickable move list, last-move and check
  highlights.
- **Play on**: tap pieces to play moves. A move that differs from the PGN starts
  a variation (the rest of the line is replaced); **Back to PGN** restores the
  original game.
- **Automatic game review**: the review starts by itself as soon as a game is
  opened; **Stop** cancels it and **Analyze** / **Re-analyze** runs it again.
  Stockfish scores every position and the moves are labelled Best, Good,
  Inaccuracy, Mistake, Blunder or Sacrifice (and Book for opening theory). An
  accuracy percentage and a list of serious errors are shown for both players.
- **Best-move arrow**: for the position on screen, the engine's suggestion for
  the side to move is drawn as a translucent blue arrow (and its two squares
  are tinted). It updates position by position while the review runs, so the
  hint for the position you are looking at appears as soon as that position
  has been searched.
- **Evaluation bar with score**: the bar next to the board shows White's share
  (growing from the bottom) and writes the score on it, e.g. `+1.2`, `-0.5` or
  `+M3`.
- **Opening recognition**: games are matched against a bundled book of about
  3,900 named theory lines (ECO A00–E99). The review card names the
  opening (e.g. "Italian Game: Giuoco Piano (C50)") and says through which move
  the game stayed in theory. Moves inside the book are labelled **Book** (`B`)
  and are excluded from accuracy, so copying a known opening can never be
  scored as a mistake.
- **Plain-language explanations**: under the board, every labelled move gets one
  sentence, e.g. `Blunder — allows a forced mate in 2. Better was Qb6.` or
  `Inaccuracy — gives up 0.9 pawns. Better was Nf3.`
- **Retry a blunder**: when the move on screen is a Mistake or Blunder, **Try
  again** takes it back and pre-selects the piece that moved. Play your own
  move and the app says at once whether it was the engine's choice or what the
  engine preferred instead. **Back to PGN** restores the game.
- **Practise your mistakes**: the review card lists up to four mistakes and
  blunders from both players ("13. Rxd7 ? — try again"); tapping one jumps
  straight to the position before it, ready for your attempt.
- **Puzzle drill**: the same card can turn up to five of those mistakes into a
  scored drill. Each puzzle is set up again, the engine's move stays hidden until
  you answer, and the card keeps the score ("Puzzle 2 of 4 · 1 point") and ends
  with a summary. A move the engine would have played itself is never used as a
  puzzle, because there would be no better move to find.
- **Phase insights**: each player's accuracy is also split into Opening,
  Middlegame and Endgame, e.g. `Opening 100% · Middlegame 78% · Endgame 91%`.
  The opening ends where the book ends (or after ten plies if nothing was
  recognised) and the endgame starts when both sides together have at most a
  queen and a rook of pieces left.
- **Chess.com import**: type your Chess.com username in the import card and the
  ten newest finished games are listed with their result, time control and date;
  tap one to review it. ChessX contacts `api.chess.com` only when you press the
  button, keeps the fetched games in memory only, and stores neither the username
  nor the games. Everything else in the app works offline.

## Build and test

`java` is not on PATH on this machine, so point Gradle at Android Studio's JDK:

```powershell
$env:JAVA_HOME="E:\AI\Android Studio\jbr"
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug
```

- APK: `app\build\outputs\apk\debug\app-debug.apk` (about 89 MB, because the
  Stockfish executable with its neural network is inside it).
- Unit tests: 122 tests covering the rules engine, SAN parsing, PGN replay,
  evaluation, search, UCI parsing/protocol, the review, opening recognition,
  the phase split, the explanation wording, the retry list and the puzzle drill.
- Individual test class in Android Studio: right-click it and choose **Run**.
  In the terminal: `.\gradlew.bat :app:testDebugUnitTest --tests "com.example.chessx.chess.MoveGeneratorTest"`.

The Stockfish binary is checked in at
`app/src/main/jniLibs/arm64-v8a/libstockfish.so`. It is built from the official
Stockfish `sf_19` source (`ARCH=armv8 COMP=ndk`, NDK r27c) with no source
changes and one linker flag, `-Wl,-z,max-page-size=16384`. That flag makes all
loadable segments 16 KB-aligned, so the binary also runs on Android 15+ devices
using 16 KB memory pages (Android Studio warns about misaligned libraries
otherwise). The network (`nn-1a298aa575a0.nnue`) is embedded as in the official
release. See `app/src/main/assets/stockfish/SOURCE.txt` for the exact build
command.

It is packaged as a native library and extracted at install time
(`useLegacyPackaging`), because Android 10+ does not allow an app to execute
files it wrote to its own data directory. The installer's native library
directory is executable.

## Code layout

| Path | Contents |
|---|---|
| `app/src/main/java/com/example/chessx/chess/` | Pure Kotlin chess rules: `Position`, move generation, SAN, PGN replay. No Android imports, so it runs in plain JVM tests. |
| `.../engine/AnalysisEngine.kt` | The interface the review uses, plus the shared mate-score conversion. |
| `.../engine/OpeningBook.kt` | Recognises opening theory from the move list: longest book prefix and the deepest named line. Pure Kotlin, so it is unit-tested. |
| `.../engine/OpeningBookStore.kt` | Loads and caches `assets/openings/openings.tsv` (Android side only). |
| `.../engine/MoveExplanations.kt` | Turns a label into one beginner-friendly sentence ("Blunder — drops 5.2 pawns. Better was ..."). |
| `.../engine/GamePhases.kt` | Splits a game into opening, middlegame and endgame and reports accuracy per phase. Pure Kotlin. |
| `.../engine/UciEngine.kt` | Speaks UCI to a child process: handshake, `position`, `go`, parsing `info`/`bestmove`, timeouts and clean shutdown. |
| `.../engine/Stockfish.kt` | Finds the bundled binary and chooses the Stockfish review settings. |
| `.../engine/Evaluator.kt` | The fallback engine's material + piece-square-table evaluation. |
| `.../engine/ChessEngine.kt` | The fallback engine: negamax with alpha-beta, iterative deepening, move ordering and quiescence. |
| `.../engine/GameAnalyzer.kt` | Runs an engine over a whole game, turns score losses into labels, and builds player reports. |
| `.../pgn/PgnParser.kt` | Tolerant PGN reader (headers, comments, variations, NAGs, coordinate moves). |
| `.../net/ChessCom.kt` | Builds the Chess.com API URLs, parses the JSON and fetches recent games with friendly errors. URL building and parsing are plain Kotlin, so they run in JVM tests. |
| `.../net/Json.kt` | A small JSON reader, enough for the Chess.com answers and dependency-free. |
| `.../ui/Drill.kt` | The puzzle drill as plain Kotlin: which mistakes become puzzles, scoring, and the wording. Unit-tested without Android. |
| `.../ui/` | Compose screens: home/import, board, game screen, review widgets, drill card. |
| `app/src/main/jniLibs/arm64-v8a/libstockfish.so` | Bundled Stockfish 19 executable (arm64, 16 KB-aligned). |
| `app/src/main/assets/stockfish/` | Stockfish licence (GPLv3) and source information. |
| `app/src/main/assets/openings/` | Opening book (`openings.tsv`), its CC0 licence and provenance. |

## How the review decides a label

Opening recognition comes first: the played moves are matched against the
bundled book, and every move up to the last known theory line is labelled
**Book**. Those moves are not graded and do not affect accuracy, because they
were not the player's own decision. The deepest matched line gives the name in
the review card.

1. **Stockfish 19** is started once per review. Each position is searched to
   depth 16, but never for more than one second. A whole game therefore takes a
   few seconds on a fast phone, or tens of seconds for a long game on a slow
   one; the progress row shows how far it has got and **Stop** cancels it.
   The review starts automatically when a game is opened. Each finished
   position immediately updates the evaluation bar and the best-move arrow, and
   the full summary and move badges appear when the last position is done.
   Depth 16 matters in sharp positions: a depth-12 search can miss a short
   forced mate and mislabel the winning move.
2. A move is judged by comparing the score before it with the score after it.
   Both searches use the same time and depth limits, so the comparison is fair.
   (The built-in fallback engine goes further and scores the played move inside
   the *same* search as the best move, which removes horizon effects.)
3. The score difference (centipawn loss) becomes a label. With Stockfish:
   - 250+ → Blunder
   - 100+ → Mistake
   - 50+ → Inaccuracy
   - 15 or less, or the engine's own choice → Best
   - otherwise → Good

   The fallback engine uses gentler thresholds (400 / 200 / 80) because a
   shallow search's scores move around more.
   A move that still leaves the player at least two pawns ahead is never
   labelled worse than **Good**: throwing away part of a won position is not
   the same as throwing away the game.
4. A move is marked **Sacrifice** (`‼`) when it offers material — the moved
   piece is worth at least two pawns more than what it captured, the opponent
   can capture it, and either the piece is undefended or the opponent's cheapest
   attacker is worth less than it. The label also requires the engine to think
   the position is still fine (loss ≤ 90 cp).
5. Accuracy is `100 × e^(−average loss / 250)`, with single losses capped at
   500 cp so one missed mate does not zero out a whole game. The same formula
   is applied per phase for the Opening / Middlegame / Endgame split.

The move the engine itself would play is never labelled as an error. In a lost
position every move may lose, and calling the engine's own choice a blunder is
not useful feedback. There is one exception: if the game was not lost and the
move walks into forced mate, it is a **Blunder** even when the search picked it
as its best move.

## Opening data licence

`app/src/main/assets/openings/openings.tsv` contains ECO codes, opening names
and their main lines from the **Lichess opening database**
(<https://github.com/lichess-org/chess-openings>), which is released under
**CC0 1.0 Universal** (public domain dedication). The file was only repackaged:
five tab-separated files merged into one, move numbers removed. `COPYING.txt`
and `SOURCE.txt` next to the data record the licence and the exact source. The
matching code in `engine/OpeningBook.kt` is original ChessX code.

## Stockfish licence

Stockfish is free software under the **GNU General Public License v3**. The full
licence text is bundled in `app/src/main/assets/stockfish/COPYING.txt`, and
`SOURCE.txt` records the exact release, where to get the corresponding source
(the official `official-stockfish/Stockfish` repository, tag `sf_19`) and how
the bundled executable was built. ChessX changes no Stockfish source code; it
only builds the official source with a 16 KB page-size linker flag and talks to
the engine over UCI.

## Known limits

- The bundled Stockfish binary is **arm64 only**. On a 32-bit or x86 device the
  app still installs, but the review uses the built-in Kotlin engine and the
  summary card says "ChessX engine". The same fallback happens if a device
  refuses to execute the bundled binary.
- The APK is large (~89 MB) because Stockfish 19 embeds its neural network.
  Starting the engine takes roughly a second; the first reviewed position waits
  for that.
- Reviews are not saved; rotating the phone or leaving the screen drops them
  and starts the automatic review again.
- Playing a different move creates a variation and cancels the review of the
  old line; press **Analyze** to review the variation. **Back to PGN** restores
  and re-reviews the original game.
- Variations replace the rest of the line (no variation tree yet). Retrying a
  mistake, practising one from the review card or answering a puzzle therefore
  drops the moves after it until **Back to PGN** (or the end of the drill) is
  pressed.
- Chess.com import needs an internet connection. It reads your public games from
  `api.chess.com`; offline or when Chess.com is down the card says so, and
  pasting the PGN still works.
- A depth-limited engine can call a move a blunder that it would also have
  played itself. Those moves are still reviewed, but never offered for retry or
  as a puzzle, because there would be no better move to find.
- Only checkmate and stalemate end a game; 50-move, repetition and
  insufficient-material draws are not declared.
- Pieces are Unicode glyphs, so their look depends on the device font.
- The best-move arrow shows only the engine's first choice; there is no
  multi-move line or separate "show/hide hint" switch yet.
- The opening book matches the played move order only: the same position reached
  by a transposition is not recognised as theory. Book lines end where the
  bundled data ends (typically move 8–15), so deeper theory is graded like any
  other move.
- The engine interface is generic: a future step can add a "Play vs engine"
  mode without changing the review UI.
