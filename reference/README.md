# Reference data

Recorded from the original code by `./gradlew :legacy:recordReference`, except for the 30 evolution runs in `baseline/`. The new modules are checked against it. The names of all columns are in the first line of each file. Numbers are written so that they read back exactly.

This text is meant to be enough to use the data without reading the old code. It describes what the old code does, including its mistakes.

## Networks

`networks/` holds 40 random networks, `special-networks/` 15 with cases that the random ones miss. Each folder has:

| File | Contents |
|---|---|
| `neurons.csv` | one line per neuron |
| `synapses.csv` | one line per synapse, in the order in which they are added up |
| `steps.csv` | activation and output of every neuron after each step |
| `network.xml` | the network as the old code writes it; negative kappa is missing (bug 2) |

**One step**

1. The new input values become the activation of the input neurons. Their output is `activation + bias`, at once, so an input takes effect in the same step.
2. All other neurons, all at the same time: `activation = kappa * activation + bias + sum(weight * output of source)`. The outputs of other neurons are those of the previous step. Several synapses between the same two neurons add up. Synapses into input neurons have no effect.
3. The learning rule changes the levels, if there is one.
4. `output = f(activation)`, with `tanh` or the sigmoid `1 / (1 + exp(-x))`. A read buffer has `output = activation + bias` instead, so its bias counts twice.

**Weight**

- `conventional`: `strength`. The type has no meaning.
- `dynamic`: `transmitter(source) * receptor(target)`, negative if the type is `inhibitory`. `strength` has no meaning. An input neuron always has transmitter 1, a read buffer always has transmitter 0 and receptor 1.
- `effective` is the resulting weight before the first step.

**Checking**

Row 0 is the start. Its outputs are random and do not match the activations, so set both. Check single steps: start from row t-1, take the activations of the input neurons from row t, and expect row t. Small differences can grow over many steps, so a free run is a different test.

## Learning rules

`learning-rules/<rule>/` has the same files, with the parameters of the rule in `neurons.csv`, and bias and levels of every neuron in `steps.csv`. There are several short runs per network (column `run`).

The only rule in the repository is `Empty`. It sets transmitter and receptor to 0, for output and hidden neurons. The new levels count from the next step.

## Pole

`steps.csv` and `special-steps.csv` hold independent single steps of 0.01 s: the state before, the force, the state after. With g = 9.81, cart M = 1, pole m = 0.1, half length l = 0.5, cart friction c = 0.0005, pole friction p = 0.000002, F = force, s = sign of `xSpeed` (0 for 0), w = `angleSpeed`:

```
angleAcceleration = ((m + M) * g * sin(angle)
                     - cos(angle) * (F - p * w - c * s + m * l * w * w * sin(angle)))
                    / (l * (4/3 * (m + M) - m * cos(angle)^2))
xAcceleration     = (F + m * l * (w * w * sin(angle) - angleAcceleration * cos(angle) - c * s)) / (m + M)
```

The friction terms are not those of the textbook (bug 7). First both speeds are updated, then `x` and `angle` with the new speeds. The step has failed if |x| > 2.4 or |angle| > pi / 12. Each value beyond its limit is set to the limit; the speeds stay.

`evaluations.csv` and `special-evaluations.csv` hold complete runs of a network with one output neuron:

- Start: `startX`, `startAngle`, speeds 0, activation of the output neuron `startActivation`.
- Each step: the inputs are x / 2.4, angle / (pi / 12), xSpeed / 2.4 and angleSpeed / (pi / 12), or only the first two. The network makes one step. The force is 10 * output, with the sigmoid 10 * (2 * output - 1). In the first 3 steps the force is 0.
- End: after `maxSteps`, or after the first failed step, which is counted in `steps`.
- `fitness` = sum of 0.01 * (6 * (1 - |angle| / (pi / 12)) + 4 * (1 - |x| / 2.4)) after each step, minus 0.0001 * |last force|. The sum leaves out the first `maxSteps - scoredSteps + 1` steps. In `evaluations.csv` both are 1000. Using only the last force is bug 6.

## Baseline

How well the old evolution learns to balance the pole, for comparing whole programs instead of single steps. Settings: 50 individuals, 1000 steps per evaluation, otherwise the defaults of the old classes. EvoSun itself starts with 35 individuals and 2000 steps, so its fitness values are about twice as high.

- `baseline/generations.csv`: 30 runs of 200 generations. Best and mean fitness are before costs. Recorded by `./gradlew :legacy:recordBaseline`; `checkBaseline` repeats it. `reference.Comparison` tells whether two such files come from the same evolution.
- `baseline/mutation-step.csv`: 5000 offspring of ten fixed parents after one mutation step. Finds small mistakes that whole runs do not show, see `MutationStep.java`.

## Files and exports

- `files/evolution.xml` is an evolution file as EvoSun writes it, and `files/evolution.csv` lists what is in it: for each generation and population the 5 best individuals, then the oldest one.
- `exports/` has the GML and C export of some networks from `networks/`. The C code does not compute the same as the network, see the bug list in `doc/refactoring/PLAN.md`.
