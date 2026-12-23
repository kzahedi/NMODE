# ISEE

ISEE (Integrated Structure Evolution Environment) evolves recurrent neural networks that control simulated robots. It changes both the structure and the weights of the networks. It also has tools to analyse how a network behaves.

The code is from 2002 to 2008 and is written in Java.

## State

ISEE is being refactored. The plan is in [doc/refactoring/PLAN.md](doc/refactoring/PLAN.md).

Phase 0, the safety net, is done. The original code is in `legacy/src`, unchanged. It builds with today's Java. Tests compare it with recorded data. New modules will be built beside it and checked against it. There is no new module yet, only a clickable draft of the new interface:

```
./gradlew :mockup:run
```

The draft uses small stand-ins for the evolution, the simulator and the analysis. Its numbers mean nothing.

## Build and test

You need Java 25. With Java 17 or later, Gradle downloads Java 25 for the build. You do not need to install Gradle.

```
./gradlew build
```

This compiles everything and runs the tests. The test report is `legacy/build/reports/tests/test/index.html`.

Only the tests:

```
./gradlew :legacy:test
```

`sin`, `cos` and `exp` can differ in the last digits between processors. This runs the tests with Java's own versions, which are the same everywhere:

```
./gradlew :legacy:test -PnoMathIntrinsics
```

This records the reference data again. It overwrites files in `reference/`. If the old code still behaves the same, `git status` shows no change there:

```
./gradlew :legacy:recordReference
```

## Folders

| Folder | Contents |
|---|---|
| `legacy/src` | the original code |
| `legacy/shims` | small stand-ins for libraries that are no longer available |
| `legacy/tools` | programs that record the reference data |
| `legacy/test` | tests of the original code against the reference data |
| `reference` | recorded networks, pole physics, evolution runs and files, with a description |
| `mockup` | clickable draft of the new interface |
| `doc/refactoring` | the plan |
| `gradle` | Gradle wrapper and library versions |

## The old programs

These commands open windows:

| Command | Program |
|---|---|
| `./gradlew :legacy:runEvoSun` | EvoSun: evolution |
| `./gradlew :legacy:runHinton` | Hinton: runs one network on a simulator and computes its fitness |
| `./gradlew :legacy:runBrightwell` | Brightwell: analysis of network dynamics |
| `./gradlew :legacy:runReading` | Reading: browses evolution files |
| `./gradlew :legacy:runPole` | the pole balancing demo |

The programs run in `legacy/build/run` and save files there by default. `./gradlew clean` deletes that folder, so keep important files somewhere else.

Hinton cannot talk to today's version of the simulator YARS.

## Licence and authors

ISEE is free software under the GNU General Public License, version 2 or later. See [COPYING](COPYING).

The main authors are Keyan Zahedi and Martin Huelse. Bjoern Mahn and Michael Rosemann contributed. See [AUTHORS](AUTHORS).
