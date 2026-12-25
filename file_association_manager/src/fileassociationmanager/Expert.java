package fileassociationmanager;

import java.awt.EventQueue;
import java.awt.Graphics2D;
import java.nio.file.Path;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;

import fileassociations.Extension;
import fileassociations.FamilyId;
import fileassociations.FileAssociations;
import fileassociations.IconAssociation;
import fileassociations.Objective;

final class Expert{
  private record Family(Optional<FamilyId> id, int count, Optional<Path> program){}
  private record Filter(String name, Predicate<IconAssociation> kept){}
  static final class Draft{
    String extension= "";
    Optional<Opening> opening= Optional.empty();
    Optional<Path> picture= Optional.empty();
    boolean asked= true;
    Change change(){ return new Change(extension, opening, picture, Dress.plain); }
  }
  static final class State{
    final List<Draft> drafts= new ArrayList<>(List.of(new Draft()));
    String familyId= Library.mine.name();
    Verb verb= Verb.set;
    String others= "";
    String text= "";
    int filter;
    List<Family> family= List.of();
    List<IconAssociation> rows= List.of();
    Runnable rebuild= () -> {};
  }
  enum Verb{
    set("Set", "Give extensions a program and a picture"),
    release("Release", "Give back some extensions of one FamilyId"),
    eradicate("Eradicate", "Remove everything of one FamilyId"),
    extensions("Extensions", "All extensions of this computer");
    final String title;
    final String tip;
    Verb(String title, String tip){
      this.title = title;
      this.tip = tip;
    }
  }
  private final JFrame frame;
  private final Stage stage;
  private final Model model;
  private final Listed<Family> families= new Listed<Family>(0, 46, false, false, this::family).keyed(Family::id);
  private final Listed<IconAssociation> table= new Listed<IconAssociation>(0, 54, false, true, this::row).keyed(a -> List.of(a.extension(), a.familyId(), a.program()));
  private final Listed<Model.Call> calls= new Listed<>(0, 34, false, false, this::call);
  private final Ui.Field search= new Ui.Field("", "Search by extension, program, FamilyId or icon", Pic.of("symbol/search"), _ -> filter());
  private final List<Filter> filters= List.of(
    new Filter("All", _ -> true),
    new Filter("In use", this::isFirst),
    new Filter("No program", a -> a.program().isEmpty()),
    new Filter("Mine", a -> a.familyId().equals(Library.mine)));
  private final JPanel chips= Flex.row(2);
  private final JComponent titles= Ui.painted(10, 16, this::titles);
  private final JPanel command= Flex.col(12);
  private final JPanel inspector= Flex.col(5);
  private final State state;
  private final Ui.Field familyId;
  private final JTextArea code= Ui.code("");
  private final JScrollPane room= Ui.scroll(null);
  private final Ui.Field others;
  private final javax.swing.JLabel trouble= Ui.label(" ", 12.5, false, Look.t.soft());
  private Ui.Btn run;
  Expert(JFrame frame, Stage stage, Model model, State state){
    this.state = state;
    familyId = new Ui.Field(state.familyId, "FamilyId", Pic.of("symbol/user_group"), t -> {
      state.familyId = t;
      preview();
    });
    others = new Ui.Field(state.others, "extensions, such as csv, txt", null, t -> {
      state.others = t;
      preview();
    });
    state.rebuild = this::rebuild;
    table.blank("symbol/search", "No association fits\nAnother search, filter or FamilyId shows more.");
    calls.blank("symbol/history", "No calls yet\nEach change you make is listed here.");
    this.frame = frame;
    this.stage = stage;
    this.model = model;
    families.onChoice(l -> {
      var old= only();
      state.family = l;
      if (!old.equals(only())){ only().ifPresent(f -> familyId.setText(f.name())); }
      filter();
    });
    table.onChoice(l -> {
      state.rows = l;
      inspect(l);
      if (state.verb != Verb.set){ rebuild(); }
    });
    table.onOpen(this::taken, 2);
    calls.onOpen(this::shown, 1);
    search.setText(state.text);
  }
  private Optional<FamilyId> only(){ return state.family.stream().flatMap(f -> f.id().stream()).findFirst(); }
  private boolean isSlim(){ return frame.getWidth() < 1150; }
  JPanel view(){
    var left= Flex.padded(Flex.col(8, Ui.label("FamilyIds", 15, true, Look.t.ink()), Flex.grow(Flex.sized(Ui.scroll(families), 10, 10))), 16, 14, 12, 8);
    var head= Flex.row(10, Flex.grow(search), new Ui.Btn("Read again", Pic.of("symbol/refresh"), Ui.Kind.soft, model::refresh));
    chips();
    var middle= Flex.padded(Flex.col(8, head, chips, titles, Flex.grow(Flex.sized(Ui.scroll(table), 10, 10))), 16, 16, 12, 8);
    var journal= Flex.padded(Flex.col(6, Ui.label("Calls of this window", 13, true, Look.t.soft()), Flex.grow(Flex.sized(Ui.scroll(calls), 10, 10))), 12, 16, 8, 8);
    var bottom= Flex.row(0, Flex.tall(Flex.grow(Flex.sized(Ui.card(16, 6, Flex.padded(Flex.col(0, Flex.grow(Flex.sized(Ui.scroll(new Ui.Filling(inspector)), 10, 10))), 12, 16, 8, 8)), 10, 10))), Flex.tall(Flex.grow(Flex.sized(Ui.card(16, 6, journal), 10, 10))));
    inspect(List.of());
    var right= Flex.padded(command, 16, 16, 14, 16);
    var centre= Flex.tall(Flex.grow(Flex.col(4, Flex.grow(Ui.card(16, 6, middle)), Flex.sized(bottom, 10, frame.getHeight() < 620 ? 132 : 190))));
    rebuild();
    return Flex.padded(Flex.row(4, Flex.tall(Flex.sized(Ui.card(16, 6, left), isSlim() ? 200 : 240, 10)), centre, Flex.tall(Flex.sized(Ui.card(16, 6, right), isSlim() ? 340 : 392, 10))), 0, 12, 12, 12);
  }
  void refresh(){
    if (model.busy > 0 && !families.items().isEmpty()){ preview(); return; }
    var by= model.all.stream().collect(Collectors.groupingBy(IconAssociation::familyId, LinkedHashMap::new, Collectors.toList()));
    var list= by.entrySet().stream().map(e -> new Family(Optional.of(e.getKey()), e.getValue().size(), e.getValue().stream().flatMap(a -> a.program().stream()).map(p -> p.javaPath()).findFirst())).sorted(Comparator.comparing((Family f) -> !f.id().equals(Optional.of(Library.mine))).thenComparing(f -> -f.count())).toList();
    families.show(Stream.concat(Stream.of(new Family(Optional.empty(), model.all.size(), Optional.empty())), list.stream()).toList());
    if (families.isSelectionEmpty()){ families.choose(state.family); }
    calls.show(model.journal);
    filter();
    if (table.isSelectionEmpty()){ table.choose(state.rows); }
    if (state.verb == Verb.set){ preview(); }
    else{ rebuild(); }
  }
  private boolean isFirst(IconAssociation a){ return model.byExtension.get(a.extension().name()).getFirst() == a; }
  private void titles(Graphics2D g, JComponent c){
    var w= table.getWidth();
    var f= Look.font(12, true);
    Look.text(g, "Extension  "+table.items().size(), f, Look.t.faint(), 60, 12, second(w) - 66);
    Look.text(g, "Program", f, Look.t.faint(), second(w) + 32, 12, 200);
    if (isWide(w)){ Look.text(g, "FamilyId and icon", f, Look.t.faint(), w*0.64, 12, w*0.36); }
  }
  private void filter(){
    state.text = search.getText();
    var only= only();
    var words= List.of(search.getText().toLowerCase(Locale.ROOT).strip().split("\\s+"));
    var res= model.all.stream().filter(filters.get(state.filter).kept()).filter(a -> only.isEmpty() || only.get().equals(a.familyId())).filter(a -> words.stream().allMatch(w -> matches(a, w))).toList();
    table.show(res);
    titles.repaint();
  }
  private boolean matches(IconAssociation a, String word){
    if (word.startsWith(".")){ return ("."+a.extension()).startsWith(word); }
    var program= a.program().map(p -> model.programName(p.javaPath())+" "+p.javaPath()).orElse("none");
    return (a.extension()+" "+a.familyId()+" "+a.owner()+" "+a.icon()+" "+program+" "+Types.kind(a.extension().name()).name()).toLowerCase(Locale.ROOT).contains(word);
  }
  private void inspect(List<IconAssociation> chosen){
    inspector.removeAll();
    if (chosen.size() != 1){
      inspector.add(Ui.label(chosen.isEmpty() ? "No association is selected" : chosen.size()+" associations are selected", 13, true, Look.t.soft()));
      inspector.add(Ui.words("Select a row to see all of it here. A double click takes it to Set.", 13, Look.t.soft()));
    }
    else{
      var a= chosen.getFirst();
      var name= a.extension().name();
      var icon= Ui.painted(52, 48, (g, c) -> Pic.type(name).paint(g, c, 0, 0, 48));
      var use= new Ui.Btn(isSlim() ? "Use" : "Use in Set", null, Ui.Kind.soft, () -> taken(a));
      inspector.add(Flex.row(10, icon, Flex.grow(Flex.col(2, Ui.label("."+name, 16, true, Look.t.ink()), Ui.label(Types.name(name), 12.5, false, Look.t.soft()))), use));
      detail("program", a.program().map(p -> ""+p.javaPath()).orElse("none"));
      detail("FamilyId", a.familyId().name());
      detail("owner", ""+a.owner());
      detail("icon", ""+a.icon());
    }
    inspector.revalidate();
    inspector.repaint();
  }
  private void detail(String name, String text){
    var value= Ui.code(text);
    value.setWrapStyleWord(false);
    if (isSlim()){ inspector.add(Flex.col(0, Ui.label(name, 12, false, Look.t.faint()), value)); return; }
    inspector.add(Flex.row(8, Flex.tall(Flex.col(0, Flex.sized(Ui.label(name, 12, false, Look.t.faint()), 58, 16))), Flex.grow(value)));
  }
  private void chips(){ Focus.kept(chips, this::newChips); }
  private void newChips(){
    chips.removeAll();
    IntStream.range(0, filters.size()).forEach(i -> chips.add(new Ui.Btn(filters.get(i).name(), null, i == state.filter ? Ui.Kind.chosen : Ui.Kind.ghost, () -> {
      state.filter = i;
      chips();
      filter();
    })));
    chips.revalidate();
    chips.repaint();
  }
  private void family(Graphics2D g, Family f, Listed.Cell c){
    marked(g, c);
    f.program().ifPresentOrElse(p -> Pic.program(p).paint(g, c.where(), 10, 11, 24), () -> Pic.of(f.id().isEmpty() ? "symbol/globe" : "symbol/question").paint(g, c.where(), 10, 11, 24));
    var mine= f.id().equals(Optional.of(Library.mine));
    var room= Look.right(g, ""+f.count(), Look.font(12, false), Look.t.faint(), c.w() - 14, 27) - 46;
    Look.text(g, mine ? "This program" : f.program().map(model::programName).orElse(f.id().isEmpty() ? "All of them" : "No program"), Look.font(12.5, true), mine ? Look.t.warmText() : Look.t.ink(), 40, 20, room);
    Look.middle(g, f.id().map(FamilyId::name).orElse("every FamilyId"), Look.font(12, false), Look.t.soft(), 40, 35, room);
  }
  static void marked(Graphics2D g, Listed.Cell c){
    if (!c.hot() && !c.chosen()){ return; }
    g.setColor(Look.a(Look.t.accent(), c.chosen() ? 44 : 20));
    g.fill(Look.round(2, 1, c.w() - 8, c.h() - 2, 10));
  }
  private static boolean isWide(double w){ return w > 470; }
  private static double second(double w){ return Math.max(150, w*0.29); }
  private void row(Graphics2D g, IconAssociation a, Listed.Cell c){
    marked(g, c);
    var first= isFirst(a);
    var name= a.extension().name();
    var wide= isWide(c.w());
    var second= second(c.w());
    var third= wide ? c.w()*0.64 : c.w();
    if (first){ Pic.type(name).paint(g, c.where(), 12, 9, 36); }
    Look.text(g, "."+name, Look.font(14, true), first ? Look.t.ink() : Look.t.faint(), 60, 25, second - 66);
    Look.text(g, first ? Types.name(name) : "also possible", Look.font(12, false), first ? Look.t.soft() : Look.t.faint(), 60, 42, second - 66);
    a.program().map(p -> p.javaPath()).ifPresentOrElse(p -> {
      Pic.program(p).paint(g, c.where(), second, 15, 24);
      Look.text(g, model.programName(p), Look.font(13, false), Look.t.ink(), second + 32, 25, third - second - 40);
      Look.middle(g, ""+p, Look.font(12, false), Look.t.faint(), second + 32, 42, third - second - 40);
    }, () -> Look.text(g, "no program", Look.font(13, false), Look.t.faint(), second + 32, 32, third - second - 40));
    if (!wide){ return; }
    var owner= a.owner().equals(a.familyId()) ? "" : "  declared by "+a.owner();
    Look.middle(g, a.familyId()+owner, Look.font(12.5, false), a.familyId().equals(Library.mine) ? Look.t.warmText() : Look.t.ink(), third, 25, c.w() - third - 14);
    Look.middle(g, a.icon().toString().isEmpty() ? "no icon of its own" : ""+a.icon(), Look.font(12, false), Look.t.faint(), third, 42, c.w() - third - 14);
  }
  private void call(Graphics2D g, Model.Call j, Listed.Cell c){
    marked(g, c);
    Pic.of(j.failure().isEmpty() ? "symbol/ok" : "symbol/error").paint(g, c.where(), 10, 8, 18);
    var error= j.failure().map(e -> e instanceof Failed f ? f.error : e.getClass().getSimpleName()).orElse(j.millis()+" ms");
    var side= g.getFontMetrics(Look.font(12.5, true)).stringWidth(error);
    Look.text(g, error, Look.font(12.5, true), j.failure().isEmpty() ? Look.t.good() : Look.t.bad(), c.w() - side - 12, 22, side + 4);
    var clock= c.w() > 420 ? j.time().format(DateTimeFormatter.ofPattern("HH:mm:ss"))+"  " : "";
    Look.text(g, clock+named(j.code()), Look.code(12), Look.t.soft(), 38, 22, c.w() - side - 60);
  }
  private static final Pattern extensions= Pattern.compile("(?:extension[(]\"|[\\[ ][.])([^\",\\])]+)");
  private static String named(String code){
    var all= extensions.matcher(code).results().map(m -> "."+m.group(1)).collect(Collectors.joining(" "));
    return code.substring(0, code.indexOf('('))+" "+(all.isEmpty() ? code.replaceFirst("(?s).*?\"([^\"]*)\".*", "$1") : all);
  }
  private void shown(Model.Call j){
    var res= Flex.col(12, Ui.label(j.failure().isEmpty() ? "This call worked" : "This call changed nothing", 20, true, Look.t.ink()));
    j.failure().ifPresent(e -> {
      res.add(Ui.words(e instanceof Failed ? e.getMessage() : "The desktop answered in an unexpected way: "+e, 14, Look.t.bad()));
      if (e instanceof Failed f){ f.details.forEach(d -> res.add(Ui.code(d))); }
    });
    res.add(Flex.grow(Flex.sized(Ui.scroll(new Ui.Filling(Ui.code(j.code()))), 10, 10)));
    res.add(Flex.hug(new Ui.Btn("Close", null, Ui.Kind.primary, stage::close)));
    stage.open(Flex.padded(res, 22, 24, 20, 24), 680, 420, () -> {});
  }
  private void taken(IconAssociation a){
    state.verb = Verb.set;
    var d= new Draft();
    d.extension = a.extension().name();
    d.opening = Model.opening(a);
    state.drafts.removeIf(x -> x.extension.isEmpty() || x.extension.equals(d.extension));
    state.drafts.add(d);
    rebuild();
  }
  private void rebuild(){ Focus.kept(command, this::newCommand); }
  private void newCommand(){
    command.removeAll();
    var verbs= Flex.row(4);
    for (var v : Verb.values()){ verbs.add(Flex.grow(new Ui.Btn(v.title, null, state.verb == v ? Ui.Kind.chosen : Ui.Kind.ghost, () -> {
      state.verb = v;
      rebuild();
    }).tip(v.tip))); }
    command.add(verbs);
    if (state.verb == Verb.extensions){ extensions(); }
    else{
      command.add(Ui.label("FamilyId, the name of one set of associations", 12.5, true, Look.t.soft()));
      command.add(familyId);
      run = new Ui.Btn(state.verb == Verb.set ? "Set these extensions" : state.verb == Verb.release ? "Release these extensions" : "Eradicate this FamilyId", null, state.verb == Verb.set ? Ui.Kind.primary : Ui.Kind.danger, this::run);
      Ui.replaced(room, new Ui.Filling(state.verb == Verb.set ? drafts() : leaving()));
      command.add(Flex.grow(Flex.sized(room, 10, 10)));
      if (frame.getHeight() >= 540){
        command.add(Ui.label("The call", 12.5, true, Look.t.soft()));
        command.add(Flex.sized(Ui.scroll(new Ui.Filling(code)), 10, frame.getHeight() < 700 ? 54 : 96));
      }
      command.add(trouble);
      command.add(run);
    }
    preview();
    command.revalidate();
    command.repaint();
  }
  private JPanel drafts(){
    var res= Flex.col(8);
    state.drafts.forEach(d -> res.add(draft(d)));
    res.add(new Ui.Btn("One more extension", Pic.of("symbol/add"), Ui.Kind.soft, () -> {
      state.drafts.add(new Draft());
      rebuild();
      EventQueue.invokeLater(() -> room.getVerticalScrollBar().setValue(room.getVerticalScrollBar().getMaximum()));
    }));
    return Flex.padded(res, 0, 0, 0, 8);
  }
  private JComponent draft(Draft d){
    var extension= new Ui.Field(d.extension, "extension, such as csv", null, t -> {
      d.extension = t.strip().replaceFirst("^[.]", "");
      preview();
    });
    var gone= new Ui.Btn("", Pic.of("symbol/remove"), Ui.Kind.ghost, () -> {
      state.drafts.remove(d);
      rebuild();
    });
    var program= new Ui.Btn(d.opening.map(model::programName).orElse("Choose a program"), d.opening.map(o -> Pic.program(o.program())).orElse(Pic.of("symbol/window")), Ui.Kind.soft, () -> pickProgram(d));
    var picture= new Ui.Btn(d.picture.map(p -> p.getFileName().toString()).orElse("Choose a picture"), d.picture.map(Pic::file).orElse(Pic.of("document/file_image")), Ui.Kind.soft, () -> pickPicture(d));
    var asked= new Ui.Switch("Ask the person first", d.asked, on -> {
      d.asked = on;
      preview();
    });
    return Ui.card(12, 0, Flex.padded(Flex.col(8, Flex.row(6, Flex.grow(extension), gone), program, picture, asked), 10, 10, 10, 10));
  }
  private void pickProgram(Draft d){
    var picker= new ProgramPicker(model, d.extension.isEmpty() ? List.of() : List.of(d.extension), o -> picked(() -> d.opening = Optional.of(o)));
    stage.open(picker.view("", new Ui.Btn("Cancel", null, Ui.Kind.ghost, stage::close)), 760, 620, () -> model.watchers.remove(picker.watcher));
  }
  private void pickPicture(Draft d){ stage.open(new IconPicker(d.extension, p -> picked(() -> d.picture = Optional.of(p))).view(stage::close), 860, 640, () -> {}); }
  private void picked(Runnable change){
    change.run();
    stage.close();
    state.rebuild.run();
  }
  private List<IconAssociation> owned(){ return model.all.stream().filter(a -> a.familyId().name().equals(familyId.getText())).toList(); }
  private List<String> selected(){ return table.getSelectedValuesList().stream().filter(a -> a.familyId().name().equals(familyId.getText())).map(a -> a.extension().name()).distinct().toList(); }
  private List<String> released(){ return Stream.concat(selected().stream(), Stream.of(state.others.split("[\\s,.]+")).filter(e -> !e.isEmpty())).distinct().toList(); }
  private JPanel leaving(){
    var going= state.verb == Verb.eradicate ? owned().stream().map(a -> a.extension().name()).distinct().toList() : selected();
    var text= state.verb == Verb.eradicate ? "Everything stored under this FamilyId goes away: "+(going.size() == 1 ? "1 extension." : going.size()+" extensions.") : "Select rows of this FamilyId in the table, or write extensions here.";
    var res= Flex.col(8, Ui.words(text, 13, Look.t.soft()));
    if (state.verb == Verb.release){ res.add(others); }
    going.forEach(e -> res.add(type(e)));
    return Flex.padded(res, 0, 0, 0, 8);
  }
  private JComponent type(String extension){
    return Ui.painted(100, 34, (g, c) -> {
      Pic.type(extension).paint(g, c, 4, 5, 24);
      Look.text(g, "."+extension, Look.font(13, true), Look.t.ink(), 38, 22, 90);
      Look.text(g, Types.name(extension), Look.font(12, false), Look.t.soft(), 132, 22, c.getWidth() - 136);
    });
  }
  private void extensions(){
    command.add(Ui.words("knownExtensions() gives "+model.byExtension.size()+" extensions. The library never changes the "+FileAssociations.reservedExtensions.size()+" reserved ones.", 13, Look.t.soft()));
    var list= new Listed<Extension>(114, 34, true, false, (g, e, c) -> {
      marked(g, c);
      var reserved= FileAssociations.reservedExtensions.contains(e);
      if (reserved){ Pic.of("symbol/lock").paint(g, c.where(), 6, 9, 16); }
      if (!reserved){ Pic.type(e.name()).paint(g, c.where(), 6, 9, 16); }
      Look.text(g, "."+e, Look.font(12.5, false), reserved ? Look.t.faint() : Look.t.ink(), 28, 22, c.w() - 36);
    }).filled(104);
    var known= model.byExtension.values().stream().map(l -> l.getFirst().extension());
    list.show(Stream.concat(known, FileAssociations.reservedExtensions.stream()).distinct().sorted(Comparator.comparing(Extension::name)).toList());
    list.onOpen(e -> search.setText("."+e), 1);
    command.add(Flex.grow(Flex.sized(Ui.scroll(list), 10, 10)));
  }
  private FamilyId family(){
    var text= familyId.getText();
    return model.all.stream().map(IconAssociation::familyId).filter(f -> f.name().equals(text)).findFirst().orElseGet(() -> FileAssociations.familyId(text));
  }
  private static final String notExtension= "A new extension has only the characters a to z and 0 to 9.";
  private boolean isExtension(String text){
    try{ return model.extension(text) != null; }
    catch (IllegalArgumentException _){ return false; }
  }
  private Optional<String> wrong(){
    try{ family(); }
    catch (IllegalArgumentException _){ return Optional.of("Only the letters a to z, and not dyn or public."); }
    if (state.verb == Verb.release && released().isEmpty()){ return Optional.of("There is no extension."); }
    if (state.verb == Verb.release && !released().stream().allMatch(this::isExtension)){ return Optional.of(notExtension); }
    if (state.verb != Verb.set){ return Optional.empty(); }
    if (state.drafts.isEmpty()){ return Optional.of("There is no extension."); }
    for (var d : state.drafts){
      if (d.extension.isEmpty()){ return Optional.of("Write an extension, such as csv."); }
      if (!isExtension(d.extension)){ return Optional.of(notExtension); }
      if (Types.isReserved(d.extension)){ return Optional.of("."+d.extension+" is reserved: no call changes it."); }
      if (d.opening.isEmpty()){ return Optional.of("."+d.extension+" needs a program."); }
      var trouble= Model.trouble(d.opening.get());
      if (trouble.isPresent()){ return trouble; }
      if (d.picture.isEmpty()){ return Optional.of("."+d.extension+" needs a picture."); }
    }
    return state.drafts.stream().map(d -> d.extension).distinct().count() == state.drafts.size() ? Optional.empty() : Optional.of("One extension is there twice.");
  }
  private void preview(){
    if (run == null){ return; }
    var problem= wrong();
    trouble.setText(problem.orElse(" "));
    run.setEnabled(problem.isEmpty() && model.busy == 0);
    code.setText(text());
    code.setCaretPosition(0);
  }
  private String text(){
    var f= "familyId(\""+familyId.getText()+"\")";
    return switch(state.verb){
      case eradicate -> "eradicateAll(\n  "+f+")";
      case release -> "releaseExtensions(\n  "+f+",\n  List.of("+released().stream().map(e -> "extension(\""+e+"\")").collect(Collectors.joining(", "))+"))";
      case extensions -> "knownExtensions()";
      case set -> "setExtensions(\n  "+f+",\n  "+listed(false)+",\n  "+listed(true)+")";
    };
  }
  private String listed(boolean asked){ return "List.of("+state.drafts.stream().filter(d -> d.asked == asked).map(d -> "new Objective(extension(\""+d.extension+"\"), path("+shown(d.opening.map(Opening::command))+"), path("+shown(d.picture)+"))").collect(Collectors.joining(",\n    "))+")"; }
  private static String shown(Optional<Path> path){ return path.map(Path::toString).orElse("..."); }
  private List<Change> changes(boolean asked){ return state.drafts.stream().filter(d -> d.asked == asked).map(Draft::change).toList(); }
  private void run(){
    var f= family();
    if (state.verb == Verb.set){
      model.ask = o -> Dialogs.asked(stage, model, o);
      model.set(text(), f, changes(false), changes(true), failure -> failure.ifPresentOrElse(_ -> shown(model.journal.getFirst()), () -> wasSet(f)));
      return;
    }
    var all= state.verb == Verb.eradicate;
    var going= all ? List.<Extension>of() : released().stream().map(model::extension).toList();
    Consumer<FileAssociations> action= all ? l -> l.eradicateAll(f) : l -> l.releaseExtensions(f, going);
    if (f.equals(Library.mine)){ go(action); return; }
    var gone= all ? owned().size() : going.size();
    var text= "This call removes "+(gone == 1 ? "1 association" : gone+" associations")+" stored under the FamilyId "+familyId.getText()+". This window can not bring them back, and another program may need them. With the rights of an administrator, the call changes also what every other user of this computer sees.";
    stage.open(Dialogs.told("symbol/warning", "Remove these associations?", text, new Ui.Btn("Cancel", null, Ui.Kind.soft, stage::close), new Ui.Btn("Remove them", null, Ui.Kind.danger, () -> {
      stage.close();
      go(action);
    })), 520, 270, () -> {});
  }
  private void go(Consumer<FileAssociations> action){
    model.restoring(text(), action, (failure, asking) -> {
      failure.ifPresent(_ -> shown(model.journal.getFirst()));
      Confirm.open(stage, model, asking, false, _ -> {});
    });
  }
  private void wasSet(FamilyId f){
    var waiting= model.waiting(f).stream().filter(a -> state.drafts.stream().anyMatch(d -> d.extension.equals(a.extension().name()))).toList();
    empty();
    Confirm.open(stage, model, waiting, true, _ -> {});
  }
  private void empty(){
    state.drafts.clear();
    state.drafts.add(new Draft());
    rebuild();
  }
}
