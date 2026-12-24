# NMODE

NMODE (Neuro-Module Evolution) evolves small recurrent neural networks that control simulated robots. You describe a robot and say what counts as good; NMODE finds the networks. It changes both their structure and their weights, shows how they behave while they evolve, and has tools to analyse what they do.

It works with any robot of the simulator [YARS](https://github.com/kzahedi/YARS): an ant, a dog, a vehicle with two wheels, an arm with a gripper. **A new experiment is one short Java file.** There is no project to set up and nothing to build.

![Svenja, an ant with six legs](doc/images/svenja.jpg)

This page sets up a complete experiment with Svenja, an ant with six legs, 24 motors and 42 sensors. The same steps work for every other robot.

- [Start](#start)
- [Svenja, step by step](#svenja-step-by-step)
- [What an experiment can say](#what-an-experiment-can-say)
- [Other robots](#other-robots)
- [Runs from others](#runs-from-others)
- [Control by an assistant](#control-by-an-assistant)
- [The parts of the program](#the-parts-of-the-program)

More: the [tutorial](doc/tutorial.md) goes from balancing a pole to a walking robot, and the [user guide](doc/guide.md) describes the network, the evolution and all files.

## Start

You need Java 25. With Java 17 or later, Gradle downloads Java 25 for the build. You do not need to install Gradle.

```
./gradlew :windsor:run            # the window
./gradlew :newbury:installDist    # the command line, in newbury/build/install/nmode/bin/nmode
```

Below, `nmode` stands for that path. Both write the same run folders, so a run that was started in one can go on in the other.

To install NMODE, `./gradlew :installer:installer` makes a `.dmg` on macOS and a `.deb` on Linux (needs `fakeroot`), with Java inside. `./gradlew :installer:image` makes the program in a folder. The package has the window (`NMODE`) and the command line (`nmode-cli`). It is not signed, so macOS asks before the first start.

For robots you also need YARS. How to build it is in the [tutorial](doc/tutorial.md#5-drive-a-robot). A first try without it: `nmode run my-pole --config examples/pole-1.json --target 98.5`.

## Svenja, step by step

### 1. A folder

Experiments are in `~/NMODE/experiments`, each in a folder of its own with everything it needs:

```
~/NMODE/experiments/
  svenja/
    Svenja.java      what counts as good
    svenja.json      the robot, a YARS file
    meshes/          its shapes
```

To follow along, copy the examples: `mkdir -p ~/NMODE && cp -R examples/experiments ~/NMODE/`

Another folder is possible with the environment variable `NMODE_EXPERIMENTS`, or for the window with `--experiments=<folder>`. The shapes in the robot file are found next to it, so the folder can move to another computer.

### 2. The robot

The robot is a YARS file with exactly one robot, whose controller is `TCPIP`. What matters for NMODE are the names of its sensors and motors. For Svenja these are:

| Name | What it is |
|---|---|
| `front left Fe-Ma 1`, ... | 24 motors, four in each leg |
| `sensor front left Fe-Ma 1`, ... | 24 angles, one for each motor |
| `contact binary front left tarsus`, ... | 6 feet, 1 on the ground |
| `head contact`, `main contact`, `rear contact` | the body, which should not touch the ground |
| `xyz position main 1` to `3` | where the body is, in m: across, along the track, height |
| `xyz orientation main 1` to `3` | how it is turned, in degrees |

Names that have the same form for each leg pay off, because one pattern then stands for all of them.

For a robot of your own, NMODE writes a file to begin with. It starts YARS for a moment, lists all sensors and motors with their limits, and is ready to run:

```
nmode new Svenja --robot svenja.json --yars <path to yars>
```

The path to YARS is needed only once; NMODE remembers it. In the window, use "Begin with a robot".

### 3. The experiment

This is the complete file `Svenja.java`:

```java
/** An ant with six legs that should walk like one: evenly, calmly, with long steps, and not as fast as possible. */
class Svenja extends Experiment {
  Walk walk;
  List<Sensor> body = sensors("(head|main|rear) contact");
  Sensor pitch = sensor("xyz orientation main 1"), roll = sensor("xyz orientation main 2"), yaw = sensor("xyz orientation main 3");
  double touched, tilted;

  Svenja() {
    robot("svenja.json");
    seconds(16);
    double[] p =
        parameters(
            "cruise", 0.7, "Speed in m/s from which on more earns nothing",
            "stride", 1.0, "Length of a step in m from which on the full way counts",
            "natural", 0.7, "How much of the way depends on a natural walk, from 0 to 1",
            "touch", 0.005, "Points lost per step for each part of the body on the ground",
            "tilt", 0.0005, "Points lost per step for each degree above 25");

    // What the network sees: 24 joints and 6 feet. It does not know where it is.
    inputs("(sensor|contact binary) *");

    // Three networks for six legs: the left and the right one of a pair share theirs.
    modules("front *", "centre *", "rear *");

    walk =
        walk("xyz position main 2").sideways(sensor("xyz position main 1"), 0.5)
            .feet(sensors("contact binary *")).alternating().bounce(0.1)
            .joints(sensors("sensor *"))
            .height(sensor("xyz position main 3")).rhythm(true)
            .tilts(List.of(pitch, roll))
            .cruise(p[0]).stride(p[1]).naturalness(p[2])
            .patience(5);

    // The two axes of the picture of behaviours.
    behaviour("Feet on the ground", 0, 1, walk::onTheGround);
    behaviour("Steps per second", 0, 2, walk::stepRate);

    evolution("populationSize", 60);
    evolution("ways", 5); // Keeps the best of 5 x 5 kinds of walking, so that it does not end with the first that works.
    evolution("youth", 3);
    evolution("newcomers", 2);
  }

  protected void step(double[] p) {
    for (Sensor s : body) {
      if (s.on()) touched++;
    }
    tilted += max(0, abs(pitch.now()) - 25) + max(0, abs(roll.now()) - 25);
    if (abs(pitch.now()) > 60 || abs(roll.now()) > 60 || abs(yaw.now()) > 90 || walk.stuck()) stop();
  }

  protected double score(double[] p) {
    return walk.value() - p[3] * touched - p[4] * tilted;
  }
}
```

It has three parts:

- **The constructor** `Svenja()` says what is fixed before a trial: the robot, how long a trial lasts, the parameters, what the network sees, and settings that fit.
- **`step`** comes after every step of the network, here 50 times per second. It looks at the sensors and adds something up.
- **`score`** comes once at the end and gives the fitness. More is better.

Every trial gets a new object, so nothing has to be reset. Imports are not needed; `java.util` and the functions of `Math`, like `abs` and `max`, are there.

What Svenja is after, in words: get on along the track, but with at most 0.7 m/s, because faster is not better. The way counts in full only if the steps are long and even, the legs take turns, the joints move smoothly and the body stays calm. Touching the ground with the body and tilting cost points. A fall, or five seconds without progress, ends the trial. No pattern of steps is prescribed.

**Parameters.** Each has a name, a standard value and, if you like, an explanation. `step` and `score` get the present values as `p[0]`, `p[1]` and so on, in the same order. There can be any number of them. They are fields in the window, and can be changed there without touching the file, even during a run.

**Inputs.** Without `inputs`, the network sees every sensor with limits. A position has none, so it is left out; Svenja does not know where it is.

**Modules.** `"front *"` means: the front left and the front right leg get the same small network, built in twice. So the evolution has to find three legs instead of six. A coupling, "Rhythm", connects them. Without `modules`, the window looks at the names and proposes a division, or you choose one network for the whole robot.

**Behaviour.** The two axes of the picture below. They also tell the evolution what different ways of walking are: with `ways` at 5, the best of each of 5 x 5 classes stays, so the search does not end with the first walk that works.

### 4. Start

In the window: "New experiment", then "Svenja". Everything from the file is filled in; what differs from the usual values is coloured. Press Start.

![The settings of a new experiment](doc/images/new-experiment.png)

Or on the command line, with four simulators at the same time:

```
nmode run svenja-1 --task Svenja --generations 200 --threads 4
nmode run svenja-2 --task Svenja --set stride=2 --set seconds=20    # other values, same file
```

`--task` also takes the path of a `.java` file that is somewhere else. A mistake in the file is shown with its line, for example `Svenja.java, line 4: the robot has no sensor "head". Known: ...`.

### 5. Watch and steer

![The behaviour of generation 124](doc/images/evolve.png)

This is an ant run with the same way of scoring after 124 generations. Each dot is one network; a ring marks the best of its class. Click a dot to see its network at the bottom left, then:

- **Run it** shows the network at work. Set "Window" to on to see the robot itself.
- **Analyse it** shows what the network does by itself: rhythms, bifurcations, basins of attraction.
- **Family tree** shows where everyone comes from.

If the ant learns something that you did not mean, for example trembling forward in tiny steps, change a parameter at the right, here "Stride", and press Apply. It counts from the next generation, and the run keeps a record of it.

If that is not enough, change the file. A run keeps the version of the file that it began with, so older runs stay what they were; the next run takes the new version. To go on from an evolved network, choose "New run like this".

### 6. The result

```
nmode replay svenja-1 --trials 3 --trace walk.csv    # try the best network, with all sensors and motors as a table
nmode extract svenja-1 --id 8283 --to ant.json       # any network of the run
nmode convert ant.json ant.c                         # as C, for a real robot
```

## What an experiment can say

In the constructor:

| | |
|---|---|
| `robot("svenja.json")` | the YARS file, next to the experiment |
| `seconds(16)` | how long a trial lasts, usually 30 |
| `parameters("speed", 1, "Points for speed", "near", 0.5)` | name, standard value, explanation if you like |
| `inputs("sensor *", ...)` | what the network sees, instead of all sensors with limits |
| `input("cube ahead", -0.5, 0.5, () -> cube.now() - hand.now())` | something calculated, with its usual limits |
| `modules("leg *")` | parts of the robot that share a network; the star stands for one word |
| `behaviour("Way", 0, 5, () -> way)` | an axis for the picture, asked at the end of a trial |
| `measures("Contact = share on (contact *) 0..1")` | the same with a ready [measure](doc/guide.md#measures-of-behaviour) |
| `evolution("populationSize", 60)` | any setting of the evolution, see `nmode settings` |
| `randomStart(1)` | random motor commands for one second first, so every trial begins differently |

Sensors, as fields or in the constructor:

| | |
|---|---|
| `Sensor belly = sensor("main contact")` | one sensor; `belly.now()` is its value, `belly.on()` means above 0.5 |
| `List<Sensor> feet = sensors("contact *")` | all with such a name; a star stands for any text, `(left\|right) [123]` works as well |
| `motor(...)`, `motors(...)` | the same for the last commands of the network |

In `step` and `score`: `steps()`, `time()` in seconds, and `stop()`, which ends the trial.

Building blocks, which go along by themselves and have a `value()` at the end:

| | |
|---|---|
| `walk("position 2")` | walking on legs, as for Svenja; `"-position 2"` for the other direction |
| `meter("rhythm", "position 3")` | any calculation of the [measures](doc/guide.md#measures-of-behaviour): rhythm, entropy, distance, ... |
| `morphology(sensors, motors, 10)` | morphological computation: how much the body decides by itself, and not the network |

It is Java, so everything else is possible, too: methods, classes and lists of your own.

## Other robots

The folder [examples/experiments](examples/experiments) has three more, each about 30 lines:

| File | Robot | What counts |
|---|---|---|
| [Avoid.java](examples/experiments/avoid/Avoid.java) | a vehicle with two wheels and six distance sensors, like a Khepera | drive fast and straight, away from walls |
| [Dog.java](examples/experiments/dog/Dog.java) | a dog with eight motors | get far without falling |
| [Grasp.java](examples/experiments/grasp/Grasp.java) | an arm with two fingers | take a cube and lift it |

A small one is enough to begin with:

```java
class Avoid extends Experiment {
  Avoid() { robot("vehicle.json"); parameters("speed", 1, "nearest", 0.5); }

  List<Sensor> eyes = sensors("(left|right) [123]");
  Sensor left = sensor("left wheel hinge sensor"), right = sensor("right wheel hinge sensor");
  double sum;

  protected void step(double[] p) {
    double nearest = eyes.stream().mapToDouble(Sensor::now).max().orElse(0);
    sum += p[0] * (left.now() + right.now()) / 2 - p[1] * nearest;
  }

  protected double score(double[] p) { return sum / steps(); }
}
```

## Runs from others

An experiment is a program and can do whatever you can. A run brings its experiment along, so NMODE does not open a run with an experiment that was never used on your computer. `nmode allow <folder>` shows the program; with `--yes` it may run from then on.

## Control by an assistant

`nmode mcp` lets an assistant like Claude use the open window: write a new experiment for a robot, start runs, watch them and change parameters. See [Control by an assistant](doc/guide.md#control-by-an-assistant).

## Where it comes from

NMODE continues two programs. ISEE (Integrated Structure Evolution Environment, 2002 to 2008) evolved structure and weights at the same time; this program was rebuilt from it in December 2026 and is checked against it. The first NMODE (2015 to 2017, [arXiv 1701.05121](https://arxiv.org/abs/1701.05121)) divided networks into modules. In both, a fitness function was a C++ class in a dynamic library; the experiment files take its place.

Networks stay small enough to understand. One evolved example balances a pole of three segments, without knowing any speeds, with a single hidden neuron.

## The parts of the program

The names are castles, as in the original.

| Folder | What it does |
|---|---|
| `cholsey` | the network: genome, one step, learning rules |
| `reading` | files: JSON, the XML of the original, GML, C |
| `donnington` | simulators: poles, parity, and the robot simulator [YARS](https://github.com/kzahedi/YARS) |
| `wallingford` | the evolution and the run folder |
| `brightwell` | analysis: transients, bifurcations, basins, period maps, return maps, Liapunov exponents, centrality |
| `newbury` | the command line |
| `windsor` | the window |
| `installer` | the packages |
| `examples` | settings to start from, and evolved networks |
| `reference` | what the original computed, for the tests |

## Build and test

```
./gradlew build
```

One test needs the real YARS. It runs if the environment variable `YARS` names the program and `YARS_VEHICLE` its `xml/braitenberg_controller_tcpip.json`.

## The original

The original code is in the history of this repository, last in the commit with the tag `with-original-code`. There it still builds, runs and is compared with the new modules. What was wrong with it and how the new version was checked is in [doc/refactoring/PLAN.md](doc/refactoring/PLAN.md).

## Licence and authors

NMODE is free software under the GNU General Public License, version 2 or later. See [COPYING](COPYING).

The main authors are Keyan Zahedi and Martin Huelse. Bjoern Mahn and Michael Rosemann contributed. See [AUTHORS](AUTHORS).
