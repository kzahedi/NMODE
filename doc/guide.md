# User guide

New here? Start with the [tutorial](tutorial.md). This guide explains how NMODE works and what the settings mean.

## The network

Every neuron has an activation. In each step, all neurons are updated at the same time:

```
new activation = decay * activation + bias + sum of (weight * output of the source neuron)
output         = tanh(activation)      or  sigmoid(activation)
```

- **Inputs** show the sensors. They have no bias and nothing leads to them. With tanh, sensors go from -1 to 1, with sigmoid from 0 to 1.
- **Outputs** drive the motors.
- **Hidden** neurons are added and removed by the evolution.
- Any connection is allowed, also from a neuron to itself. These loops are the memory of the network.
- **Decay** (also called kappa) is 0 at first. With 0.9 a neuron forgets slowly.

**Dynamic synapses** have no fixed weight. Their strength comes from a transmitter level of the source and a receptor level of the target, which a learning rule changes while the network runs. The rules of the original ISEE are lost; only the empty rule comes with it. A new rule is a small Java class, see `nmode.cholsey.LearningRule`.

## The evolution

One generation:

1. Every survivor gets the number of children that it earned.
2. Every child is changed a little: weights, biases, new and lost synapses, new and lost neurons.
3. Everyone tries the task, the parents too. The fitness is the average over the tries. What neurons and synapses cost is taken off.
4. Fitter networks earn more children. The number is drawn at random; whoever gets none is gone.

What to change first:

| Setting | Meaning |
|---|---|
| `neuronCost`, `synapseCost` | They keep networks small. The standard values come from the original and are high. If nothing is learned, lower them first. |
| `trials` | With more tries, luck counts less and networks hold up better. The time grows with it. |
| `weightStep`, `weightProbability` | How boldly weights change. Tasks that need strong reactions need larger steps. |
| `selectionStrength` | High values follow the best network closely. Low values keep variety. |
| `keepBest` | This many of the best networks always stay, 3 by default, so one lucky network does not replace all others at once. With a high `selectionStrength` it changes little: lower that as well for more variety. |
| `populationSize` | More variety per generation. The number of networks varies around it, because parents stay. |
| `sameStarts` | On: everyone in a generation gets the same starts, so the comparison is fair. |

`nmode settings` lists all of them with their standard values. The examples in `examples/` have settings that work well for the poles.

## The window

`./gradlew :windsor:run` starts it. It keeps its runs in the folder `NMODE` in your home folder.

**Evolve.** "New experiment" offers your own experiments and the settings of the examples, or choose a task yourself. While it runs, each dot in the plot is one network. Click one: the purple line shows its ancestors, and the card at the bottom left shows its network. The line under the name says how far the present generation is: "57/110 tested" means that 57 of 110 networks have been tried. Settings on the right can be changed during a run, also those of the task, such as `steps`, the lifetime of an individual. They count from the next generation, and the run folder keeps a record of it. Only settings that decide on the sensors and motors are fixed. After a change of the task, scores cannot be compared with those before.

"Family tree", above the picture, shows everyone who has children in the next generation, with all ancestors back to the first network. Each network is a line that begins at its parent. After a crossover, a dashed line comes from the second parent; a point marks where. Many branches that go far back mean variety; if all come from one line a few generations ago, the search has narrowed down. "Open a run" also opens runs from the command line.

**Run.** Watch the selected network at work. Click a neuron or a connection to change it while it runs, cut a connection, or push the cart. "Undo" takes back one change at a time. The network can be saved, and exported as `.gml` or `.c`.

**Analyse.** Shows what the network does by itself, without its task:

| View | What it shows |
|---|---|
| Transients | the outputs over time |
| Bifurcation | what happens in the long run while one value changes: a line is rest, several lines are a cycle, a cloud is chaos |
| Basins | which behaviour each start leads to; more than one means that the network has a memory |
| Steps to settle | how long that takes |
| Period map | the length of the cycles while two values change |
| Return map | an output against its own next value |
| Liapunov exponents | above 0, small differences grow: chaos |
| Centrality | which neurons matter for the connections |

Drag a rectangle to zoom in. Click a point to see its values, then "Run it like this" takes them over into Run.

### Control by an assistant

An assistant that knows the Model Context Protocol (MCP), like Claude, can use the window: list your experiments, begin a new one for a robot, look at runs, start, pause and continue them, change settings, and take a picture. Everything it does can be seen in the window. For Claude Code, register it once:

```
claude mcp add --scope user nmode -- <path to nmode> mcp
```

The path is that of `nmode`, or of `nmode-cli` in the installed program (`NMODE.app/Contents/MacOS/nmode-cli`). Then open the window and ask. The window can be closed and opened again at any time.

The two programs talk over the file `~/.nmode/window.sock`, which only you can use; nothing goes over the network. The environment variable `NMODE_SOCKET` names another file. If two windows are open, the first one is controlled.

## Tasks

| Task | What the network has to do |
|---|---|
| `pole` | Balance a pole with 1 to 10 segments on a cart. Fitness: up to 100 points for 1000 steps. |
| `old-pole` | The pole of the original ISEE, for comparisons |
| `parity` | Say whether the number of active inputs is odd |
| `yars` | Drive any robot in YARS. Fitness: a weighted sum of its sensors. |

`nmode tasks` lists the settings of each task.

### Your own experiments

For a robot, one Java file says everything that is special about an experiment. The [README](../README.md#svenja-step-by-step) goes through one with an ant and lists what such a file can say. Some details:

- The files are in `~/NMODE/experiments`, directly or each in a folder of its own. The name of the file is the name of the experiment. Two with the same name are a mistake, and the names of the built-in tasks are taken.
- `nmode experiments` lists them with their settings, and says what is wrong with those that cannot be compiled.
- NMODE compiles a file when it is used, in memory, and again when it has changed. A run keeps the text in `config.json`, under `task.source`, and goes on with it even if the file is changed or gone.
- The constructor also runs once without a robot, to learn the settings. All sensors then show 0. Use `sensor` and the other settings only there and for fields, not in `step`.
- Without other settings, neurons cost nothing and a synapse costs 0.001, because the scores of experiments are often small.
- If the simulation breaks down and YARS sends numbers that are none, `step` is not called for them, and the trial ends with what was there before.
- The last program `yars` that worked is remembered in `~/.nmode/yars`. The environment variable `NMODE_YARS` names another one.
- What may run on this computer is in `~/.nmode/experiments-allowed`. Using a file by its name or path allows it; a run from elsewhere needs `nmode allow <folder> --yes`.

For something other than a robot in YARS, a Java class can implement `nmode.donnington.Task`.

About YARS:

- Every try starts in the same way, whatever the seed. More than one try per network brings nothing.
- The configuration must have exactly one robot, and its controller must be `TCPIP`.
- If YARS crashes or does not answer, the try is repeated once with a new YARS.
- YARS 0.14 leaves two connections open after every trial, so NMODE starts it anew after 100 trials, and its window closes and opens again. For a YARS without this mistake, set `restartAfter` to 10000.
- If NMODE itself is killed by force (`kill -9`), YARS may stay behind. A normal stop and Ctrl-C end it as well.

### Robots that walk

With `forward` set, the task `yars` rewards walking, in metres. In an experiment, `walk(...)` does the same. All sensors are given by their names in YARS.

| Setting | Meaning |
|---|---|
| `forward` | Position along the track. The way from the start is the basis of the fitness. With `-` in front, the robot should go to where it becomes smaller. |
| `sideways` | `sensor: weight`, metres lost for each metre of drift. |
| `feet`, `joints` | Contact sensors of the feet and angle sensors of the joints, separated by commas. |
| `alternate` | Neighbouring legs should alternate. The feet are then given in pairs, left and right, from front to back. |
| `height` | Sensor with the height of the body, which should be steady. |
| `rhythm` | The height should rise and fall evenly, like a sine, so every step is like the one before. The first two seconds do not count. |
| `tilts` | Angles of the body in degrees. The less it rocks, the more the way counts; a steady tilt costs nothing. |
| `cruise` | A comfortable speed in m/s. Going faster earns nothing more, so the evolution works on the walk instead. |
| `bounce` | A foot still counts as on the ground for this many steps after leaving it, so bouncing is not many small steps. The more a foot bounces, the less the way counts. |
| `stride` | The full way counts only from this length of a step on. Trembling forward in tiny steps earns little. |
| `naturalness` | From 0 to 1: how much the way depends on a natural walk. |
| `patience` | Ends a trial after this many steps without progress. |
| `penalty`, `tolerance`, `limits` | Points lost per step, from which value on, and when the trial ends. |
| `reversalPenalty` | Points lost whenever a motor command changes its direction. |

A walk is natural if every foot is on the ground for at least 30% and in the air for at least 20% of the time (the least used foot counts extra), at least half of the feet always carry the robot, and the joints move smoothly. With `alternate`, neighbouring legs should not be in the air together, and with `height` the body should not bob. The parts are multiplied, because none can replace another; only smooth joints and a calm body are averaged. No pattern of steps is prescribed; the tripod of insects is simply one that fulfils all of it. All of this is multiplied with the way, so standing still earns nothing.

Trials differ a lot by luck. `trials` with `worstWeight` lets the worst start count, and `screening` saves time: after the first start only the better half gets the others.

`--mirror left/right` gives both sides of a robot the same controller. The names of sensors and motors must differ only in these words.


### Modules

A controller can be divided into modules. A **design** is a small network that evolves once and is built in at one or more **places**, for example one leg on both sides. Modules exchange signals only over **connections**: directly, where each signal has a weight, or through a **coupling**, a design without motors that connects the modules around it.

In the window, choose "Modules" under "New experiment" and open the plan. The program looks at the names of the sensors and motors for left, right, front, centre and rear, or for numbers like leg 1 and leg 2, and proposes modules: all legs alike, pairs, or all different. An experiment can name its parts itself. Everything can be changed: drag a module to move it, drag from its dot to another one to connect them, and click a sensor or motor to give it to the chosen module or take it out. A design can begin with a network from an earlier run, and it can be kept as it is while the others evolve. The bars compare how many values the evolution has to find with and without modules. A plan is fixed once its run has started; "New run like this" begins a new experiment with the same settings and plan, but without the evolved networks. "Take from a run" on the page of the plan brings those along.

`nmode run <folder> --task yars ... --modules plan.json` starts with a plan. An `.xml` file of the first NMODE works as well; the best individual in it is taken, with its networks. The plan becomes a part of `config.json`, under `network.modules`. Every motor must be in exactly one module. A sensor in no module is not used.

Each child can differ from its parent in more than its values. These chances are in the group "Modules" of the settings:

| Setting | What happens |
|---|---|
| `stepChange` | Each design has its own step size, and it is inherited with small changes. So a design that works well can come to change in smaller steps than one that does not |
| `splitDesign` | A design with several places becomes two with the same network. Places next to each other stay together. The movements stay the same at first |
| `mergeDesigns` | Two designs with the same sensors, motors and numbers of signals become one |
| `changeConnections` | Two modules get a new connection, which changes nothing at first, or the weakest connection that evolution made goes. Those of the plan stay |
| `crossover` | The child has a second parent. If the networks have at least 80% of their synapses in common, all values come to lie between those of both. Otherwise one whole design comes from the second parent |

Splitting, merging and connections can be switched off on the page of the plan. `balanced`, in the group "Mutation", counts new synapses per existing synapse instead of per possible pair, so networks do not grow by themselves.

Modules need conventional synapses without a learning rule, and cannot be combined with `--mirror` or `--start`.

### Measures of behaviour

A measure describes what a robot does, whatever robot it is. It has a name, a calculation, one or more sensors and a range. Add them in the settings of the task, under "Behaviour". In a file, `measures` is one text:

```
Ground contact = share on (contact*) 0..1; Way = distance (body position 1, body position 2) 0..5
```

A star stands for any text, so `contact*` means all sensors whose name begins with "contact". Sensors that the network does not get can be measured too.

| Calculation | What it gives |
|---|---|
| `average`, `range`, `spread` | the mean value, from the lowest to the highest value, the standard deviation |
| `share on` | the share of the time above 0.5, for example on the ground |
| `times on` | how often per second a value goes above 0.5, for example steps |
| `turns`, `speed` | how often per second a value turns round, and how much it changes per second |
| `change` | the value at the end minus the one at the start |
| `distance`, `mean distance` | from the start, with the sensors as axes; at the end, or on average |
| `rhythm` | how evenly a value rises and falls, from 0 to 1 |
| `entropy` | how evenly a sensor uses its whole range, from 0 to 1 |
| `together` | whether sensors move together, from -1 to 1 |

With several sensors, most of them give the mean.

Measures can also give points. `score`, for example `Way: 10, Ground contact: -2`, adds each measure times its number at the end of a trial. `factors`, for example `Ground contact: 0.7`, then multiplies the whole score: this share of it is lost if the measure is at the lower end of its range, and nothing if it is at the upper end.

"Behaviour", above the picture of a run, shows where everyone in the latest generation is. With more than two measures, choose the two axes there. Measures can be added during a run.

"Walking on legs" is a ready-made score for robots with feet. Without measures of its own, such a run shows how long the feet are on the ground and how often they step.

### Different kinds of behaviour

A population tends to become a family: after some generations, everyone descends from the same ancestor and looks for improvements in the same place. The settings in the group "Diversity" work against that. They are off by default.

| Setting | What happens |
|---|---|
| `ways` | The best of each kind of behaviour stays. The first two measures are each divided into this many classes. Everyone is tested again in each generation, so nobody stays because of one lucky score |
| `youth` | A line that is younger than this many generations competes only with other young ones. A child with a design from another parent begins a new line, because its parts have to get used to each other |
| `newcomers` | So many children of the very first network come in each generation, each the beginning of a new line |

One half of the offspring is divided equally between the classes and the young ones, the other half goes to the best of all. Without measures, `ways` changes nothing.

Every class that has someone in it adds one who is tested again, so a generation can take longer than `populationSize` suggests.

## The run folder

| File | Contents |
|---|---|
| `config.json` | everything that decides the result: seed, task, settings, and changes during the run |
| `generations.csv` | one line per generation |
| `individuals.csv` | one line for everyone in every generation, with parents, fitness, the generation in which the line began, and traits |
| `networks.jsonl` | the network of everyone who had children |
| `best.json` | the fittest network of the latest generation |
| `checkpoint.json` | where to go on |
| `lock` | empty; keeps a second NMODE from working on the same run |

- The same `config.json` gives the same files, byte for byte, on any number of processors. This does not hold between different kinds of processors, because `sin` and `exp` can differ in the last digit.
- `nmode run new-folder --config old-folder/config.json` repeats a run.
- `nmode extract <folder> --id <n> --to network.json` gets any network of the run, also one that had no children.
- `best.json` follows the latest generation. The best network of a lucky generation is not always the most reliable one, so test it: `nmode replay <folder> --trials 100 --seed 1000`.

## Old files

`nmode convert old.xml new.json` reads a network of the original ISEE. `nmode extract evolution.xml` lists what is in an old evolution file, and takes networks out of it. Negative decays and some levels were never written by the old program, so they cannot come back.

Networks are written as `.json`, as `.gml` for drawing programs and as `.c`. The C file has no dependencies and computes the same as NMODE.

## Differences from the original

- Fixed mistakes are listed in [the plan](refactoring/PLAN.md). With `legacy=true` the evolution keeps those four that change how networks evolve.
- There is one population per run. The original could evolve several together.
- Gone: Dale's rule in its second form, and coupled learning parameters.
