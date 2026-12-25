package fileassociationmanager;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.EventQueue;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.Timer;

import fileassociations.IconAssociation;

final class Confirm{
  private final Stage stage;
  private final Model model;
  private final List<IconAssociation> all;
  private final boolean made;
  private final Consumer<List<String>> after;
  private final List<String> done= new ArrayList<>();
  private final Timer timer= new Timer(700, _ -> look());
  private int at;
  private boolean goesOn;
  static void open(Stage stage, Model model, List<IconAssociation> all, boolean made, Consumer<List<String>> after){ if (!all.isEmpty()){ new Confirm(stage, model, all, made, after).show(); } }
  private Confirm(Stage stage, Model model, List<IconAssociation> all, boolean made, Consumer<List<String>> after){
    this.stage = stage;
    this.model = model;
    this.all = all;
    this.made = made;
    this.after = after;
  }
  private void show(){
    stage.open(view(all.get(at)), 560, 470, this::closed);
    timer.start();
  }
  private void closed(){
    timer.stop();
    at += 1;
    if (goesOn && at < all.size()){
      goesOn = false;
      show();
      return;
    }
    model.run("associations()", _ -> {}, _ -> after.accept(done));
  }
  private void next(){
    goesOn = true;
    stage.close();
  }
  private void look(){
    var asked= at;
    Pic.painters.execute(() -> {
      if (!Desk.here.isSettled(all.get(asked).extension().name(), all.get(asked).familyId())){ return; }
      EventQueue.invokeLater(() -> {
        if (asked != at || !timer.isRunning()){ return; }
        done.add(all.get(at).extension().name());
        next();
      });
    });
  }
  private JPanel view(IconAssociation a){
    var extension= a.extension().name();
    var program= a.program().orElseThrow().javaPath();
    var count= all.size() == 1 ? "" : "  ("+(at + 1)+" of "+all.size()+")";
    var buttons= Flex.row(10, new Ui.Btn("Not now", null, Ui.Kind.ghost, stage::close), Flex.grow(Ui.space(1, 1)));
    if (at + 1 < all.size()){ buttons.add(new Ui.Btn("Skip ."+extension, null, Ui.Kind.soft, this::next)); }
    buttons.add(new Ui.Btn("Open the window of Windows", null, Ui.Kind.primary, () -> Pic.painters.execute(() -> Desk.here.openAsked(model.files.containsKey(extension) ? model.files.get(extension).example() : Desk.here.example(extension)))));
    var icon= made ? new Pic(s -> Desk.here.iconOf(a, s)) : Pic.program(program);
    var name= made ? program.getFileName()+"" : model.programName(program);
    var text= Ui.words((made ? "Windows guards this type of file: only you can change it, in a window of Windows." : "Windows forgot which program opens these files. Only you can tell it again, in a window of Windows.")+" That window opens one of your files. Do there what you see here:", 14, Look.t.soft());
    return Flex.padded(Flex.col(14, Ui.label("Windows wants your OK for ."+extension+count, 20, true, Look.t.ink()), text, Flex.grow(Ui.painted(10, 10, (g, c) -> shown(g, c, extension, icon, name))), buttons), 22, 24, 20, 24);
  }
  private void shown(Graphics2D g, JComponent c, String extension, Pic icon, String name){
    var w= c.getWidth() - 60.0;
    var h= c.getHeight() - 12.0;
    var eleven= System.getProperty("os.name").equals("Windows 11");
    Look.card(g, 44, 4, w, h, 12, Look.t.raised(), 6);
    Look.text(g, eleven ? "Select an app to open this ."+extension+" file" : "How do you want to open this file?", Look.font(15, true), Look.t.ink(), 64, 34, w - 40);
    g.setColor(Look.a(Look.t.accent(), 40));
    g.fill(Look.round(58, 96, w - 28, 54, 8));
    icon.paint(g, c, 72, 105, 36);
    Look.text(g, name, Look.font(14, false), Look.t.ink(), 122, 128, w - 100);
    g.setColor(Look.a(Look.t.ink(), 22));
    for (var y= 54; y < h - (eleven ? 86 : 118); y += y == 54 ? 108 : 44){
      g.fill(Look.round(72, y, 32, 32, 8));
      g.fill(Look.round(122, y + 11, 90 + y % 50, 10, 5));
    }
    number(g, "1", 20, 123);
    g.setColor(Look.t.accent());
    if (!eleven){
      g.fill(Look.round(64, h - 76, 18, 18, 4));
      g.fill(Look.round(w - 56, h - 44, 86, 32, 6));
      g.setColor(Color.white);
      g.setStroke(new BasicStroke(2));
      g.draw(new java.awt.geom.Line2D.Double(68, h - 67, 72, h - 63));
      g.draw(new java.awt.geom.Line2D.Double(72, h - 63, 78, h - 71));
      Look.centered(g, "OK", Look.font(14, false), Color.white, w - 56, h - 23, 86);
      Look.text(g, "Always use this app to open ."+extension+" files", Look.font(14, false), Look.t.ink(), 92, h - 62, w - 70);
      number(g, "2", 20, h - 67);
      number(g, "3", 20, h - 28);
      return;
    }
    g.fill(Look.round(64, h - 44, w/2 - 28, 32, 6));
    Look.centered(g, "Always", Look.font(14, false), Color.white, 64, h - 23, w/2 - 28);
    Look.outline(g, 44 + w/2, h - 44, w/2 - 20, 32, 6, Look.t.line(), 1);
    Look.centered(g, "Just once", Look.font(14, false), Look.t.faint(), 44 + w/2, h - 23, w/2 - 20);
    number(g, "2", 20, h - 28);
  }
  private static void number(Graphics2D g, String text, double x, double y){
    g.setColor(Look.t.warm());
    g.fill(new java.awt.geom.Ellipse2D.Double(x - 15, y - 15, 30, 30));
    Look.centered(g, text, Look.font(16, true), Look.onWarm, x - 15, y + 6, 30);
  }
}
