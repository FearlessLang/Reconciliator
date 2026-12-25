package fileassociationmanager;

import java.awt.Graphics2D;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;

import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JTextArea;

final class ProgramPicker{
  private final JFrame frame;
  private final Model model;
  private final String extension;
  private final Consumer<Opening> done;
  private final List<Opening> through;
  private final Listed<Program> good= new Listed<Program>(330, 68, true, false, this::cell).filled(300);
  private final Listed<Program> list= new Listed<Program>(330, 68, true, false, this::cell).filled(300);
  private final javax.swing.JLabel goodTitle= Ui.label("", 14, true, Look.t.soft());
  private final javax.swing.JLabel title= Ui.label("Other programs", 14, true, Look.t.soft());
  private final JPanel lists= Flex.col(6, goodTitle, good, title, list);
  private final Ui.Field search= new Ui.Field("", "Search the programs of this computer", Pic.of("symbol/search"), _ -> refresh());
  private final JTextArea note= Ui.words("", 13, Look.t.bad());
  ProgramPicker(JFrame frame, Model model, String extension, Consumer<Opening> done){
    this.frame = frame;
    this.model = model;
    this.extension = extension;
    this.done = done;
    var seen= new HashSet<Path>();
    through = model.byExtension.getOrDefault(extension, List.of()).stream().flatMap(a -> Model.opening(a).stream()).filter(o -> o.through().isPresent() && Model.trouble(o).isEmpty() && seen.add(o.program())).toList();
    goodTitle.setText(extension.isEmpty() ? "Good for these files" : "Good for ."+extension);
    good.onOpen(p -> done.accept(opening(p)), 1);
    list.onOpen(p -> done.accept(opening(p)), 1);
    note.setVisible(false);
    refresh();
  }
  JPanel view(Runnable cancel){
    var file= new Ui.Btn("Find it myself", Pic.of("document/folder_open"), Ui.Kind.soft, () -> Desk.here.chosenProgram(frame).ifPresent(this::taken));
    var top= Flex.row(12, Flex.grow(search), file, new Ui.Btn("Cancel", null, Ui.Kind.ghost, cancel));
    return Flex.padded(Flex.col(14, Ui.label("Which program opens "+(extension.isEmpty() ? "these files" : "."+extension+" files")+"?", 20, true, Look.t.ink()), top, note, Flex.grow(Flex.sized(Ui.scroll(new Ui.Filling(lists)), 10, 10))), 22, 24, 20, 24);
  }
  private void taken(Path file){
    var program= Desk.here.pickable(file);
    var trouble= Desk.here.isProgram(program) ? Desk.here.trouble(program) : Optional.of("This file is not a program.");
    note.setText(trouble.orElse(""));
    note.setVisible(trouble.isPresent());
    note.getParent().revalidate();
    if (trouble.isEmpty()){ done.accept(new Opening(program, Optional.empty())); }
  }
  private Opening opening(Program p){ return through.stream().filter(o -> o.program().equals(p.path())).findFirst().orElseGet(() -> new Opening(p.path(), Optional.empty())); }
  private void refresh(){
    var text= search.getText().strip().toLowerCase(Locale.ROOT);
    var store= through.stream().map(o -> new Program(o.program(), model.programName(o.program()), Set.of(Program.Clue.store), Set.of(extension), 0));
    good.show(Stream.concat(store, Ranking.best(model.programs, extension).stream()).filter(p -> isFound(p, text)).toList());
    list.show(Ranking.others(model.programs, extension).stream().filter(p -> isFound(p, text)).toList());
    goodTitle.setVisible(!good.items().isEmpty());
    title.setVisible(!list.items().isEmpty());
    lists.revalidate();
  }
  private static boolean isFound(Program p, String text){ return Stream.of(text.split("\\s+")).allMatch(w -> (p.name()+" "+p.path()).toLowerCase(Locale.ROOT).contains(w)); }
  private void cell(Graphics2D g, Program p, Listed.Cell c){
    Look.card(g, 4, 4, c.w() - 8, c.h() - 8, 12, c.hot() ? Look.mix(Look.t.card(), Look.t.accent(), 0.10) : Look.t.raised(), 0);
    Pic.program(p.path()).paint(g, c.where(), 16, (c.h() - 36)/2, 36);
    Look.text(g, p.name(), Look.font(13.5, true), Look.t.ink(), 64, 30, c.w() - 78);
    var isNow= Optional.ofNullable(model.openings.get(extension)).filter(o -> o.program().equals(p.path())).isPresent();
    Look.text(g, isNow ? "Opens these files now" : Ranking.reason(p, extension), Look.font(12, isNow), isNow ? Look.t.accent() : Ranking.fit(p, extension) > 0 ? Look.t.good() : Look.t.soft(), 64, 48, c.w() - 78);
  }
}
