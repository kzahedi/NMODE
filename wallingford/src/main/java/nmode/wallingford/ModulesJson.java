package nmode.wallingford;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import nmode.cholsey.Genome;
import nmode.reading.NetworkJson;
import nmode.wallingford.ModulePlan.Connection;
import nmode.wallingford.ModulePlan.Design;
import nmode.wallingford.ModulePlan.Freedom;
import nmode.wallingford.ModulePlan.Place;

/** Plans and the networks of modules as JSON. A plan uses names, so that a person can read and change it. */
final class ModulesJson {
  private ModulesJson() {}

  static ObjectNode toNode(ModulePlan plan) {
    ObjectNode root = JsonNodeFactory.instance.objectNode();
    plan.sensors().forEach(root.putArray("sensors")::add);
    plan.motors().forEach(root.putArray("motors")::add);
    ArrayNode designs = root.putArray("designs");
    for (Design d : plan.designs()) {
      ObjectNode node = designs.addObject();
      node.put("name", d.name()).put("coupling", d.coupling()).put("evolve", d.evolve()).put("swap", d.swap());
      node.set("start", d.start() == null ? node.nullNode() : NetworkJson.toNode(d.start()));
    }
    ArrayNode places = root.putArray("places");
    for (Place p : plan.places()) {
      ObjectNode node = places.addObject();
      node.put("name", p.name()).put("design", plan.designs().get(p.design()).name());
      ArrayNode ownSensors = node.putArray("sensors");
      p.sensors().forEach(s -> ownSensors.add(plan.sensors().get(s)));
      ArrayNode ownMotors = node.putArray("motors");
      p.motors().forEach(m -> ownMotors.add(plan.motors().get(m)));
      node.put("mirrored", p.mirrored()).put("x", p.x()).put("y", p.y());
    }
    ArrayNode connections = root.putArray("connections");
    for (Connection c : plan.connections()) {
      connections
          .addObject()
          .put("from", plan.places().get(c.one()).name())
          .put("to", plan.places().get(c.other()).name())
          .put("there", c.there())
          .put("back", c.back());
      if (!c.weights().isEmpty()) {
        c.weights().forEach(((ObjectNode) connections.get(connections.size() - 1)).putArray("weights")::add);
      }
    }
    Freedom f = plan.freedom();
    root.putObject("evolution")
        .put("split", f.split())
        .put("merge", f.merge())
        .put("connections", f.connections())
        .put("modules", f.modules());
    return root;
  }

  static ModulePlan plan(JsonNode root) {
    onlyKnown(root, "sensors", "motors", "designs", "places", "connections", "evolution");
    List<String> sensors = texts(root.path("sensors"));
    List<String> motors = texts(root.path("motors"));
    var designs = new ArrayList<Design>();
    for (JsonNode d : root.path("designs")) {
      onlyKnown(d, "name", "coupling", "evolve", "swap", "start");
      designs.add(
          new Design(
              text(d, "name"), on(d, "coupling", false), on(d, "evolve", true), on(d, "swap", true),
              d.hasNonNull("start") ? NetworkJson.fromNode(d.get("start")) : null));
    }
    List<String> designNames = designs.stream().map(Design::name).toList();
    var places = new ArrayList<Place>();
    for (JsonNode p : root.path("places")) {
      onlyKnown(p, "name", "design", "sensors", "motors", "mirrored", "x", "y");
      places.add(
          new Place(
              text(p, "name"), number(designNames, text(p, "design"), "design"),
              numbers(sensors, p.path("sensors"), "sensor"), numbers(motors, p.path("motors"), "motor"),
              on(p, "mirrored", false), p.path("x").asDouble(), p.path("y").asDouble()));
    }
    List<String> placeNames = places.stream().map(Place::name).toList();
    var connections = new ArrayList<Connection>();
    for (JsonNode c : root.path("connections")) {
      onlyKnown(c, "from", "to", "there", "back", "weights");
      connections.add(
          new Connection(
              number(placeNames, text(c, "from"), "place"), number(placeNames, text(c, "to"), "place"),
              c.path("there").asInt(1), c.path("back").asInt(1), weights(c.path("weights"))));
    }
    JsonNode e = root.path("evolution");
    onlyKnown(e, "split", "merge", "connections", "modules");
    Freedom standard = Freedom.STANDARD;
    return new ModulePlan(
        sensors, motors, designs, places, connections,
        new Freedom(
            on(e, "split", standard.split()), on(e, "merge", standard.merge()),
            on(e, "connections", standard.connections()), on(e, "modules", standard.modules())));
  }

  static ObjectNode toNode(Modules modules) {
    ObjectNode root = JsonNodeFactory.instance.objectNode();
    ArrayNode parts = root.putArray("parts");
    for (Modules.Part part : modules.parts()) {
      ObjectNode node = parts.addObject();
      node.put("id", part.id()).put("design", part.design()).put("step", part.step());
      node.set("network", NetworkJson.toNode(part.network()));
    }
    modules.uses().forEach(root.putArray("uses")::add);
    ArrayNode connections = root.putArray("connections");
    for (Connection c : modules.connections()) {
      ObjectNode node = connections.addObject();
      node.put("one", c.one()).put("other", c.other()).put("there", c.there()).put("back", c.back());
      c.weights().forEach(node.putArray("weights")::add);
    }
    return root;
  }

  static Modules modules(JsonNode root) {
    if (!root.has("connections")) {
      throw new IllegalArgumentException("modules: this run is from a trial version of 23 December 2026");
    }
    var parts = new ArrayList<Modules.Part>();
    for (JsonNode part : root.path("parts")) {
      Genome network = NetworkJson.fromNode(part.path("network"));
      parts.add(new Modules.Part(part.path("id").asLong(), part.path("design").asInt(), part.path("step").asDouble(), network));
    }
    var uses = new ArrayList<Integer>();
    root.path("uses").forEach(u -> uses.add(u.asInt()));
    var connections = new ArrayList<Connection>();
    for (JsonNode c : root.path("connections")) {
      connections.add(
          new Connection(
              c.path("one").asInt(), c.path("other").asInt(), c.path("there").asInt(), c.path("back").asInt(),
              weights(c.path("weights"))));
    }
    return new Modules(parts, uses, connections);
  }

  private static List<Double> weights(JsonNode array) {
    var weights = new ArrayList<Double>();
    array.forEach(w -> weights.add(w.asDouble()));
    return weights;
  }

  private static void onlyKnown(JsonNode node, String... names) {
    for (var field : node.properties()) {
      if (!Set.of(names).contains(field.getKey())) {
        throw new IllegalArgumentException(
            "modules: unknown entry \"%s\", known are %s".formatted(field.getKey(), List.of(names)));
      }
    }
  }

  private static String text(JsonNode node, String name) {
    if (!node.path(name).isTextual()) {
      throw new IllegalArgumentException("modules: \"%s\" is missing in %s".formatted(name, node));
    }
    return node.get(name).asText();
  }

  private static boolean on(JsonNode node, String name, boolean otherwise) {
    JsonNode value = node.path(name);
    if (!value.isMissingNode() && !value.isBoolean()) {
      throw new IllegalArgumentException("modules: \"%s\" must be true or false, not %s".formatted(name, value));
    }
    return value.asBoolean(otherwise);
  }

  private static List<String> texts(JsonNode array) {
    var texts = new ArrayList<String>();
    array.forEach(t -> texts.add(t.asText()));
    return texts;
  }

  private static List<Integer> numbers(List<String> names, JsonNode array, String what) {
    return texts(array).stream().map(name -> number(names, name, what)).toList();
  }

  private static int number(List<String> names, String name, String what) {
    int found = names.indexOf(name);
    if (found < 0) {
      throw new IllegalArgumentException("modules: there is no %s \"%s\". There are %s".formatted(what, name, names));
    }
    return found;
  }
}
