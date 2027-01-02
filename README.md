# LiftLog

A workout log for a home gym, built for fast entry between sets. One Compose Multiplatform 1.13.0 codebase builds an Android app and a Linux desktop app.

The program is a rolling queue of Upper A, Upper B and Lower. Every session is strictly upper-only or lower-only, and every superset pair needs no plate swap.

- **Workout** runs the session. Logging the first exercise of a pair moves focus to the second. Logging the second starts the rest timer.
- **History** shows each lift's estimated 1RM and volume per session, and every past session.
- **Plan** shows the queue, the program, a plate table for the barbell, and the spreadsheet import and export.
- **Body** logs weight, waist, shoulders, chest and flexed arms, and compares each week with the one before.

## Workout screen

- **Superset order.** Log rows follow the order you train in: Pair A set 1 exercise 1, Pair A set 1 exercise 2, Pair A set 2 exercise 1, and so on. A pair with fewer sets in one exercise drops out of the later rounds, and the rest then follows the one exercise left in the round.
- **Prefill.** The weight and reps start at last session's working set. A later set of the same exercise copies the set before it, so the weight never changes inside a pair.
- **ADD WEIGHT ↑.** When every set of an exercise hit the top of its rep range last time with a bare number, the weight goes up 2.5 kg and the badge shows. A band lift at the top of its range drops the band, so -20 kg becomes 0 kg. Reps like `2+4` (clean reps plus negatives) never trigger it.
- **Steppers.** Weight moves by -2.5, -1, +1 and +2.5 kg. Reps move by 1. Band lifts get a third row for negatives.
- **Rest timer.** 60 seconds after a pair's round, 105 seconds when the pair holds a squat or deadlift. `+15s` and `Skip` sit on the same strip. At zero the phone vibrates and beeps once, the desktop beeps once.
- **Plate badge.** Barbell lifts show the plates per side from the inventory: a 20 kg bar with 2×1.25, 2×2.5, 4×5, 2×10 and 4×20 kg plates, so 147.5 kg at most in steps of 2.5 kg. A weight the plates cannot make shows the nearest two.
- **Finish after Pair A.** One tap arms it. The session counts and the queue moves on as soon as Pair A is logged. If Pair A is already done, the same button finishes the session now.

## Default program

Each pair is a barbell and a dumbbell, a band or bodyweight lift and a dumbbell, or lifts on the machines, so nothing is reloaded in the middle of a pair.

| Session | Pair A | Pair B | Pair C |
|---|---|---|---|
| Upper A (18 sets) | Dumbbell floor press, banded pull-up | Dumbbell overhead press, barbell row | Dumbbell lateral raise, barbell curl |
| Upper B (18 sets) | Barbell bench press, one-arm dumbbell row | Feet-elevated push-up, banded chin-up | Dumbbell hammer curl, barbell skull crusher |
| Lower (16 sets) | Barbell Romanian deadlift, dumbbell Bulgarian split squat | Dumbbell calf raise, hanging knee raise | Leg curl, leg extension (2 sets each) |

The log starts empty with session 1, Upper A. Importing a spreadsheet replaces the program with the file's Plan sheet.

## Spreadsheet

Export writes a workbook with the sheets of `lifting-log.xlsx`:

- **Plan:** the title and notes, the exercise table and the plate table.
- **Log:** `Session #, Date, Workout, Step, Pair, Exercise, Set, Target, Last Time, Weight (kg), Reps, Next Target, Notes`. `Last Time` and `Next Target` are the file's own formulas unless the file says otherwise (below). Reps with negatives stay text, so `2+4` survives.
- **Body:** `Date, Morning Weight (kg), Waist (cm), Shoulders (cm), Chest (cm), Arms Flexed (cm), Notes`.

Export recalculates `Last Time` and `Next Target` with the file's formulas. A cell the file holds that differs from those formulas (hand-typed text, or a changed formula) is kept and written back as it was. A kept formula stays a formula only on the spreadsheet line it came from, because its references are relative, and becomes its value when the row moves. Logging a set in the app drops that row's kept `Next Target`.

Import merges by session and step. A logged set beats a blank row on either side. When both sides logged a different value for the same set, the file wins and the status line says how many. The session open on the phone only takes logged sets from the file. Sessions that hold a logged set count toward the queue. A session that lists different exercises in the file and in the app is never mixed: it is refused when both have logged sets, kept as it is when the file's copy is blank, and replaced by the file's copy when the app's copy is blank. Body rows on a date replace the app's rows for that date. A file that cannot be read is refused with the sheet, row and column in the message, and nothing changes. Files over 16 MiB, files that use the 1904 date system, workbook XML that is not UTF-8 or has a document type declaration, archives that expand to more than 64 MiB (skipped entries included) or hold more than 200 000 cells in all sheets, Logs that repeat a set number for one exercise in a session, and Plans that leave out a session, a pair or a rep range or give a pair other than two exercises are refused. So is a session with no logged set that holds typed values on a set the plan does not have. Starting a session that has no logged set rebuilds it from the plan by pair, exercise and set number and keeps the typed values of every set the plan has.

## Desktop

```
LiftLog [--data-dir DIR] [--window WxH] [--tab Workout|History|Plan|Body]
LiftLog --export FILE.xlsx
LiftLog --import FILE.xlsx
```

Data lives in `$XDG_DATA_HOME/liftlog/liftlog.json`, or `~/.local/share/liftlog/liftlog.json`. On Android it is the app's private files directory. A data file that cannot be read is reported and never overwritten. `--export` and `--import` run without a window.

If another window or a sync tool changes or removes the journal after it opens, saving stops rather than replacing the other copy. The same applies while a `liftlog.sync-conflict-*.json` file is present. Export your unsaved sets to a separate workbook, back up and reconcile the journal copies, then reopen the app and import the workbook. This is not live sync: avoid simultaneous edits on different devices. Desktop export refuses to write over the journal, including links to it.

Rest alerts use the device's elapsed time. Turning the phone or changing tabs keeps the deadline. The app plays a tone and vibrates when available; it does not schedule a system alarm or a notification after the app closes.

## Build and test

```
./gradlew :shared:desktopTest :androidApp:assembleDebug :androidApp:assembleRelease :desktopApp:createReleaseDistributable
```

- Compose Multiplatform 1.13.0's libraries need compileSdk 37.1, so the build uses compileSdk 37.1 with targetSdk 36 and minSdk 26. `-Pliftlog.compileSdk=36` is only for modules that do not build Android.
- The release key is in the git-ignored `.signing/`. `LIFTLOG_SIGNING_DIR` points a build on another host at a copy.
- The release APK is minified and shrunk with R8.
- The desktop release is a jlink runtime with an AOT cache (JEP 483). `-Pliftlog.aot=none` builds a plain runtime. The training run opens the app, so it needs a display such as `xvfb-run`.

The tests cover the plate calculator against the spreadsheet's plate table, progression and ADD WEIGHT, the superset order and rest rules, the rolling queue, the controller flow, the saved file on a real folder, and the spreadsheet round trip against a test workbook, `lifting-log.xlsx` (`shared/src/desktopTest/resources/`).

`scripts/capture-apksim.sh` drives the release APK in a headless apksim container and saves screenshots.
