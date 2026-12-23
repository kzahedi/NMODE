# ISEE refactoring plan

Status: all phases are done, see [Results](#8-results). Everything is on the local branch `modernise`. GitHub Actions has not run yet, because nothing is pushed.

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

"Measured" = shown by running the old code; there is a test for each in `legacy/test/reference` of the commit with the tag `with-original-code`. "Read" = only seen in the code. "Default" = happens in a new EvoSun run with the built-in settings (not with the parameter files in `xml/config/EvoSun`).

**Evolution, Hinton and the pole demo**

| # | Bug | Where | Evidence | Default |
|---|---|---|---|---|
| 1 | If all fitness values are equal, every birth rate becomes NaN: 51 individuals shrink to 1, or to 0 without a saved best. A single NaN fitness has the same effect. | `Population.java:1160` | measured | no, the built-in costs hide it; the shipped parameter files have no costs |
| 2 | A negative decay (kappa) is not written to XML, so Hinton scores another network than the one that evolved. | `Neuron.java:883` | measured | no, kappa mutation is off |
| 3 | `tanh` returns NaN for large activation (800). | `Functions.java:48` | measured | not checked |
| 4 | The tanh derivative uses `tan`: -0.186 instead of 0.420 at x = 1. Only Brightwell's Liapunov tool uses it. | `Functions.java:58` | measured | not in evolution |
| 5 | Runs cannot be repeated: six random generators start from the clock. | `Evolution.java:80`, `:101`, `Gauss.java:53`, `SRNVariation.java:48`, `Net.java:80`, `Pole.java:129` | measured | yes |
| 6 | The pole demo's force cost uses only the last step. | `Pole.java:421` | measured | yes, at most 0.001 of about 100 points |
| 7 | The pole demo's friction is wrong: 1/20 of the intended force on the cart, and the wrong sign at the pole. | `Pole.java:507`, `:526` | measured | yes, small effect |
| 8 | `connected` is never reset, so isolated new neurons are kept after a connected one. | `EvoObject.java:828` | measured | no effect: the next step removes them |
| 9 | Dale's rule does nothing, and all new dynamic synapses are inhibitory. | `SRNVariation.java:100` | measured | no, only with dynamic synapses |
| 10 | Not a bug. The second fitness call is inside a comment; the first version of this list was wrong. | `Processor.java:189` | refuted | - |
| 11 | "Best so far" in Hinton is read after the reset. The reported fitness is right. | `Processor.java:342` | measured | yes, no effect on fitness |
| 12 | No reader of evolution files knows kappa, so all kappa values are lost. | `EvoTaskXMLHandler.java:347`, `EvolutionSaxHandler.java:279`, `EvolutionSaxHandlerThread.java:303` | measured | no, kappa mutation is off |
| 13 | Neurons are deleted last, which leaves isolated neurons behind. They still cost fitness. 2.4% of offspring. | `EvoObject.java:1046`, `Population.java:994` | measured | yes |
| 14 | A negative bias that would pass its limit jumps to the positive limit. | `EvoObject.java:433` | measured | possible, not seen in 200 generations |
| 15 | Hinton takes the warm-up out of the test steps; the pole demo adds it. | `EvoSunCom.java:167` | measured | no, warm-up is 0 |
| 16 | Learning parameters are one value for the whole program, so offspring do not inherit them. | `SRNVariation.java:314` | measured | no, only with dynamic synapses |
| 17 | The monitor shows mean and spread of the survivors, not of everyone evaluated. | `Evolution.java:321` | measured | yes, display only |

**Learning rules, files and exports**

| # | Bug | Where | Evidence |
|---|---|---|---|
| 18 | EvoSun selects the empty rule by itself when a synapse mode is set. Dynamic networks then lose all weights after one step. | `Population.java:2679` | measured |
| 19 | The rule stays from the last file that named one, so results depend on the reading order. An unknown rule is ignored or crashes. | `XMLHandler.java:308`, `LearningRuleClassLoader.java:122` | measured |
| 20 | Selecting a rule after a network exists crashes the next step. | `Neuron.java:240` | measured |
| 21 | Transmitter and receptor are saved only if both are above 0. | `Neuron.java:868` | measured |
| 22 | Hinton does not get my, ny and Dale mode. Continuing an evolution also loses the rule. | `XMLHandler.java:407`, `EvolutionSaxHandler.java:202` | measured |
| 23 | If the neurons in a file are not sorted by type, synapses attach to the wrong neurons. The same happens in a copy after the editor changed a type. | `Net.addNeuron`, `Net.java:799` | measured |
| 24 | Evolution files without `SynapseType` crash the reader, although the grammar calls it optional. | `EvoTaskXMLHandler.java:396` | measured |
| 25 | The bias of a read buffer counts twice. | `Neuron.java:271` | measured |
| 26 | Undo in the editor turns excitatory synapses into inhibitory ones and loses my. | `Net.java:825` | measured |
| 27 | The exported C code does not compile and computes something else: no kappa, no input bias, a steeper sigmoid, a transfer function on read buffers. | `NetConverter.java:330`, `:558`, `:623` | measured |
| 28 | GML has edges to read buffers, but no node for them. | `NetConverter.java:921` | measured |
| 29 | Hinton and Brightwell quit at start on macOS, because they ask for the Windows look. A stand-in in `legacy/shims` works around it. | `HintonMain.java:175`, `BrightwellMain.java:97` | measured |
| 30 | The written grammar does not list kappa. | `Net.java:995` | measured |
| 31 | Going back to the start activations returns to the first random start, not the latest. | `Net.java:119` | measured |
| 32 | A copy of a network loses its properties. | `Net.java:765` | measured |

With the built-in settings, 5 and 13 affect evolution, 17 the displayed curves, and 6 and 7 the pole demo slightly. Bug 1 can occur with the shipped parameter files. Whether old results depended on a bug is a scientific question, so each fix is a separate, documented change.

### Measured baseline

Old evolution code with the old pole simulator, on Java 25, seeded and repeatable: 30 runs, 200 generations, 50 individuals, 1000 steps per evaluation. Driver: `legacy/tools/reference/Baseline.java`. A test shows that it does exactly what the old program's own generation loop does.

| Generation | Median best fitness | Lowest run | Highest run |
|---|---|---|---|
| 1 | 10.48 | 5.01 | 69.63 |
| 10 | 49.49 | 6.87 | 98.47 |
| 50 | 83.24 | 7.00 | 97.03 |
| 100 | 87.74 | 8.91 | 98.02 |
| 200 | 90.16 | 12.79 | 98.11 |

- 509,559 evaluations. A first, unseeded run took 167 seconds on one core, about 3,000 evaluations per second. The TCP and XML round trip is not included, so real use was slower.
- These are the defaults of the old classes. The EvoSun window starts with 35 individuals and 2000 steps, which roughly doubles the fitness values. For the comparison, old and new only need equal settings, so 50 and 1000 stay.
- At least one of the 30 runs had not learned the task by generation 200 (best 12.79).
- Each evaluation is a single trial from a random start, so fitness is noisy.
- The best networks have a median of 7 neurons, with 6 as the minimum. This task hardly tests structure evolution, so harder ones are needed (section 4, test program).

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

Each phase ends with something that works. At first, each one was to start after your OK. On 23 December you asked for all of them in one go.

**Phase 0: safety net**
- Gradle build on Java 25; old code moved to `legacy/`, compiling.
- Record reference data from the old code: network steps, pole physics, XML files.
- GitHub Actions for build and tests.
- *Done when* `./gradlew build` passes on a clean machine and the baseline above is reproduced.

**Mock-up of the application** (between phases 0 and 1)
- A clickable JavaFX window with the modes Evolve, Run and Analyse: `./gradlew :mockup:run`. Small stand-ins instead of the engine. The code is in `mockup/` and is replaced by `windsor` in phase 4.
- *Done when* you have seen it and your feedback is in this plan.
- Feedback (Keyan, 23 December 2026): looks really nice. The look and the three modes are the basis for `windsor`.

**Phase 1: network core and files**
- `cholsey` and `reading`: genome, network, learning rules, JSON, old XML reader.
- *Done when*, for 1,000 random networks (tanh and sigmoid, conventional and dynamic synapses, both synapse types):
  1. running freely for 10,000 steps beside the old code, all activations and outputs are bit-identical. This needs the old formulas and the old order: kappa * activation + bias, then the synapses in stored order.
  2. every step in `reference/`, started from the recorded state, is within 1e-12 * max(1, |value|).
- The new files keep everything a network has (bugs 2, 12, 21, 22). The reader for old files attaches synapses by the order in the file, before sorting by type (bug 23).
- The only learning rule in the repository is the empty template. The rule interface is checked with a test rule until the original rules are found.
- The new C export computes the same as the network (bug 27).
- Bugs 2 and 3 have their own tests. Bug 3 can be fixed and stay bit-identical: return 1 or -1 for |x| > 20 and keep the old formula below.
- Why not "within 1e-12 over 10,000 steps", as planned at first: measured with another order or formula, 17 to 79 of 1,000 networks with changing inputs drift apart further than that, although each single step is right.

**Phase 2: evolution without a UI**
- `wallingford`, `donnington` with the segmented pole balancer and parity, `newbury`.
- Bugs 1, 5, 8, 13, 14 and 17 fixed. A `legacy` switch keeps the old behaviour of 1, 8, 13 and 14 for comparison.
- *Done when* the same seed gives identical files on 1 and on all cores; speed per core is at least that of the old code, timed side by side.
- *Same evolution as before when*, with the `legacy` switch and the settings of the baseline:
  1. 30 runs pass `reference.Comparison` against `reference/baseline/generations.csv`: five averages per run, Mann-Whitney test, every p at least 0.002. Measured: about 1% false alarms. After a failure, repeat once with new seeds; it counts if the same number fails again.
  2. one mutation step on fixed parents passes the comparison with `reference/baseline/mutation-step.csv`, and one selection step on fixed fitness values matches the old code. Whole runs miss small mistakes: a weight step of 0.25 instead of 0.2 was found in only 6% of the tries, but always by the single step.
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

10. **All phases in one go**, with at most three agents, tested with the pole balancers.

Still open:
- Real evolution files from the archive. The reader for old files is tested only with files that the original program wrote for the tests.
- The original learning rules, the ones that use alpha, beta, gamma and delta. They are not in the repository. The interface for them is there.

## 8. Results

23 December 2026. Everything measured on an Apple M4 with 10 cores, partly while other work was running.

### The new code computes the same

| What | How it was compared | Result |
|---|---|---|
| Network | 1,000 random networks, 10,000 steps beside the original | identical to the last bit |
| Network with a learning rule | 100 networks | identical to the last bit |
| Old pole | 2,000 random networks beside the original | same steps, same final state to the last bit, fitness within 1e-12 |
| Selection | 500 populations, same random numbers | everyone has exactly as many offspring |
| Mutation, one step | 5,000 offspring, four seeds, five measures | no difference |
| Mutation, eight steps | 4,000 lines of descent, six measures | no difference |
| Whole evolution | the 30 baseline runs, five measures | no difference, smallest p = 0.25 |
| Whole evolution, sharper | 1,000 runs with 12 generations each | no difference in fitness: best z = 0.3, mean z = 0.05 |
| Analysis | 40 networks and a chaotic one | equal to the last digit, except where the original was wrong |

Three things came up on the way:

- **The original networks have an output that does nothing.** The old program starts with two outputs, but its pole reads only the first. The second one costs fitness. The first comparison of the evolution failed because of this. The tests give the new evolution the same useless output.
- **Neighbouring seeds.** Two samples of 600 runs showed the new evolution slightly ahead (z about 2). The cause was the recording: it starts Java's old random generator with seeds that are close together, and those give related numbers. With well mixed seeds the difference is gone.
- **The Liapunov exponents of the original are wrong** for tanh (bug 4), and closeness and betweenness for some networks. There, the new code is checked against results that can be calculated by hand.

### Speed

On one core, with the settings of the baseline: 3,900 trials per second before, 109,000 now, 28 times as many. Trials are short here, because most networks drop the pole at once.

### Pole balancers

Ten runs each, seeds 1 to 10, one core. "New starts" are 200 starts that the evolution has not seen, 10 seconds each.

| Task | Reached the goal | Median generations | Median seconds | New starts: worst run, median run |
|---|---|---|---|---|
| 1 segment | 10 of 10 | 6 | 0.9 | 200, 200 |
| 1 segment, no speeds | 10 of 10 | 21 | 2.1 | 200, 200 |
| 2 segments | 10 of 10 | 13 | 2.3 | 155, 200 |
| 2 segments, no speeds | 10 of 10 | 119 | 18 | 80, 200 |
| 3 segments | 10 of 10 | 20 | 12 | 141, 180 |

3 segments without speeds: one run of nine minutes. Its most reliable network holds for ten seconds in 885 of 1,000 new starts, but only 2 of 200 last a minute. A second run learned it only for very small starts (0.1 degrees).

The settings are in `examples/`. With the old standard costs per neuron and synapse, 2 segments were not learned in 100 generations; the costs are higher than the first small successes.

### YARS

- The vehicle drives forwards after a few generations.
- The hexapod walks, with all twelve joints in one rhythm. After 15 seconds it is 7 to 11 m from its start (four starts measured). It walks in a curve, because only speed counts.
- Not tried: YARS with its window, and Linux.

### Not carried over

- Several populations in one run, and with it co-evolution. The original could do that.
- Dale's rule in its second form, and coupled learning parameters (such as c = d).
- Bug 25 stays on purpose: the bias of a read buffer counts twice. Changing it would change what old networks do.
- What was dropped in section 7.

### Not tested

- Linux, and GitHub Actions. Both need a first push.
- Real files from the archive.
- The window on other computers, and with a real mouse for more than a short look.
