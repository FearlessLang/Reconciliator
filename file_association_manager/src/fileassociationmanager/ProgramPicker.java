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

import javax.swing.JPanel;
import javax.swing.JTextArea;

final class ProgramPicker{
  private final Model model;
  private final List<String> types;
  private final String extension;
  private final Consumer<Opening> done;
  private final List<Opening> through;
  private final Listed<Program> good= new Listed<Program>(330, 68, true, false, this::cell).filled(300);
  private final Listed<Program> list= new Listed<Program>(330, 68, true, false, this::cell).filled(300);
  private final javax.swing.JLabel goodTitle= Ui.label("", 14, true, Look.t.soft());
  private final javax.swing.JLabel title= Ui.label("", 14, true, Look.t.soft());
  private final JPanel lists= Flex.col(6, goodTitle, good, title, list);
  private final Ui.Field search= new Ui.Field("", "Search the programs of this computer", Pic.of("symbol/search"), _ -> refresh());
  private final JTextArea note= Ui.words("", 13, Look.t.bad());
  final Runnable watcher= this::refresh;
  ProgramPicker(Model model, List<String> types, Consumer<Opening> done){
    this.model = model;
    this.types = types;
    extension = types.isEmpty() ? "" : types.getFirst();
    this.done = done;
    var seen= new HashSet<Path>();
    through = Stream.concat(model.byExtension.getOrDefault(extension, List.of()).stream().flatMap(a -> Model.opening(a).stream()), Before.openings(extension).stream()).filter(o -> o.through().isPresent() && Model.trouble(o).isEmpty() && seen.add(o.program())).toList();
    goodTitle.setText("Good for "+files());
    List.of(good, list).forEach(l -> l.onOpen(p -> done.accept(opening(p)), 1));
    search.addActionListener(_ -> Stream.of(good, list).flatMap(l -> l.items().stream()).limit(search.getText().isBlank() ? 0 : 1).forEach(p -> done.accept(opening(p))));
    note.setVisible(false);
    model.watchers.add(watcher);
    refresh();
  }
  private String files(){ return types.size() == 1 ? "."+extension+" files" : "these files"; }
  JPanel view(String count, Ui.Btn... more){
    var file= new Ui.Btn("Find it myself", Pic.of("document/folder_open"), Ui.Kind.soft, () -> Desk.here.chosenProgram().ifPresent(this::taken));
    var top= Flex.row(12, Flex.grow(search), file);
    Stream.of(more).forEach(top::add);
    return Flex.padded(Flex.col(14, Ui.label("Which program opens "+(types.size() == 1 ? "\""+Types.name(extension)+"\" (."+extension+")" : types.isEmpty() ? "these files" : "these "+types.size()+" types")+"?"+count, 20, true, Look.t.ink()), top, note, Flex.grow(Flex.sized(Ui.scroll(new Ui.Filling(lists)), 10, 10))), 22, 24, 20, 24);
  }
  private void taken(Path file){
    var program= Desk.here.pickable(file);
    var trouble= Desk.here.isProgram(program) ? Model.trouble(Opening.chosen(program)) : Optional.of("This file is not a program.");
    note.setText(trouble.orElse(""));
    note.setVisible(trouble.isPresent());
    note.getParent().revalidate();
    if (trouble.isEmpty()){ done.accept(Opening.chosen(program)); }
  }
  private Opening opening(Program p){ return through.stream().filter(o -> o.program().equals(p.path())).findFirst().orElseGet(() -> Opening.chosen(p.path())); }
  private void refresh(){
    var text= search.getText().strip().toLowerCase(Locale.ROOT);
    var store= through.stream().filter(o -> model.programs.stream().noneMatch(p -> p.path().equals(o.program()))).map(o -> new Program(o.program(), model.programName(o), Set.of(Program.Clue.store), Set.of(extension), 0));
    good.show(Stream.concat(store, Ranking.best(model.programs, types).stream()).filter(p -> isFound(p, text)).toList());
    list.show(Ranking.others(model.programs, types).stream().filter(p -> isFound(p, text)).toList());
    var none= good.items().isEmpty() && list.items().isEmpty();
    list.blank(model.programs.isEmpty() ? "symbol/hierarchy" : "symbol/search", model.programs.isEmpty() ? "Looking for your programs ...\nThis takes a few seconds." : "No program has this name\nThe button \"Find it myself\" opens your folders.");
    list.setPreferredSize(none ? new java.awt.Dimension(10, 260) : null);
    goodTitle.setVisible(!good.items().isEmpty());
    title.setText(text.isEmpty() && good.items().isEmpty() ? "No program here is known to open "+files() : "Other programs");
    title.setVisible(!list.items().isEmpty());
    lists.revalidate();
  }
  private static boolean isFound(Program p, String text){ return Stream.of(text.split("\\s+")).allMatch(w -> (p.name()+" "+p.path()).toLowerCase(Locale.ROOT).contains(w)); }
  private void cell(Graphics2D g, Program p, Listed.Cell c){
    Look.card(g, 4, 4, c.w() - 8, c.h() - 8, 12, c.hot() ? Look.mix(Look.t.raised(), Look.t.accent(), 0.18) : Look.t.raised(), 0);
    Pic.program(p.path()).paint(g, c.where(), 16, (c.h() - 36)/2, 36);
    Look.text(g, p.name(), Look.font(13.5, true), Look.t.ink(), 64, 30, c.w() - 78);
    var isNow= Optional.ofNullable(model.openings.get(extension)).filter(o -> o.program().equals(p.path())).isPresent();
    var twins= model.programs.stream().filter(q -> q.name().equals(p.name())).count() > 1;
    Look.text(g, isNow ? "Opens these files now" : twins && !p.clues().contains(Program.Clue.store) ? ""+p.path().getParent() : Ranking.reason(p, types), Look.font(12, isNow), isNow ? Look.t.accent() : Ranking.fit(p, types) > 0 ? Look.t.good() : Look.t.soft(), 64, 48, c.w() - 78);
  }
}
