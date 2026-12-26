package fileassociationmanager;

import java.awt.EventQueue;
import java.awt.Graphics2D;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import javax.swing.JComponent;
import javax.swing.JPanel;

import fileassociations.Objective;

final class Dialogs{
  static JPanel told(String picture, String title, String text, Ui.Btn... buttons){
    var icon= Ui.painted(64, 64, (g, c) -> Pic.of(picture).paint(g, c, 0, 0, 60));
    var words= Flex.grow(Flex.col(10, Ui.label(title, 19, true, Look.t.ink()), Ui.words(text, 14, Look.t.soft())));
    var row= Flex.row(10, Flex.grow(Flex.row(0)));
    java.util.stream.Stream.of(buttons).forEach(row::add);
    return Flex.padded(Flex.col(14, Flex.grow(Flex.row(18, icon, Flex.tall(words))), row), 24, 24, 20, 24);
  }
  private static void asked(Graphics2D g, JComponent c, Model model, Objective o){
    var extension= o.extension().name();
    var program= model.asking.items().stream().filter(i -> i.extension().equals(extension)).flatMap(i -> i.opening().stream()).findFirst().orElseThrow();
    var before= java.util.Optional.ofNullable(model.byExtension.get(extension)).flatMap(l -> l.getFirst().opening());
    var same= before.equals(java.util.Optional.of(program));
    Pic.type(extension).paint(g, c, 6, 8, 40);
    Pic.of("symbol/forward").paint(g, c, 56, 18, 20);
    Pic.file(o.picture().javaPath()).paint(g, c, 86, 8, 40);
    Look.text(g, "."+extension, Look.font(14, true), Look.t.ink(), 140, 26, c.getWidth() - 146);
    Look.text(g, same ? "still opens with "+model.programName(program) : "opens with "+model.programName(program)+" (now: "+before.map(model::programName).orElse("no program")+")", Look.font(12.5, !same), same ? Look.t.soft() : Look.t.warmText(), 140, 44, c.getWidth() - 146);
  }
  static boolean asked(Stage stage, Model model, List<Objective> objectives){
    var answer= new CompletableFuture<Boolean>();
    EventQueue.invokeLater(() -> {
      var list= Flex.col(8);
      objectives.forEach(o -> list.add(Ui.painted(10, 56, (g, c) -> asked(g, c, model, o))));
      var buttons= Flex.row(10, Flex.grow(Flex.row(0)), new Ui.Btn("No", null, Ui.Kind.soft, stage::close), new Ui.Btn("Yes, change", null, Ui.Kind.primary, () -> {
        answer.complete(true);
        stage.close();
      }));
      var asksToo= objectives.stream().anyMatch(o -> Desk.here.asksToo(o.extension().name()));
      var title= Flex.col(6, Ui.label("Change how these files look and open?", 19, true, Look.t.ink()), Ui.words("The library asks this question through your own function. This window is that function."+(asksToo ? "\nAfter it, Windows can ask you too, in its own window. There, select the line with your new picture, then press \"Always\"." : ""), 13, Look.t.soft()));
      var body= Flex.col(14, title, Flex.grow(Flex.sized(Ui.scroll(new Ui.Filling(list)), 10, 10)), buttons);
      stage.open(Flex.padded(body, 24, 24, 20, 24), 580, Math.min(560, (asksToo ? 230 : 180) + 64*objectives.size()), () -> answer.complete(false));
    });
    return answer.join();
  }
}
