package fileassociationmanager;

import java.awt.EventQueue;
import java.awt.Graphics;
import java.awt.Dimension;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JPanel;

public final class Main{
  final JFrame frame= new JFrame("File Association Manager");
  final Stage stage= new Stage(frame);
  final Model model= new Model();
  Expert expert;
  Main(){
    frame.setIconImages(IntStream.of(16, 20, 24, 32, 40, 48, 64, 128, 256).mapToObj(s -> Pic.of("fearless").at(s)).toList());
    frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
    frame.setMinimumSize(new Dimension(1000, 620));
    model.watchers.add(() -> { if (model.busy == 0){ expert.refresh(); } });
    build();
  }
  void build(){
    expert = new Expert(frame, stage, model);
    var title= Ui.label("File Association Manager", 21, true, Look.t.ink());
    var head= Flex.padded(Flex.row(14, Ui.painted(40, 40, (g, c) -> Pic.of("fearless").paint(g, c, 0, 0, 40)), Flex.grow(title), new Ui.Btn("", Pic.of("symbol/dark_mode"), Ui.Kind.ghost, () -> {
      Look.dark(!Look.dark);
      build();
    })), 14, 20, 8, 20);
    frame.setContentPane(back(Flex.col(4, head, Flex.grow(expert.view()))));
    if (!model.all.isEmpty()){ expert.refresh(); }
    frame.revalidate();
  }
  @SuppressWarnings("serial") private static JPanel back(JComponent inside){
    var res= new JPanel(new java.awt.BorderLayout()){
      @Override protected void paintComponent(Graphics graphics){
        var g= Look.smooth(graphics);
        Look.backdrop(g, getWidth(), getHeight());
        g.dispose();
      }
    };
    res.add(inside);
    return res;
  }
  private static void shocked(Throwable e){
    e.printStackTrace();
    var frame= (JFrame)java.awt.Frame.getFrames()[0];
    var stage= (Stage)frame.getGlassPane();
    var trace= Stream.concat(Stream.of(""+e), Stream.of(e.getStackTrace()).map(s -> "  "+s)).collect(Collectors.joining("\n"));
    var body= Flex.col(12, Ui.label("Something unexpected happened", 20, true, Look.t.ink()), Ui.words("This is a mistake of this program, not of you. This text helps the people who can correct it.", 14, Look.t.soft()), Flex.grow(Flex.sized(Ui.scroll(new Ui.Filling(Ui.code(trace))), 10, 10)), Flex.hug(new Ui.Btn("Close", null, Ui.Kind.primary, stage::close)));
    stage.open(Flex.padded(body, 22, 24, 20, 24), 720, 460, () -> {});
  }
  public static void main(String[] args){
    Thread.setDefaultUncaughtExceptionHandler((_, e) -> EventQueue.invokeLater(() -> shocked(e)));
    EventQueue.invokeLater(() -> {
      Look.dark(Desk.here.prefersDark());
      var m= new Main();
      var room= java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getMaximumWindowBounds();
      m.frame.setSize(Math.min(1400, room.width*24/25), Math.min(900, room.height*24/25));
      m.frame.setLocationRelativeTo(null);
      m.frame.setVisible(true);
      Desk.here.dressed(m.frame, Look.dark);
      m.model.refresh();
    });
  }
}
