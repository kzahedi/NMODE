package nmode.windsor;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;

/**
 * Colours and fonts. Orange always means positive or excitatory, blue negative or inhibitory, purple the selection.
 * Everything else is neutral.
 */
final class Theme {
  record Palette(
      Color ground, Color panel, Color line, Color ink, Color soft, Color faint, Color positive, Color negative,
      Color select) {}

  /**
   * Colours for areas that can touch each other in any order. Every pair was checked with the usual models of colour
   * blindness. Purple is not among them, because it is the selection.
   *
   * @param looks one for each {@link Findings.Look}
   * @param groups for the most frequent attractors, then one for all others
   */
  private record Areas(Color[] looks, Color[] groups) {
    static Areas of(String looks, String groups) {
      return new Areas(colors(looks), colors(groups));
    }

    private static Color[] colors(String all) {
      return java.util.Arrays.stream(all.split(" ")).map(Color::web).toArray(Color[]::new);
    }
  }

  private static final Areas LIGHT_AREAS =
      Areas.of(
          "#D3DBDA #73B6FC #3F84C8 #014A8E #DAB453 #AA791B #63A790 #656565 #233037",
          "#1E5A96 #FBC66C #1F8D73 #91380E #A3B0B3");
  private static final Areas NIGHT_AREAS =
      Areas.of(
          "#35434A #92C7FA #5994DF #155FA3 #E2C275 #B1871E #4BAD8E #737576 #E6ECEB",
          "#76A6ED #E7C061 #53AB84 #B1491C #5F7078");

  private static final Palette LIGHT =
      new Palette(
          Color.web("#EDF1F0"), Color.web("#FBFCFB"), Color.web("#D3DBDA"), Color.web("#233037"),
          Color.web("#5C6C73"), Color.web("#A3B0B3"), Color.web("#C9511A"), Color.web("#1B74B8"),
          Color.web("#8A3B7E"));
  private static final Palette NIGHT =
      new Palette(
          Color.web("#182024"), Color.web("#1F292E"), Color.web("#35434A"), Color.web("#E6ECEB"),
          Color.web("#A1B0B5"), Color.web("#5F7078"), Color.web("#E06A35"), Color.web("#4C9FE0"),
          Color.web("#CB80BF"));

  final BooleanProperty dark = new SimpleBooleanProperty(false);

  Palette now() {
    return dark.get() ? NIGHT : LIGHT;
  }

  private Areas areas() {
    return dark.get() ? NIGHT_AREAS : LIGHT_AREAS;
  }

  Color look(Findings.Look look) {
    return areas().looks()[look.ordinal()];
  }

  /** For the attractor with this number, beginning with 0. */
  Color group(int number) {
    return areas().groups()[Math.min(number, Findings.GROUPS)];
  }

  /** From few (0) to many (1). */
  Color amount(double share) {
    Color few = dark.get() ? Color.web("#22384C") : Color.web("#E3ECF5");
    Color many = dark.get() ? Color.web("#A9D3FB") : Color.web("#0D3C6E");
    return few.interpolate(many, Math.clamp(share, 0, 1));
  }

  static void loadFonts() {
    for (String name : new String[] {"Regular", "Medium", "SemiBold"}) {
      Font.loadFont(Theme.class.getResourceAsStream("Barlow-" + name + ".ttf"), 13);
    }
  }

  static Font font(double size) {
    return Font.font("Barlow", size);
  }

  /** From blue (-1) over neutral (0) to orange (1). */
  Color signed(double value) {
    double v = Double.isNaN(value) ? 0 : Math.clamp(value, -1, 1);
    return now().line().interpolate(v < 0 ? now().negative() : now().positive(), Math.sqrt(Math.abs(v)));
  }

  String css() {
    Palette p = now();
    return "-ground:%s;-panel:%s;-line:%s;-ink:%s;-soft:%s;-faint:%s;-select:%s;"
        .formatted(web(p.ground), web(p.panel), web(p.line), web(p.ink), web(p.soft), web(p.faint), web(p.select));
  }

  private static String web(Color c) {
    return "#%02X%02X%02X"
        .formatted(Math.round(c.getRed() * 255), Math.round(c.getGreen() * 255), Math.round(c.getBlue() * 255));
  }
}
