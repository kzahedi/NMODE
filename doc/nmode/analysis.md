# How to improve the evolution of networks

As of 23 December 2026. Measured on Svenja (six legs, 24 motors, 30 leg sensors, the simulator YARS) with the algorithm of ISEE, and compared with the literature. The last section, the comparison with and without modules, is still open.

## In short

1. **Most children are thrown away because they differ too much from their parent.** With the usual step sizes, 66% of the children were worse than half of their parent. Smaller steps are the simplest improvement, and the best measured one.
2. **Networks grow by themselves.** Nine of ten children are larger than their parent, by 54 synapses in the middle. The children that led to the best ant grew by 26 in the middle. New synapses should count per existing synapse and not per possible pair.
3. **The population becomes one family.** After 20 generations everyone usually descended from one single ancestor. "Keep best" does not help against that, because the best ones are close relatives.
4. **Crossover works between close relatives by mixing, and hardly ever by exchanging single neurons.** Exchange needs units that mean the same in both parents. This is what modules are for.
5. **The order of the work is therefore:** step sizes, growth, modules, diversity. The first two help every network, also without modules.

## What the algorithm does now

A generation consists of the survivors and their children. Each child has one parent, and all its weights, biases, synapses and neurons can change at the same time. Everyone is tested, also the survivors again. The number of children grows exponentially with the distance to the best, measured in standard deviations. A few of the best always stay.

Three things in it are good and should stay: everyone in a generation gets the same starts, survivors are tested again and so cannot live on one lucky score, and results can be repeated exactly from the seed.

## What we measured

### Children

40 children of one ant with 2.91 points, for each kind of change:

| Change | At least 10% better | Worse than half | Middle |
|---|---|---|---|
| All, as usual (steps 0.15 and 0.3) | 10% | 60% | −60% |
| Only values, same steps | 12% | 50% | −51% |
| Only structure | 18% | 8% | −12% |
| Only values, steps 0.05 and 0.1 | 28% | 0% | −8% |
| Only values, steps 0.02 and 0.04 | 38% | 0% | −3% |

So the values do the damage, not the structure. "38% better" has to be read with care: with very small steps many children are nearly the same as the parent, and the score of the parent itself varies.

In the running evolution, the steps became three times smaller in generation 48, with everything else unchanged:

| Born in generation | Children | Better than the average of the parent | Worse than half of it |
|---|---|---|---|
| 5 to 47 | 2,573 | 10.5% | 66% |
| 48 to 107 | 3,728 | 16.8% | 37% |

The best ant before the change had an average of 4.52 and had led for 23 generations. 15 generations later there was one with 5.13. This is one run and no proof, but the direction is the same as in the test above.

37% is still a lot. In the test with small steps and no change of structure it was 0%, so what is left probably comes from the structure: a child gets about 60 new synapses at once.

### Growth

About 90% of the children are larger than their parent. The reason is in the arithmetic: a new synapse has a chance for each pair of neurons without one, and there are many times more such pairs than synapses. The line that leads to the best ant went from 1,058 to 1,436 synapses in 9 steps, by 4 to 110 each and 26 in the middle. So the successful children mostly grew less than usual, though three of the nine grew more.

Removing synapses afterwards is no way out. Without the weakest 10%, an ant fell from 2.86 to 2.52, and without 10% chosen at random to 0.24. Weights that look small matter.

### Narrowing

Different ancestors of the whole population, in the run with 107 generations:

| Generation | 5 generations earlier | 10 earlier | 20 earlier |
|---|---|---|---|
| 20 | 13 | 8 | 1 |
| 40 | 13 | 4 | 1 |
| 60 | 11 | 7 | 1 |
| 80 | 12 | 6 | 3 |
| 100 | 15 | 8 | 5 |

The last two rows look better, but only because the population stood still.

### Two parents

Three ants with 3.29, 3.07 and 2.37 points:

- Exchanging a neuron with all its synapses: 1 of 32 children was better than both parents.
- Mixing all weights of two relatives with the same structure: 3 of 6.

These are small numbers with two trials each. They only show that the first way is not promising.

### Luck

The score of one and the same ant varies between generations with a standard deviation of 0.22. A child that seems better by 0.2 may not be better at all. When an ant is chosen by hand, its average over at least four generations should count, never its best score.

## What the literature says

What was read is marked: **(P)** the abstract and at least parts of the paper, **(A)** only the abstract, **(S)** only search results. Numbers from (S) should be checked before anyone quotes them.

- **Safe mutations** (P): Lehman, Chen, Clune and Stanley ([2018](https://arxiv.org/abs/1712.06563)) scale the change of each weight by how strongly the outputs react to it. A simple genetic algorithm could then evolve deep and recurrent networks. This is our finding about step sizes, but for every single weight. It fits our networks well, because they are small and the reaction can be calculated from recorded sensor values without a simulator.
- **Safe crossover** (P): Uriot and Izzo ([2020](https://arxiv.org/abs/2003.10306)) first find out which neurons of the two parents do the same, and only then mix. In image recognition, parents with about 40% correct had children with about 10% without this step and about 25% with it. So even the careful way loses a lot, with parents that are not related.
- **NEAT** (S): Stanley and Miikkulainen ([2002](https://nn.cs.utexas.edu/pub-view.php?PubID=114)) give every synapse a number when it first appears, so that parents can be compared later. New structure is protected because networks compete mainly with similar ones. Without either of these parts, the method became worse.
- **Modularity** (A): Clune, Mouret and Lipson ([2013](https://arxiv.org/abs/1207.2743)) found that networks become modular if connections have a cost, and that such networks also adapt faster. Our costs do the same in principle, but at 0.001 per synapse they have hardly any weight against scores of 5.
- **Symmetry that breaks** (S): Valsalam and Miikkulainen ([ENSO](https://nn.cs.utexas.edu/demos/enso-robots/)) begin with equal controllers for all legs of a robot and let evolution give up this symmetry step by step. This is the closest relative of splitting designs. Their systematic way was better than fixed symmetries and than breaking it at random. Splitting between neighbours, as NMODE does it now, is a simple form of it.
- **Different behaviour** (S): Mouret and Doncieux ([2012](https://hal.archives-ouvertes.fr/hal-00687609)) compared several ways to reward unusual behaviour in three robot tasks and with two kinds of networks. It helped in all of them.
- **MAP-Elites** (P): Mouret and Clune ([2015](https://arxiv.org/abs/1504.04909)) keep the best for each class of behaviour. In their network task it found better solutions than an ordinary evolution, more reliably. In a second one, soft robots, it covered more classes, but the best solution was no better.
- **MAP-Elites for large networks** (P): Colas and others ([2020](https://arxiv.org/abs/2003.01825)). With simple random mutations it failed for a simulated ant with about 100,000 weights; with a better way to choose the direction it worked. An archive does not replace good mutations.
- **Luck in archives** (S): Flageat and Cully ([2023](https://arxiv.org/abs/2302.00463)) describe how archives fill with lucky solutions if the score is noisy. Because of this, NMODE tests its archive again in every generation.
- **Age** (S): Schmidt and Lipson ([2010](https://link.springer.com/doi/10.1007/978-1-4419-7747-2_8)) let age count as a second goal next to fitness and add a random newcomer in each generation. They report three times better performance than similar methods. The first NMODE already worked this way.

**On the first NMODE** ([2017](https://arxiv.org/abs/1701.05121), P): it needed about 10 generations for a simple walking machine with six legs, and evolved Svenja leg pair by leg pair. The paper has no comparison with networks without modules. This is what is missing, and what the comparison here is for.

## Recommendations

| | What | State | Why |
|---|---|---|---|
| 1 | Smaller steps, each design with its own, inherited | built, for modules | strongest effect in our tests |
| 2 | New synapses per existing synapse (`balanced`) | built, off | nine of ten children grow |
| 3 | Change either values or structure in a child, not both | open | after smaller steps, the structure probably does most of the damage; and one can see which change helped |
| 4 | Step size per weight, from the reaction of the outputs | open | safe mutations; needs no additional trials |
| 5 | Modules that split | built | a change in one leg cannot damage the others; parents have parts that mean the same |
| 6 | Classes of behaviour, protection for new lines, newcomers | built, off | after 20 generations everyone is one family |
| 7 | Costs of synapses in relation to the score | open | 0.001 per synapse is too little to have an effect |

I would do 3 next. It is small, helps networks with and without modules, and makes the data of every run easier to read. After that 4, because it goes to the root of the problem.

## What this analysis cannot say

- Almost everything was measured on one robot and with ants from one family.
- The change of the step sizes was one run without a second one for comparison.
- Whether modules find better ants is open. The comparison below decides that.

## Comparison with and without modules

Running since 23 December 2026: four plans with three seeds each, from empty networks, with the same settings and equal numbers of trials.

| Plan | Values to find | What it is |
|---|---|---|
| one | 1,320 | one module with everything, so a network without modules |
| sides | 540 | left and right share a design |
| pairs | 240 | three pairs of legs with a design each |
| legs | 128 | one design for all legs; evolution may split it |
