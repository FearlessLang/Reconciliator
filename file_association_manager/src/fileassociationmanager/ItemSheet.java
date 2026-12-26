package fileassociationmanager;

import java.util.List;
import java.util.function.Consumer;

import javax.swing.JComponent;

final class ItemSheet{
  private final Stage stage;
  private final Model model;
  private final boolean full;
  private final Consumer<Draft.Item> done;
  private final javax.swing.JTextArea wrong= Ui.words(" ", 13, Look.t.bad());
  private Draft.Item item;
  private final JComponent program= Ui.painted(10, 44, (g, c) -> {
    item.opening().ifPresent(o -> Pic.program(o.program()).paint(g, c, 0, 4, 36));
    Look.text(g, item.opening().map(model()::programName).orElse("No program yet"), Look.font(14, true), Look.t.ink(), 48, 19, c.getWidth() - 50);
    Look.middle(g, item.opening().map(o -> ""+o.program()).orElse("The program that opens these files"), Look.font(12, false), Look.t.soft(), 48, 37, c.getWidth() - 50);
  });
  private final JComponent picture= Ui.painted(10, 44, (g, c) -> {
    item.picture().ifPresent(p -> Pic.file(p).paint(g, c, 0, 2, 40));
    Look.text(g, item.picture().map(p -> p.getFileName().toString()).orElse("No picture yet"), Look.font(14, true), Look.t.ink(), 48, 19, c.getWidth() - 50);
    Look.middle(g, item.picture().map(p -> ""+p).orElse("The picture of these files"), Look.font(12, false), Look.t.soft(), 48, 37, c.getWidth() - 50);
  });
  private Model model(){ return model; }
  static void open(Stage stage, Model model, Draft draft, Draft.Item item, boolean isNew, Consumer<Draft.Item> done, Runnable removed){ new ItemSheet(stage, model, draft.verb() == Draft.Verb.set, item, done).show(draft, isNew, removed); }
  private ItemSheet(Stage stage, Model model, boolean full, Draft.Item item, Consumer<Draft.Item> done){
    this.stage = stage;
    this.model = model;
    this.full = full;
    this.item = item;
    this.done = done;
  }
  private void show(Draft draft, boolean isNew, Runnable removed){
    var field= new Ui.Field(item.extension(), "for example mynote", null, t -> {
      item = item.named(Names.typed(t));
      said();
    });
    said();
    field.addActionListener(_ -> end());
    var body= Flex.col(14, Ui.label(isNew ? "Add an extension to this call" : "Change ."+item.extension()+" in this call", 20, true, Look.t.ink()),
      Flex.col(6, Flex.row(8, Ui.label("Extension", 13, false, Look.t.soft()), Ui.label(".", 18, true, Look.t.ink()), Flex.grow(field)), wrong));
    if (full){
      body.add(Flex.row(10, Flex.grow(program), new Ui.Btn("Choose a program", null, Ui.Kind.soft, this::programs)));
      body.add(Flex.row(10, Flex.grow(picture), new Ui.Btn("Choose a picture", null, Ui.Kind.soft, this::pictures)));
      body.add(new Ui.Switch("Ask the person before this change", item.asked(), on -> item = item.asked(on)));
    }
    var buttons= Flex.row(10);
    if (!isNew){
      buttons.add(new Ui.Btn("Remove from this call", null, Ui.Kind.soft, () -> {
        stage.close();
        removed.run();
      }));
    }
    buttons.add(Flex.grow(Flex.row(0)));
    buttons.add(new Ui.Btn("Cancel", null, Ui.Kind.ghost, stage::close));
    buttons.add(new Ui.Btn(isNew ? "Add" : "OK", null, Ui.Kind.primary, this::end));
    body.add(buttons);
    stage.open(Flex.padded(body, 24, 24, 20, 24), 600, 0, () -> {});
  }
  private void said(){ wrong.setText(item.extension().isEmpty() ? " " : Names.extension(model, item.extension()).orElse(full && Types.isReserved(item.extension()) ? "."+item.extension()+" is reserved: this call throws your exception for ReservedExtension." : " ")); }
  private void end(){
    var trouble= Names.extension(model, item.extension());
    wrong.setText(trouble.orElse(" "));
    if (trouble.isPresent()){ return; }
    if (full && item.picture().isEmpty()){ item = item.pictured(Demo.exported(Picture.suggested(item.extension(), 1).getFirst())); }
    stage.close();
    done.accept(item);
  }
  private void programs(){
    var picker= new ProgramPicker(model, item.extension().isEmpty() ? List.of() : List.of(item.extension()), o -> {
      item = item.opened(o);
      stage.close();
    });
    stage.open(picker.view("", new Ui.Btn("Cancel", null, Ui.Kind.ghost, stage::close)), 760, 620, () -> {
      model.watchers.remove(picker.watcher);
      program.repaint();
    });
  }
  private void pictures(){
    stage.open(new IconPicker(item.extension(), p -> {
      item = item.pictured(Demo.usable(p));
      stage.close();
    }).view(stage::close), 760, 620, picture::repaint);
  }
}
