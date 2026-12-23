# NMODE

NMODE (Neuro-Module Evolution) evolves recurrent neural networks that control simulated robots. It changes both the structure and the weights of the networks, shows how a network behaves while it runs, and has tools to analyse its dynamics.

Networks stay small enough to understand. One evolved example balances a pole of three segments, without knowing any speeds, with a single hidden neuron.

NMODE continues two programs. ISEE (Integrated Structure Evolution Environment, 2002 to 2008) evolved structure and weights at the same time; this program was rebuilt from it in December 2026 and is checked against it. The first NMODE (2015 to 2017, [arXiv 1701.05121](https://arxiv.org/abs/1701.05121)) divided networks into modules.

## Start

You need Java 25. With Java 17 or later, Gradle downloads Java 25 for the build. You do not need to install Gradle.

The window:

```
./gradlew :windsor:run
```

The command line:

```
./gradlew :newbury:installDist
newbury/build/install/nmode/bin/nmode run my-pole --config examples/pole-1.json --target 98.5
newbury/build/install/nmode/bin/nmode help
```

`nmode mcp` lets an assistant like Claude use the open window, see [Control by an assistant](doc/guide.md#control-by-an-assistant).

Both write the same run folders, so a run that was started in one can go on in the other.

- [Tutorial](doc/tutorial.md): from a pole to a walking robot
- [User guide](doc/guide.md): the network, the evolution, all files

## Install

`./gradlew :installer:installer` makes a `.dmg` on macOS and a `.deb` on Linux (needs `fakeroot`), with Java inside. `./gradlew :installer:image` makes the program in a folder. The package has the window (`NMODE`) and the command line (`nmode-cli`). It is not signed, so macOS asks before the first start.

## Modules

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
