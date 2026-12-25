package fileassociationmanager;

import java.awt.EventQueue;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import javax.swing.JPanel;

import fileassociations.Objective;

final class Dialogs{
  private static java.nio.file.Path shown(Objective o){
    var program= o.program().javaPath();
    return java.util.Optional.of(program).equals(Opening.opener()) ? Opening.remembered(o.extension().name()).map(Opening::program).orElse(program) : program;
  }
  static JPanel warning(String title, String text, String yes, Runnable go, Runnable cancel){
    var icon= Ui.painted(64, 64, (g, c) -> Pic.of("symbol/warning").paint(g, c, 0, 0, 60));
    var words= Flex.grow(Flex.col(10, Ui.label(title, 19, true, Look.t.ink()), Ui.words(text, 14, Look.t.soft())));
    var buttons= Flex.row(10, Flex.grow(Ui.space(1, 1)), new Ui.Btn("Cancel", null, Ui.Kind.soft, cancel), new Ui.Btn(yes, null, Ui.Kind.danger, go));
    return Flex.padded(Flex.col(14, Flex.grow(Flex.row(18, icon, Flex.tall(words))), buttons), 24, 24, 20, 24);
  }
  static JPanel told(String title, String text, Runnable close){
    var icon= Ui.painted(64, 64, (g, c) -> Pic.of("symbol/face_sad").paint(g, c, 0, 0, 60));
    var words= Flex.grow(Flex.col(10, Ui.label(title, 19, true, Look.t.ink()), Ui.words(text, 14, Look.t.soft())));
    return Flex.padded(Flex.col(14, Flex.grow(Flex.row(18, icon, Flex.tall(words))), Flex.row(10, Flex.grow(Ui.space(1, 1)), new Ui.Btn("Close", null, Ui.Kind.primary, close))), 24, 24, 20, 24);
  }
  static boolean asked(Stage stage, Model model, List<Objective> objectives){
    var answer= new CompletableFuture<Boolean>();
    EventQueue.invokeLater(() -> {
      var list= Flex.col(8);
      objectives.forEach(o -> list.add(Ui.painted(10, 56, (g, c) -> {
        Pic.type(o.extension().name()).paint(g, c, 6, 8, 40);
        Pic.of("symbol/forward").paint(g, c, 56, 18, 20);
        Pic.file(o.picture().javaPath()).paint(g, c, 86, 8, 40);
        Look.text(g, "."+o.extension(), Look.font(14, true), Look.t.ink(), 140, 26, c.getWidth() - 146);
        Look.text(g, "opens with "+model.programName(shown(o)), Look.font(12.5, false), Look.t.soft(), 140, 44, c.getWidth() - 146);
      })));
      var buttons= Flex.row(10, Flex.grow(Ui.space(1, 1)), new Ui.Btn("No", null, Ui.Kind.soft, stage::close), new Ui.Btn("Yes, change", Pic.of("symbol/ok"), Ui.Kind.primary, () -> {
        answer.complete(true);
        stage.close();
      }));
      var body= Flex.col(14, Ui.label("Change how these files look and open?", 19, true, Look.t.ink()), Flex.grow(Flex.sized(Ui.scroll(new Ui.Filling(list)), 10, 10)), buttons);
      stage.open(Flex.padded(body, 24, 24, 20, 24), 520, Math.min(560, 170 + 64*objectives.size()), () -> answer.complete(false));
    });
    return answer.join();
  }
}
