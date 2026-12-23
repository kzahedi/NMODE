# Modules in NMODE

Concept, 23 December 2026. `mockup.html` shows the page for the settings. "The first NMODE" is the program from 2015 to 2017. What is built is under "Order".

## Aim

Crossover and lasting variety for networks whose structure evolves. Both need parts that can be exchanged, whatever they look like inside. That is the idea of the first NMODE (arXiv 1701.05121).

## Words

- **Design**: a small network with sensors, motors, hidden neurons and connections to the outside. It is evolved once.
- **Place**: where a design is built in, for example front left. One design can have several places, also mirrored.
- **Connection**: the only way for signals between modules. Its number and meaning are fixed for a kind of design, so every leg fits everywhere.
- **Plan**: all designs, their places and connections. In the first NMODE this is the `configuration`.

## Taken over from the first NMODE

Copied and mirrored modules, connections as the only way between modules, whole modules exchanged between parents, a new neuron in the middle of a synapse (weights 1 and the old one), distance-based new synapses, and parents that are compared by age and fitness together, with a new random individual in every generation.

## What is new

1. **Splitting**: a design with several places may become two. Both start as exact copies, so the walk does not change at first. Evolution can begin with one leg for all and find out itself whether front legs need to be different.
2. **Matching by descent**: every design keeps its number for good. Parents exchange designs of the same origin, not those at the same position in a list, so they may have different numbers of designs. Neurons have no numbers of their own: two networks count as close relatives if they have equally many neurons and at least 80% of their synapses in common, and only then are their values mixed.
3. **Exchanged designs get time**: they did not evolve with the rest. The first NMODE already protects young individuals; here a child with an exchanged design counts as young again.
4. **Different ways of walking are kept**: an archive with the best ant for each combination of, for example, step rhythm and share of feet on the ground. Parents come from all of it.
5. **Step sizes that adapt**: each design has its own, and it is inherited. In our test 38% of the children were better than the parent with very small steps, and 10% with the present settings.
6. **Growth in balance**: with the setting `balanced`, new synapses count per existing synapse, like lost ones, and no longer per possible pair. It is off by default.

## The page

- Middle: the plan on top of the body. Modules are moved, added and removed freely. Dragging from the dot of a module to another one connects them.
- Top: start from nothing or from a proposal (one leg, three pairs, six legs). Afterwards everything can be changed.
- Left: the designs, new modules, and the sensors and motors that belong to no module yet.
- Right: the chosen module with its design, sensors, motors and signals, or the chosen connection with the signals in each direction. Below it, what evolution may do with the plan.
- Bottom: how many values evolution has to find.

NMODE proposes the plan from the names of the sensors and motors ("front left ..."), as it already does for left and right. Other robots get a plain arrangement instead of a body.

While a run is going, the same picture shows which design changed, where it came from, and which one was exchanged.

## Decided on 23 December 2026

- Modules are connected directly or through coupling modules, as in the first NMODE. A direct connection has a weight of its own.
- Modules inside modules: the file format allows them from the start, the page follows later.
- Positions come from the YARS file and can be changed by hand.
- The plan is free: any number of modules, any sensors and motors in them, for any robot.

Proposed, not decided: evolution may split and merge designs and change connections. Adding modules can be switched on.

## Measured on ant 501

40 children per kind, 2 trials each, the same starts. Parent 2.91.

| Mutation | Better than the parent | Lost more than half | Typical change |
|---|---|---|---|
| As now | 10% | 60% | -60% |
| Only weights, step 0.05 instead of 0.15 | 28% | 0% | -8% |
| Only weights, step 0.02 | 38% | 0% | -3% |
| Only structure, as now | 18% | 8% | -12% |
| Only structure, about ten times gentler | 30% | 0% | -1% |

Without its weakest 25% of synapses the ant still reached 2.57 instead of 2.86 (4 trials); without a random 10% it fell to 0.24.

Crossover with two relatives, 2 trials, parents 3.29, 3.07 and 2.37: exchanging single neurons gave 1 of 32 children better than both parents, mixing the weights of matched networks 3 of 6. These are few children, so this is only a hint.

## Found in the 2017 ant

Its module "cpg" reads the neurons "input 1" of the legs and writes to "output 1". But inside the legs nothing writes to "input 1" and nothing reads "output 1" except "output 1" of the coupling itself. So the coupling had no effect: without its synapses all movements are the same. The legs only worked together over the body. Here a coupling reads what the legs give out and writes to what they take in. Imported networks keep their old synapses as they are.

## Files

The plan becomes a part of `config.json`. Files of the first NMODE (`<module>`, `<copy>`, `<mirror>`, connectors) can be imported. The simulator still gets one whole network, so replaying, analysing and exporting stay as they are. Runs without modules work as before.

## Order

1. Plan, designs and places, import, and a check that the 2017 ant walks the same way as before. **Built.** The motors of the best 2017 ant differ by less than 1e-12 in 1,000 steps from the formulas of the old program.
2. The page. **Built.**
3. Mutation inside designs with adapting steps, splitting, merging, new connections, exchange between parents. **Built.** A split and a new connection leave the movements the same at first; tests check this. Whether all this finds better ants is open until step 5.
4. Archive of ways of walking, and age. **Built**, off by default: `ways`, `youth` and `newcomers`. The archive is a part of the population and is tested again in every generation, because one lucky score would otherwise stay for good. In a first short run with the 2017 ant everyone was in a few of the 25 classes, so walking robots may need finer ones.
5. Comparison: with and without modules, the same number of trials, several seeds each.

The comparison decides what becomes the standard.
