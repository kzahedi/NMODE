# Tutorial: from a pole to a robot

You need Java 25. All commands are typed in the folder of NMODE. Your numbers will differ from the ones here only if you use another seed: the same settings and the same seed always give the same networks, on any number of processors.

Build the command line once:

```
./gradlew :newbury:installDist
alias nmode=$PWD/newbury/build/install/nmode/bin/nmode
nmode help
```

Everything up to step 4 also works in the window: `./gradlew :windsor:run`, then "New experiment". The [user guide](guide.md#the-window) explains it.

## 1. Balance a pole

A cart stands on a track of 4.8 m. A pole of 1 m stands on it and wants to fall. The network sees where the cart is, how far the pole leans and how fast both change. It pushes the cart with up to 10 N to the left or right.

```
nmode run my-pole --config examples/pole-1.json --target 98.5
```

Each line is a generation. Fitness is counted in points: 100 is a pole that stands perfectly upright in the middle for the whole ten seconds. A pole that falls ends the try at once. The run stops at 98.5 points, usually after 2 to 12 generations.

The folder `my-pole` now has everything about the run. Try the best network on starts that it has never seen:

```
nmode replay my-pole --trials 20 --seed 1000
```

1000 steps means that the pole did not fall. Look at the network itself:

```
nmode show my-pole/best.json
```

Often one or two synapses do most of the work: the lean of the pole goes to the output with a large weight. The cart follows the pole.

## 2. Take away the speeds

Without speeds, one look is not enough. The same lean can mean "falling" or "getting up". The network needs a memory, and that means feedback: synapses that lead back to where they came from.

```
nmode run no-speeds --config examples/pole-1-no-speeds.json --seed 4 --target 98.5
nmode show no-speeds/best.json
```

This run stops in generation 37. In the list, look for synapses from a neuron to itself, or from the output to a hidden neuron. They keep the memory.

## 3. Two and three segments

Now the pole has hinges, like a chain standing on its end. Its length and weight stay the same.

```
nmode run two   --config examples/pole-2.json --target 98.5
nmode run two-b --config examples/pole-2-no-speeds.json --target 98.5
nmode run three --config examples/pole-3.json --target 96.5
```

What to expect, from ten runs each with seeds 1 to 10, on one processor core of an Apple M4:

| Task | Runs that reached the goal | Generations: fewest, median, most | Seconds: median, most | Of 200 new starts, the best network keeps up: fewest, median |
|---|---|---|---|---|
| 1 segment | 10 of 10 | 2, 6, 12 | 1, 2 | 200, 200 |
| 1 segment, no speeds | 10 of 10 | 2, 21, 53 | 2, 5 | 200, 200 |
| 2 segments | 10 of 10 | 5, 13, 50 | 2, 12 | 155, 200 |
| 2 segments, no speeds | 10 of 10 | 69, 119, 299 | 18, 27 | 80, 200 |
| 3 segments | 10 of 10 | 14, 20, 58 | 12, 56 | 141, 180 |

The last column matters. A network can reach the goal because its start was easy. More tries per network (`--set trials=10`) cost time and give networks that hold up better. That is why the example for three segments uses ten.

**Three segments without speeds** are at the edge. The settings in `examples/pole-3-no-speeds.json` needed many generations: after nine minutes on two threads, the most reliable network of the run kept the pole up for ten seconds in 885 of 1000 new starts. It has a single hidden neuron. It hardly watches the position, so the cart sooner or later reaches the end of the track: only 2 of 200 starts lasted a minute. Try it:

```
nmode replay examples/networks/pole-3-no-speeds.json --task pole --set segments=3 \
  --set speeds=false --set startAngle=0.5 --set startPosition=0.2 --trials 20
```

Three segments start with at most 0.5 degrees. From 2 degrees, even a controller calculated with the full equations fails in 40% of the starts: the motor is too weak.

## 4. Look inside

Everything here writes tables that any program can plot.

```
nmode analyse transient    no-speeds/best.json --inputs 0,0.5 --steps 30
nmode analyse bifurcation  no-speeds/best.json --vary input1=-1:1 --to bifurcation.csv
nmode analyse centrality   no-speeds/best.json
```

The bifurcation table holds the outputs for each lean of the pole, after the network has settled. More than one value for the same lean means that the network oscillates there.

## 5. Drive a robot

For real robots NMODE uses the simulator [YARS](https://github.com/kzahedi/YARS). Build it without its window:

```
git clone https://github.com/kzahedi/YARS.git
cmake -S YARS -B YARS/build -DYARS_USE_VISUALISATION=OFF -DYARS_BUILD_TESTS=OFF
cmake --build YARS/build -j
```

### Two wheels

The vehicle has two wheels and six distance sensors. YARS knows no fitness, so you say which sensors count. Here a point is a step at full speed forwards:

```
nmode run vehicle --task yars \
  --set executable=YARS/build/bin/yars \
  --set configuration=YARS/xml/braitenberg_controller_tcpip.json \
  --set steps=300 \
  --set "inputs=left 1,left 2,left 3,right 3,right 2,right 1" \
  --set "reward=main body velocity 1: 1" \
  --set populationSize=20 --set neuronCost=0.01 --set synapseCost=0.01 \
  --set selectionStrength=2 --set weightStep=0.6 --set lostSynapse=0.1 \
  --generations 40 --threads 3
nmode replay vehicle --trials 1 --trace vehicle.csv
```

Each thread starts its own YARS. The vehicle learns to drive forwards within a few generations.

### Six legs

The hexapod has twelve motors. Copy `examples/yars/hexapod_tcpip.json` to `YARS/xml/`. Then watch what an evolved network does:

```
nmode replay examples/networks/hexapod.json --task yars \
  --set executable=YARS/build/bin/yars \
  --set configuration=YARS/xml/hexapod_tcpip.json \
  --set steps=150 --set "reward=main body velocity 1: 1" \
  --trials 1 --trace hexapod.csv
```

In 15 seconds it ends up 7 to 11 m from where it started, depending on the random activity of the network at the start (`--seed`). In `hexapod.csv` all joints swing in the same rhythm. Nobody asked for a rhythm; only speed counted. It walks in a curve for the same reason. This is how it was evolved, in about seven minutes with four threads:

```
nmode run hexapod --task yars \
  --set executable=YARS/build/bin/yars \
  --set configuration=YARS/xml/hexapod_tcpip.json \
  --set steps=150 --set "reward=main body velocity 1: 1" \
  --set populationSize=30 --set neuronCost=0.001 --set synapseCost=0.001 \
  --set selectionStrength=2 --set weightStep=0.6 --set lostSynapse=0.03 \
  --set newSynapse=0.015 --set connectivity=0.2 --set newNeuron=0.01 \
  --set lostNeuron=0.03 --set randomActivity=false --generations 120 --threads 4
```

## 6. Change something

`nmode tasks` and `nmode settings` list everything that can be set. A run can be stopped at any time with Ctrl-C and goes on with `nmode resume my-pole`. It then gives exactly the result it would have given without the break.

Good first questions:

- What do synapses cost? Try `--set synapseCost=0`, `0.05` and `2` with `examples/pole-2.json`.
- Can one network handle strong starts? Try `--set startAngle=5` with two segments.
- Can the hexapod walk straight? Add something like `, main body velocity 2: -0.5` to the reward, or think of a better one.
