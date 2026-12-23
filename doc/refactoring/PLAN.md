# ISEE refactoring plan

Status: main decisions made on 23 December 2026 (section 7). Phase 0 in progress on the local branch `modernise`; nothing pushed.

## 1. Goal

ISEE evolves recurrent neural networks (structure and weights) that control simulated robots. The refactoring keeps the method and replaces everything around it:

- Java 25 (LTS) and a normal build: one command to build, test and run.
- One application window instead of five programs with 29 window classes.
- Runs without a UI, repeatable from a seed, using all processor cores.
- Works with today's YARS.
- Old network and evolution files still open.

Not goals: a new evolutionary algorithm, GPU support, a cloud service, driving a physical Khepera over a serial port.

## 2. What is there today

217 Java files, 77,622 lines (51,020 code), 2 commits from February 2008, GPL v2 or later, authors Keyan Zahedi and Martin Huelse. No tests.

| Program | Package | What it does | Lines |
|---|---|---|---|
| EvoSun | `Evolution` | populations, mutation, selection, monitoring | 19,817 incl. pole demo |
| Hinton | `hinton` | runs one network on a robot or simulator, computes fitness, live analysis | 28,289 |
| Brightwell | `brightwell` | dynamics analysis: bifurcation, basins, Poincaré maps, transients, centrality | 11,294 |
| Reading | `reading` | browses evolution files | 1,007 |
| Newbury, Beaumys | | merge / extract networks on the command line | 375 |
| Shared | `cholsey`, `util`, `addon` | network model, XML, sockets, network editor, converter to 9 formats | 16,187 |

How they work together: EvoSun sends each network as XML over TCP to Hinton. Hinton runs it against a simulator over UDP and sends one fitness number back. Every individual makes that round trip, even when everything runs on one machine.

### What is good and stays

- The network model is small and clear: all activations first, then learning, then all outputs (`cholsey/Net.java:741`).
- The algorithm is compact: Poisson offspring numbers from normalised fitness, structure and weight mutation, a cost per neuron and synapse.
- The dynamics tools in Brightwell are the most distinctive part. I know of no maintained equivalent.
- The code is in better shape than its age suggests. With missing libraries stubbed and one renamed library call fixed, all of it compiles with `--release 25`.

### What is wrong

**Architecture**
- UI and logic are mixed. `Population` (3,432 lines) holds eight UI panels and calls them during evolution, so evolution cannot run without a window. Panels talk through 70 `ActionEvent`s with hand-picked numbers.
- 94 `System.exit` calls in 35 files, also inside the network code. 153 `printStackTrace` calls.
- Global state: the learning rule is one static setting for the whole program (`LearningRuleClassLoader.java:42`), as are the learning parameters in `SRNVariation`.
- No generics (793 raw-type warnings), hand-written enums, a hand-written lock.

**Dead dependencies**
- ISEE speaks a UDP protocol with numeric message ids (`YarsCom.java`). Today's YARS speaks TCP with text commands (`CONFIGURATION`, `ACTUATORS`, `SENSORS`). They cannot connect.
- `javax.comm` and two small libraries (little-endian streams, EPS export) are no longer in the usual repositories. log4j 1.2 is end of life.

**User interface**
- Five separate programs. EvoSun starts with a dialog "How many pops?" and then opens more windows.
- Parameters are spread over panels with no explanation, no range check and no undo.
- Behaviour depends on the login name: `user.name` equal to `zahedi` skips the About box in several programs.

### Bugs found

"Measured" = reproduced by running the old code. "Read" = seen in the code, not run.

| # | Bug | Where | Evidence |
|---|---|---|---|
| 1 | If all fitness values are equal, the spread is 0 and every birth rate becomes NaN. 51 individuals shrink to 1 (default) or to 0. | `Population.java:1178`, `:1643` | measured |
| 2 | A negative decay (kappa) is never written to XML, so it is lost when saving and when sending to Hinton. The network that is scored is not the one that was evolved. | `Neuron.java:883` | measured |
| 3 | `tanh` returns NaN for large activation (at 800). | `Functions.java:48` | measured |
| 4 | The tanh derivative uses `tan` instead of `tanh`: -0.186 instead of 0.420 at x = 1. | `Functions.java:58` | measured |
| 5 | Runs cannot be repeated: at least five random generators start from the clock. | `Gauss.java:53`, `Evolution.java:80`, `:101`, `Net.java:80`, `SRNVariation.java:48` | read |
| 6 | The pole demo's force cost uses only the last step, because the sum is outside the loop. | `Pole.java:421` | read |
| 7 | The pole demo's friction terms differ from the formula in the comment above them. The coefficients are tiny, so the effect should be small. | `Pole.java:507`, `:526` | read |
| 8 | After one new neuron gets a connection, later isolated ones in the same step are kept (`connected` is never reset). | `EvoObject.java:828` | read |
| 9 | Dale's-law insertion can be selected but does nothing for synapses: the code is commented out. | `SRNVariation.java:100` | read |
| 10 | Fitness is calculated twice per step after warm-up. | `Processor.java:192`, `:283` | read |
| 11 | The "best so far" fitness in Hinton is read after the reset, so it is always 0. | `Processor.java:342` | read |

Bugs 1, 2, 5 and 8 affect results. Whether old results depended on them is a scientific question, so each fix is a separate, documented change.

### Measured baseline

Old evolution code with the old pole simulator, in one process, on Java 25: 30 runs, 200 generations, population 50, default settings.

| Generation | Median best fitness | Lowest run | Highest run |
|---|---|---|---|
| 1 | 11.72 | 7.25 | 95.73 |
| 10 | 64.01 | 4.81 | 98.98 |
| 50 | 90.48 | 6.15 | 97.00 |
| 200 | 91.03 | 7.88 | 97.91 |

- 508,166 evaluations in 167 seconds on one core, about 3,000 per second. The TCP and XML round trip is not included, so real use was slower.
- At least one of the 30 runs had not learned the task by generation 200 (best 7.88).
- Each evaluation is a single trial from a random start, so fitness is noisy: the best of generation 1 reached 95.73 by luck.
- The best networks have a median of 6 neurons, the minimum. This task does not test structure evolution, so harder ones are needed (section 4, test program).

These numbers come from a first, unseeded driver. The seeded one is `legacy/tools/reference/Baseline.java`.

## 3. Approach

| Option | For | Against |
|---|---|---|
| A. Modernise in place | always one codebase | UI and logic are so mixed that nearly every file changes anyway; no tests to catch mistakes |
| B. Rewrite from scratch | cleanest | easy to lose behaviour nobody wrote down |
| **C. New modules beside the old code, checked against it (chosen)** | each part is compared with the running original before the original is deleted | two codebases for a while |

The old code runs, so it can act as the reference. That makes C possible.

### User interface

| Option | For | Against |
|---|---|---|
| **JavaFX (chosen)** | all Java, local, one process, fast drawing for basins and live plots | needs platform-specific builds |
| Local web UI | best chart libraries, easy to show to others | second language and toolchain, data must be streamed |
| Swing with a modern theme | least new technology | old panels must be rewritten anyway |

## 4. Target design

The modules keep ISEE's tradition of naming programs after castles in (historic) Berkshire. The application itself is called ISEE.

| Module | Contains | Depends on | Name |
|---|---|---|---|
| `cholsey` | network, neurons, synapses, learning rules | nothing | as today |
| `reading` | JSON format, reader for old XML, exporters | cholsey | as today |
| `donnington` | Environment interface, built-in tasks, YARS client | cholsey | new, replaces Hinton |
| `wallingford` | mutation, selection, evaluation, run engine | cholsey, donnington | new, replaces EvoSun |
| `brightwell` | bifurcation, basins, Poincaré, centrality | cholsey | as today |
| `newbury` | command line: run, resume, replay, analyse, convert, extract | all but windsor | as today, absorbs Beaumys |
| `windsor` | the JavaFX application | all but newbury | new |

**Rules**
- Only `windsor` knows about windows. The build fails if another module imports JavaFX or Swing.
- No static mutable state, no `System.exit` outside the two entry points.
- Every random number comes from the run's seed. Each individual gets its own stream, so results are the same on 1 core or 10.

**Network: two forms.** `Genome` is an immutable record that evolution copies and changes. `Network` is compiled from it into plain arrays for fast stepping. Today one object does both.

**Simulator interface**

```java
interface Environment extends AutoCloseable {
  Spec spec();                      // names and ranges of sensors and motors
  double[] reset(long seed);        // first sensor values
  Step step(double[] motors);       // sensors, reward, finished
}
```

The pole balancer, parity and YARS all implement it. Built-in tasks run in the same process on all cores. YARS runs as several processes, each with its own connection.

**Test program: the segmented pole balancer.** A cart balances a pole made of 1, 2 or 3 segments joined by free hinges. It replaces the old demo in `Evolution/Pole` and is the standard test for the engine, without needing YARS. One physics model covers all three cases; the number of segments is a parameter.

| Variant | Sensors | Purpose |
|---|---|---|
| 1 segment, with speeds | 4 | comparison with the old code |
| 1 segment, without speeds | 2 | needs memory, so it tests recurrent structure; the old demo already accepts 2 inputs |
| 2 segments, with speeds | 6 | harder control |
| 3 segments, with speeds | 8 | stretch goal; evolution may not solve it |

All variants start near upright and have one motor, the force on the cart. Each network is scored over several starts, so one lucky start no longer decides. The old demo's physics stays available as a separate `legacy` variant until phase 6, so bugs 6 and 7 can be fixed without losing the comparison.

**Run folder.** Every run writes `config.json`, `generations.csv`, checkpoints and the best networks. The same configuration and seed reproduce it. The UI and the command line use the same folder.

### The new interface

```
+----------------------------------------------------------------------+
| ISEE   [ Evolve ]  [ Run ]  [ Analyse ]                run 12  ▶ ⏸ ■ |
+--------------+-------------------------------------+-----------------+
| Experiments  |  Fitness: best / mean / spread      | Parameters      |
|  pole        |      ______-------                  |  Population  50 |
|  > run 12    |  ___/                               |  Selection 0.55 |
|    run 11    |-------------------------------------|  Mutation     v |
|  hexapod     |  Network size over generations      |  Costs        v |
|              |-------------------------------------|                 |
|              |  Population: rank, fitness, age,    | changed: 2      |
|              |  neurons, synapses, parent          | [reset] [apply] |
+--------------+-------------------------------------+-----------------+
```

EvoSun and Hinton become one tool. The window has three modes, and the selected experiment and network stay selected when you switch:

- **Evolve** (was EvoSun): live curves, the ranked population, and parameters with explanation, range and reset.
- **Run** (was Hinton): one network controls the simulator, live. Graph view and editor, sensor and motor plots, start, pause, single step, and changing a weight while it runs. Works for an evolved network, a loaded file or one drawn by hand, without an evolution.
- **Analyse** (was Brightwell): its tools in one place. Drag a parameter and the plot updates. Export as SVG, PNG or CSV.
- Click an individual in Evolve to open it in Run or Analyse. Evolution continues in the background.
- Long calculations run in the background with progress and cancel.

### What happens to the old parts

| Old | New |
|---|---|
| EvoSun, Hinton, Brightwell, Reading | one application (`windsor`) on top of `wallingford`, `donnington`, `brightwell` and `reading` |
| Newbury, Beaumys, NetConverter | `isee convert`, `isee extract` |
| Learning rules loaded from a folder | Java service plug-ins, one per run instead of global |
| 9 converter formats | keep GML and C, drop the other 7 |
| XFig, DIA and PPM export | dropped; SVG and PNG instead |
| Pole demo | segmented pole balancer in `donnington`, view in `windsor` |
| Mandelbrot, magnetic pendulum | dropped |
| CEN connection, Khepera serial and Khepera 2D | dropped |

## 5. Phases

Each phase ends with something that works. The next one starts after your OK.

**Phase 0: safety net**
- Gradle build on Java 25; old code moved to `legacy/`, compiling.
- Record reference data from the old code: network steps, pole physics, XML files.
- GitHub Actions for build and tests.
- *Done when* `./gradlew build` passes on a clean machine and the baseline above is reproduced.

**Mock-up of the application** (between phases 0 and 1)
- A clickable JavaFX window with made-up data and the modes Evolve, Run and Analyse. No engine behind it.
- *Done when* you have seen it and your feedback is in this plan.

**Phase 1: network core and files**
- `cholsey` and `reading`: genome, network, learning rules, JSON, old XML reader.
- *Done when*, for 1,000 random networks (tanh and sigmoid, conventional and dynamic synapses, both synapse types):
  1. running freely for 10,000 steps beside the old code, all activations and outputs are bit-identical. This needs the old formulas and the old order: kappa * activation + bias, then the synapses in stored order.
  2. every step in `reference/`, started from the recorded state, is within 1e-12 * max(1, |value|).
- Bugs 2 and 3 have their own tests. Bug 3 can be fixed and stay bit-identical: return 1 or -1 for |x| > 20 and keep the old formula below.
- Why not "within 1e-12 over 10,000 steps", as planned at first: measured with another order or formula, 17 to 79 of 1,000 networks with changing inputs drift apart further than that, although each single step is right.

**Phase 2: evolution without a UI**
- `wallingford`, `donnington` with the segmented pole balancer and parity, `newbury`.
- Bugs 1, 5 and 8 fixed. A `legacy` switch keeps the old behaviour of 1 and 8 for comparison.
- *Done when* the same seed gives identical files on 1 and on all cores; with the `legacy` switch, 30 runs match the baseline curve statistically; speed per core is at least that of the old code.
- *Pole balancer done when* energy stays constant without friction and motor force; 1 segment gives the textbook cart-pole motion; evolution solves 1 segment without speeds and 2 segments. The result for 3 segments is reported either way.

**Phase 3: YARS**
- TCP client for today's YARS, several instances in parallel, clean handling of crashes and timeouts.
- First robot: the Braitenberg vehicle, because YARS already has a TCP example. Then the hexapod.
- *Done when* a controller evolved from the command line drives the vehicle and can be replayed.

**Phase 4: the application**
- Evolve and Run, based on the mock-up and your feedback. Analyse follows in phase 5.
- Includes the pole balancer view: cart and segments animated, with the network running live.
- *Done when* you can set up, run, pause, inspect and replay an experiment without the command line.

**Phase 5: analysis**
- Port in this order: transients, bifurcation, basins, Poincaré, centrality, the rest.
- *Done when* each tool matches the old numbers for three reference networks.

**Phase 6: finish**
- Delete `legacy/`. Installers for macOS and Linux. User guide and a tutorial from pole to hexapod.
- *Done when* no old code is left and a new user can finish the tutorial.

Order: engine first, as listed. Phases 3, 4 and 5 depend on 2 but not on each other.

## 6. Risks

| Risk | Answer |
|---|---|
| Fixing bugs changes scientific results | one change per fix, `legacy` switch, before/after numbers in the docs |
| No original evolution files in the repository, so the XML reader is tested only on files we generate | please add a few real ones from your archive |
| YARS may not run several instances side by side, or step on demand | check at the start of phase 3, before building on it |
| Scope grows, because everything here is interesting | a phase ends at its "done when"; new ideas go to a list |

**Licence:** ISEE is GPL v2 or later and Martin Huelse holds part of the copyright. The new version stays GPL; any other licence needs their consent.

## 7. Decisions (Keyan, 23 December 2026)

1. **UI:** JavaFX.
2. **Approach:** new modules side by side with the old code, which is deleted in phase 6.
3. **Order:** engine first.
4. **Dropped:** Khepera serial and 2D connections, CEN connection, 7 converter formats, XFig/DIA/PPM export, Mandelbrot and magnetic pendulum.
5. **Added:** segmented pole balancer with 1, 2 or 3 segments as the test program.
6. **Names:** castle names for the modules; Donnington replaces Hinton.
7. **One tool:** EvoSun and Hinton are merged. The window has the modes Evolve, Run and Analyse. `wallingford` and `donnington` stay separate modules underneath, so a network can run without the evolution code.
8. **Language:** Java. Rust and Go were considered; the interface and the direct comparison with the old code decided it.
9. **Mock-up early:** the clickable mock-up is built right after phase 0, before phase 1.

Still open:
- Real evolution files from the archive, for testing the old XML reader (needed in phase 1).
- Whether to add 2 segments without speeds: decide after the phase 2 results.
