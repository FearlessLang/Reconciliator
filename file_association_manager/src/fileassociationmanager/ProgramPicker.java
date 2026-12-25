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
  private final Listed<Program> list= new Listed<>(330, 68, true, false, this::cell);
  private final Ui.Field search= new Ui.Field("", "Search the programs of this computer", Pic.of("symbol/search"), _ -> refresh());
  private final JTextArea note= Ui.words("", 13, Look.t.bad());
  ProgramPicker(JFrame frame, Model model, String extension, Consumer<Opening> done){
    this.frame = frame;
    this.model = model;
    this.extension = extension;
    this.done = done;
    var seen= new HashSet<Path>();
    through = model.byExtension.getOrDefault(extension, List.of()).stream().flatMap(a -> Model.opening(a).stream()).filter(o -> o.through().isPresent() && Model.trouble(o).isEmpty() && seen.add(o.program())).toList();
    list.onOpen(p -> done.accept(opening(p)), 1);
    note.setVisible(false);
    refresh();
  }
  JPanel view(Runnable cancel){
    var file= new Ui.Btn("Find it myself", Pic.of("document/folder_open"), Ui.Kind.soft, () -> Desk.here.chosenProgram(frame).ifPresent(this::taken));
    var top= Flex.row(12, Flex.grow(search), file, new Ui.Btn("Cancel", null, Ui.Kind.ghost, cancel));
    return Flex.padded(Flex.col(14, Ui.label("Which program opens "+(extension.isEmpty() ? "these files" : "."+extension+" files")+"?", 20, true, Look.t.ink()), top, note, Flex.grow(Flex.sized(Ui.scroll(list), 10, 10))), 22, 24, 20, 24);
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
    var all= Stream.of(through.stream().map(o -> new Program(o.program(), model.programName(o.program()), Set.of(Program.Clue.store), Set.of(extension), 0)), Ranking.best(model.programs, extension).stream(), Ranking.others(model.programs, extension).stream()).flatMap(s -> s).toList();
    list.show(all.stream().filter(p -> List.of(text.split("\\s+")).stream().allMatch(w -> (p.name()+" "+p.path()).toLowerCase(Locale.ROOT).contains(w))).toList());
  }
  private void cell(Graphics2D g, Program p, Listed.Cell c){
    Look.card(g, 4, 4, c.w() - 8, c.h() - 8, 12, c.hot() ? Look.mix(Look.t.card(), Look.t.accent(), 0.10) : Look.t.raised(), 0);
    Pic.program(p.path()).paint(g, c.where(), 16, (c.h() - 36)/2, 36);
    Look.text(g, p.name(), Look.font(13.5, true), Look.t.ink(), 64, 30, c.w() - 78);
    var good= Ranking.fit(p, extension) > 0;
    Look.text(g, Ranking.reason(p, extension), Look.font(11.5, false), good ? Look.t.good() : Look.t.soft(), 64, 48, c.w() - 78);
  }
}
