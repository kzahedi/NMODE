package nmode.reading;

import nmode.cholsey.Genome;
import nmode.cholsey.NeuronGene;
import nmode.cholsey.NeuronType;
import nmode.cholsey.SynapseGene;
import java.util.HashSet;
import java.util.Locale;

/**
 * Networks as GML, for graph programs such as yEd and Gephi. The picture has the inputs at the top, then the hidden
 * neurons in a circle, the outputs and the read buffers. Positive weights are red, negative ones blue, and the
 * strongest ones have the widest lines. The exact values are there too, for programs that calculate.
 */
public final class Gml {
  private static final double DISTANCE = 80;
  private static final double MARGIN = 100;

  private Gml() {}

  public static String toGml(Genome genome) {
    var out = new StringBuilder("graph [\n  directed 1\n");
    if (hasParallelSynapses(genome)) {
      // Some programs reject two edges between the same nodes without this.
      out.append("  multigraph 1\n");
    }
    appendNodes(out, genome);
    appendEdges(out, genome);
    return out.append("]\n").toString();
  }

  private static boolean hasParallelSynapses(Genome genome) {
    var pairs = new HashSet<Long>();
    return genome.synapses().stream().anyMatch(s -> !pairs.add(((long) s.source() << 32) + s.target()));
  }

  private static void appendNodes(StringBuilder out, Genome genome) {
    int hidden = genome.count(NeuronType.HIDDEN);
    // In a circle, because lines between neurons in a row would hide each other.
    double radius = hidden < 2 ? 0 : DISTANCE / 2 / Math.sin(Math.PI / hidden);
    double width = 2 * radius;
    for (NeuronType type : NeuronType.values()) {
      if (type != NeuronType.HIDDEN) {
        width = Math.max(width, DISTANCE * (genome.count(type) - 1));
      }
    }
    double middle = MARGIN + width / 2;
    double centre = MARGIN + DISTANCE + radius;
    double outputs = centre + radius + DISTANCE;

    for (NeuronType type : NeuronType.values()) {
      int[] indices = genome.indices(type);
      for (int i = 0; i < indices.length; i++) {
        double inRow = middle + DISTANCE * (i - (indices.length - 1) / 2.0);
        double angle = 2 * Math.PI * i / indices.length;
        NeuronGene neuron = genome.neurons().get(indices[i]);
        switch (type) {
          case INPUT -> appendNode(out, indices[i], neuron, "input", "#F2A541", inRow, MARGIN);
          case HIDDEN ->
              appendNode(
                  out, indices[i], neuron, "hidden", "#A9B4C2", middle + radius * Math.cos(angle),
                  centre + radius * Math.sin(angle));
          case OUTPUT -> appendNode(out, indices[i], neuron, "output", "#6FBF73", inRow, outputs);
          case READ_BUFFER ->
              appendNode(out, indices[i], neuron, "read buffer", "#C9A0DC", inRow, outputs + DISTANCE);
        }
      }
    }
  }

  private static void appendNode(
      StringBuilder out, int id, NeuronGene neuron, String type, String colour, double x, double y) {
    out.append(
        String.format(
            Locale.ROOT,
            """
              node [
                id %d
                label "%s %d"
                type "%s"
                bias %s
                kappa %s
                graphics [
                  x %.1f
                  y %.1f
                  w 40.0
                  h 40.0
                  type "ellipse"
                  fill "%s"
                ]
              ]
            """,
            id, type, id, type, neuron.bias(), neuron.kappa(), x, y, colour));
  }

  private static void appendEdges(StringBuilder out, Genome genome) {
    double largest = genome.synapses().stream().mapToDouble(s -> Math.abs(genome.weight(s))).max().orElse(0);
    for (SynapseGene s : genome.synapses()) {
      double weight = genome.weight(s);
      String colour = weight > 0 ? "#C0392B" : weight < 0 ? "#2E6DA4" : "#999999";
      double width = largest == 0 ? 1 : 1 + 4 * (Math.abs(weight) / largest);
      out.append(
          String.format(
              Locale.ROOT,
              """
                edge [
                  source %d
                  target %d
                  label "%.3g"
                  weight %s
                  graphics [
                    type "line"
                    width %.1f
                    fill "%s"
                    targetArrow "standard"
                  ]
                ]
              """,
              s.source(), s.target(), weight, weight, width, colour));
    }
  }
}
