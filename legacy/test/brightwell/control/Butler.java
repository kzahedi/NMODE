package brightwell.control;

import brightwell.analyser.Tool;
import brightwell.gui.drawingplane.DrawingPlane;
import java.awt.Component;
import java.util.ArrayList;
import java.util.List;

/** Takes the place of the old main window in the tests, see {@link DrawingPlane}. */
public class Butler extends Component {
  private static final long serialVersionUID = 1;

  public final transient List<DrawingPlane> windows = new ArrayList<>();
  public int stopAfter = Integer.MAX_VALUE;

  public void addWindow(DrawingPlane window) {
    window.stopAfter = stopAfter;
    windows.add(window);
  }

  public void finished(Tool tool) {}

  public void closed(DrawingPlane window) {}
}
