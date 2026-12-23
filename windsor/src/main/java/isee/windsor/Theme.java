package isee.windsor;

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
