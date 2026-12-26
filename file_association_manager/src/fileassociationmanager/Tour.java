package fileassociationmanager;

import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JScrollPane;

final class Tour{
  private final Stage stage;
  private final Model model;
  private final Runnable again;
  Os os= Os.here;
  boolean expert;
  private boolean onComputer;
  private boolean isMine;
  private int at;
  private Draft draft= Draft.set("");
  private boolean applied;
  private boolean prepared;
  private List<Held> before= List.of();
  private Optional<RuntimeException> failure= Optional.empty();
  private final Computer.State computer= new Computer.State();
  private final Set<String> done= new HashSet<>(Demo.read(progress()));
  private final Diagram.Lit lit= new Diagram.Lit();
  private static java.nio.file.Path progress(){ return Desk.here.ownFolder().resolve("progress.txt"); }
  Tour(Stage stage, Model model, Runnable again){
    this.stage = stage;
    this.model = model;
    this.again = again;
  }
  private List<Step> steps(){ return Steps.all.get(os).stream().filter(s -> expert || s.easy()).toList(); }
  private Step step(){ return steps().get(at); }
  private boolean isReal(){ return os == Os.here && (isMine || step().runs()); }
  private boolean isOpen(int i){ return expert || os != Os.here || i == 0 || done.contains(steps().get(i - 1).title()); }
  private boolean isComputerOpen(){ return expert || steps().stream().allMatch(s -> done.contains(s.title())); }
  void system(Os os){
    this.os = os;
    onComputer = false;
    go(0);
  }
  void expert(boolean on){
    var now= step().title();
    expert = on;
    var place= steps().stream().map(Step::title).toList().indexOf(now);
    if (!onComputer && !isMine){ go(Math.max(0, place)); return; }
    at = Math.max(0, place);
    if (onComputer && !isComputerOpen()){ go(at); return; }
    again.run();
  }
  void go(int i){
    onComputer = false;
    isMine = false;
    at = i;
    load(step().does().orElse(Draft.set("")));
    prepared = false;
    if (isReal() && !step().needs().isEmpty() && !model.isReady(step().needs())){ prepare(step().needs()); }
    again.run();
  }
  private void prepare(List<Draft> needs){
    var shown= draft;
    model.apply(needs.getFirst(), f -> {
      if (draft != shown){ return; }
      failure = f;
      prepared = f.isEmpty() && needs.size() == 1;
      if (f.isEmpty() && !prepared){ prepare(needs.subList(1, needs.size())); return; }
      again.run();
    });
  }
  private void load(Draft d){
    draft = d;
    applied = false;
    failure = Optional.empty();
  }
  void start(){ go((int)steps().stream().limit(steps().size() - 1).takeWhile(s -> done.contains(s.title())).count()); }
  void restart(){
    os = Os.here;
    expert = false;
    done.clear();
    at = 0;
    onComputer = false;
    isMine = false;
    load(Draft.set(""));
  }
  private void computer(){
    onComputer = true;
    isMine = false;
    again.run();
  }
  private void mine(Draft d){
    onComputer = false;
    isMine = true;
    load(d);
    again.run();
    if (!d.family().isEmpty() && d.verb() != Draft.Verb.eradicate && (d.items().isEmpty() || d.items().getFirst().opening().isEmpty() && d.verb() == Draft.Verb.set || d.extensions().contains(""))){ edit(d.items().isEmpty() ? -1 : 0); }
  }
  private void change(Draft d){
    load(d);
    again.run();
  }
  private void edit(int item){
    var old= item < 0 ? Draft.bare("") : draft.items().get(item);
    ItemSheet.open(stage, model, draft, old, item < 0 || old.extension().isEmpty(), i -> change(item < 0 ? draft.plus(i) : draft.with(item, _ -> i)), () -> change(draft.without(item)));
  }
  private boolean isEditable(){ return !applied && isReal() && (isMine || expert && step().does().isPresent()); }
  private Optional<Runnable> onCard(Held.Shown s){
    if (!isEditable()){ return Optional.empty(); }
    if (s.item() >= 0){ return Optional.of(() -> edit(s.item())); }
    return draft.verb() != Draft.Verb.eradicate && s.held().family().equals(draft.family()) ? Optional.of(() -> added(s.held())) : Optional.empty();
  }
  private void added(Held h){
    change(draft.plus(draft.verb() == Draft.Verb.release ? Draft.bare(h.extension()) : new Draft.Item(h.extension(), h.opening(), Optional.of(Demo.kept(h.pic().buffered(256), h.extension())), false)));
    edit(draft.items().size() - 1);
  }
  boolean isWaiting(){ return !onComputer && !isMine && isReal() && !applied && step().waits() && model.byExtension.getOrDefault(draft.extensions().getFirst(), List.of()).stream().limit(1).anyMatch(h -> h.family().equals(draft.family())); }
  private void apply(){
    if (!isReal()){
      applied = true;
      before = step().before(os, model.now);
      passed(step());
      again.run();
      return;
    }
    before = model.now;
    var called= draft;
    var from= isMine ? Optional.<Step>empty() : Optional.of(step());
    model.apply(called, f -> {
      from.filter(s -> f.map(e -> e instanceof Failed x ? x.error : "").equals(s.error())).ifPresent(this::passed);
      if (draft != called){ again.run(); return; }
      failure = f;
      applied = f.isEmpty();
      again.run();
    });
  }
  private void passed(Step s){
    if (os != Os.here){ return; }
    done.add(s.title());
    if (Desk.here.isKept()){ Demo.write(progress(), done.stream().sorted().toList()); }
  }
  JComponent view(int width, int height){
    lit.clear();
    var res= Flex.col(10, strip());
    if (onComputer){ res.add(Flex.grow(new Computer(model, computer, width - 32, this::mine, again).view())); }
    else if (!isMine && step().does().isEmpty()){ res.add(Flex.grow(why(width - 32))); }
    else{
      res.add(lesson());
      res.add(Flex.grow(board(width - 32)));
      res.add(foot());
    }
    return Flex.padded(res, 4, 16, 14, 16);
  }
  private JPanel strip(){
    var res= Flex.row(3);
    var all= steps();
    for (int i= 0; i < all.size(); i += 1){
      var s= all.get(i);
      var isNow= !onComputer && !isMine && i == at;
      var to= i;
      var b= new Ui.Btn(""+i, null, isNow ? Ui.Kind.chosen : done.contains(s.title()) && os == Os.here ? Ui.Kind.done : Ui.Kind.ghost, () -> go(to)).tip(isOpen(i) ? "Step "+i+": "+s.title() : "Finish the step before this one first.");
      b.setEnabled(isOpen(i));
      res.add(Flex.sized(b, 38, 34));
    }
    res.add(Flex.grow(Flex.row(0)));
    if (os == Os.here){
      var b= new Ui.Btn("Your computer", Pic.of(isComputerOpen() ? "device/laptop" : "symbol/lock"), onComputer || isMine ? Ui.Kind.chosen : Ui.Kind.ghost, this::computer).tip(isComputerOpen() ? "See and change the families of this computer" : "Finish the steps first. Then you know what a family is.");
      b.setEnabled(isComputerOpen());
      res.add(b);
    }
    return res;
  }
  private JComponent title(){ return Ui.label(at+"  "+step().title(), 18, true, Look.t.ink()); }
  private JComponent lesson(){
    if (isMine){
      var isOther= !Demo.families.contains(draft.family()) || draft.extensions().stream().anyMatch(e -> !Demo.extensions.contains(e));
      return Flex.row(12, Flex.grow(Ui.words("Your own call. "+(isOther ? "This call changes your computer, not only the demo. UNDO_ALL brings everything back." : "Press Apply to run the code on the right."), 14, isOther ? Look.t.warmText() : Look.t.ink())), new Ui.Btn("Back to the list", null, Ui.Kind.soft, this::computer));
    }
    var told= os != Os.here ? "Your computer is not "+os.title+": the demo explains these calls, and does not make them." : step().runs() ? "" : step().found(os, model.now).isEmpty() ? "The demo explains this call, and does not make it." : "This is a real family of your computer. The demo explains this call, and does not make it.";
    var res= Flex.col(4, title(), Ui.words(step().text().strip(), 13.5, Look.t.ink()));
    if (prepared){ res.add(Ui.words("To start this step, the demo first made the families that this step needs.", 12.5, Look.t.link())); }
    if (!told.isEmpty()){ res.add(Ui.words(told, 12.5, Look.t.warmText())); }
    return res;
  }
  private List<Held> now(){ return isReal() ? model.now : applied ? step().after(os, model.now) : step().before(os, model.now); }
  private Held.Box counted(Held.Box b){
    var real= isReal() ? List.<Held>of() : step().found(os, model.now);
    var all= model.now.stream().filter(h -> h.family().equals(b.family())).count();
    return real.stream().anyMatch(h -> h.family().equals(b.family())) ? new Held.Box(b.family(), b.all(), (int)all - real.size()) : b;
  }
  private JComponent board(int width){
    var left= (int)(width*0.52);
    var diagram= new Diagram(model, lit, left - 14, this::onCard, _ -> Optional.empty());
    var all= Flex.col(12);
    if (expert && isEditable()){ all.add(verbs()); }
    var also= isReal() ? Set.copyOf(Demo.families) : step().before(os, model.now).stream().map(Held::family).collect(java.util.stream.Collectors.toSet());
    var boxes= Held.boxes(before, now(), draft, applied, also);
    for (var b : boxes){
      var main= b == boxes.getFirst();
      if (boxes.indexOf(b) == 1){ all.add(Ui.label("Other families", 13, true, Look.t.soft())); }
      var isNamed= main && isEditable();
      var wrong= isNamed ? Names.family(model, draft.family()) : Optional.<String>empty();
      var more= new ArrayList<JComponent>();
      if (isNamed && draft.verb() != Draft.Verb.eradicate){ more.add(Flex.hug(new Ui.Btn("+ Add an extension", null, Ui.Kind.soft, () -> edit(-1)))); }
      all.add(diagram.box(counted(b), main, isNamed ? name() : Ui.label(b.family(), 16, true, Look.t.ink()), wrong, more.toArray(JComponent[]::new)));
    }
    var isKnown= !isEditable() || model.isFamily(draft.family());
    var code= Code.of(draft, os, isKnown);
    var copy= new Ui.Btn("Copy", null, Ui.Kind.ghost, () -> copied(String.join("\n", code.stream().map(Code.Line::text).toList()))).tip("Copy this code");
    var program= new Ui.Btn("Copy as a program", null, Ui.Kind.ghost, () -> copied(Code.program(draft, os, isKnown))).tip("Copy a complete Java program, ready to run with fileassociations.jar");
    var panel= Ui.painted((g, c) -> Look.card(g, 1, 1, c.getWidth() - 2, c.getHeight() - 2, 14, Look.t.card(), 0));
    panel.add(Flex.padded(Flex.col(4, Flex.row(2, Flex.grow(Ui.label("The Java code", 13, true, Look.t.soft())), copy, program), Flex.grow(Flex.sized(Ui.scroll(new Ui.Filling(new CodeView(code, lit, width - left - 12 - 34))), 10, 10))), 6, 12, 8, 6));
    var diagrams= Ui.scroll(new Ui.Filling(all));
    return Flex.row(12, Flex.tall(Flex.sized(diagrams, left, 10)), Flex.tall(Flex.grow(Flex.sized(panel, width - left - 12, 10))));
  }
  private void copied(String text){ java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(text), null); }
  private JPanel verbs(){
    var res= Flex.row(2);
    for (var v : Draft.Verb.values()){
      var name= switch(v){ case set -> "setExtensions"; case release -> "releaseExtensions"; case eradicate -> "eradicateAll"; };
      res.add(new Ui.Btn(name, null, draft.verb() == v ? Ui.Kind.chosen : Ui.Kind.ghost, () -> change(new Draft(v, draft.family(), v == Draft.Verb.eradicate ? List.of() : draft.items()))));
    }
    return Flex.hug(res);
  }
  private JComponent name(){
    return new Ui.Field(draft.family(), "for example mytools", null, t -> {
      draft = draft.in(t);
      failure = Optional.empty();
      again.run();
    });
  }
  private JComponent foot(){
    if (isReal() && model.busy > 0){ return bar(Look.t.accent(), "Working ...", "The library works on this computer.", new Ui.Btn[0]); }
    var isExpected= !isMine && step().error().isPresent();
    if (failure.isPresent()){
      var e= failure.get();
      var kind= e instanceof Failed f ? f.error : "Error";
      var isRight= isExpected && step().error().get().equals(kind);
      var guarded= kind.equals("NotAble") && draft.verb() == Draft.Verb.set && !isRight ? draft.items(false).stream().map(Draft.Item::extension).filter(Desk.here::asksToo).toList() : List.<String>of();
      if (!guarded.isEmpty()){
        var names= "."+String.join(", .", guarded);
        var asked= new Draft(draft.verb(), draft.family(), draft.items().stream().map(i -> guarded.contains(i.extension()) ? new Draft.Item(i.extension(), i.opening(), i.picture(), true) : i).toList());
        return bar(Look.t.warm(), "NotAble: "+Os.here.title+" guards "+names, Os.here.title+" itself asks the person before this change, so a silent call can not do it. Move "+names+" to the second list, the asked one.", new Ui.Btn("Ask the person", null, Ui.Kind.primary, () -> change(asked)));
      }
      var retry= new Ui.Btn("Try again", null, Ui.Kind.primary, this::apply);
      return bar(isRight ? Look.t.warm() : Look.t.bad(), isRight ? kind+": this is what this step shows" : kind, e instanceof Failed ? e.getMessage() : ""+e, isRight ? onward() : new Ui.Btn[]{retry});
    }
    if (!isReal()){
      if (!applied){ return bar(Look.t.idle(), "The demo does not make this call", "Press the button to see in the picture what the call would do. Nothing changes on your computer.", new Ui.Btn("Pretend to apply", null, Ui.Kind.soft, this::apply)); }
      var end= isExpected ? "The call would throw your exception for "+step().error().get()+", and nothing would change." : "The picture shows what the call would do.";
      return bar(Look.t.idle(), "Only pretended: nothing changed on your computer", end, onward());
    }
    if (applied){ return bar(Look.t.good(), "Done", isMine ? "Look at such a file in its folder: the picture and the program are new." : step().look(), isMine ? new Ui.Btn[]{new Ui.Btn("Back to the list", null, Ui.Kind.primary, this::computer)} : onward()); }
    var trouble= isWaiting() ? Optional.of("Choose another program for ."+draft.extensions().getFirst()+" in Windows, as written above. Then Apply is ready.") : isEditable() ? Names.trouble(model, draft) : Optional.<String>empty();
    var go= new Ui.Btn("Apply", null, Ui.Kind.primary, this::apply);
    go.setEnabled(trouble.isEmpty());
    return bar(Look.t.accent(), trouble.isPresent() ? "Not ready yet" : "Press Apply to run this code", trouble.orElse("The left side shows the plan. Nothing has changed yet."), go);
  }
  private Ui.Btn[] onward(){
    if (at + 1 < steps().size()){ return new Ui.Btn[]{new Ui.Btn("Next step", null, Ui.Kind.primary, () -> go(at + 1))}; }
    if (os != Os.here){ return new Ui.Btn[]{new Ui.Btn("Back to "+Os.here.title, null, Ui.Kind.primary, () -> {
      os = Os.here;
      start();
    })}; }
    return isComputerOpen() ? new Ui.Btn[]{new Ui.Btn("Your computer", null, Ui.Kind.primary, this::computer)} : new Ui.Btn[0];
  }
  private JComponent bar(java.awt.Color c, String title, String text, Ui.Btn... buttons){
    var row= Flex.row(12, Flex.grow(Flex.col(2, Ui.label(title, 15, true, Look.t.ink()), Ui.words(text, 13, Look.t.soft()))));
    for (var b : buttons){
      b.setFont(Look.font(16, true));
      row.add(Flex.sized(b, b.getPreferredSize().width + 24, 46));
    }
    var res= Ui.painted((g, p) -> bar(g, p, c));
    res.add(Flex.padded(row, 10, 22, 12, 12));
    return res;
  }
  private static void bar(Graphics2D g, JComponent p, java.awt.Color c){
    Look.card(g, 2, 2, p.getWidth() - 4, p.getHeight() - 5, 14, Look.mix(Look.t.raised(), c, 0.10), 2);
    var clip= g.getClip();
    g.clip(Look.round(2, 2, p.getWidth() - 4, p.getHeight() - 5, 14));
    g.setColor(c);
    g.fillRect(2, 2, 8, p.getHeight());
    g.setClip(clip);
  }
  private JComponent why(int width){
    var shown= Steps.all.get(os).get(1).after(os, model.now);
    var diagram= new Diagram(model, lit, width/2 - 20, _ -> Optional.empty(), _ -> Optional.empty());
    var box= diagram.box(Held.boxes(shown, shown).getFirst(), true, Ui.label("mytools", 16, true, Look.t.ink()));
    var maps= Ui.painted(10, 300, (g, c) -> maps(g, c, shown));
    var row= Flex.row(24, Flex.tall(Flex.grow(Flex.sized(Flex.col(8, Ui.label("What you may expect: two maps", 14, true, Look.t.soft()), maps), 10, 330))), Flex.tall(Flex.grow(Flex.sized(Flex.col(8, Ui.label("What this library has: families. For example, mytools", 14, true, Look.t.soft()), box), 10, 330))));
    JScrollPane all= Ui.scroll(new Ui.Filling(row));
    var next= new Ui.Btn("Next step", null, Ui.Kind.primary, () -> {
      passed(step());
      go(at + 1);
    });
    return Flex.col(14, Flex.col(4, title(), Ui.words(step().text().strip(), 13.5, Look.t.ink())), Flex.grow(Flex.sized(all, 10, 10)), os == Os.here ? bar(Look.t.accent(), "Now make it real", "In the next step you make this family on your computer.", next) : bar(Look.t.accent(), "How it works on "+os.title, "The demo explains these calls, and does not make them: your computer is not "+os.title+".", next));
  }
  private void maps(Graphics2D g, JComponent c, List<Held> all){
    var half= (c.getHeight() - 14)/2.0;
    for (int i= 0; i < 2; i += 1){
      var y= i*(half + 14);
      Look.card(g, 1, y + 1, c.getWidth() - 2, half - 2, 12, Look.t.card(), 0);
      Look.text(g, i == 0 ? "extension  ->  program" : "extension  ->  picture", Look.code(13), Look.t.soft(), 14, y + 24, c.getWidth() - 20);
      for (int j= 0; j < all.size(); j += 1){
        var h= all.get(j);
        var line= y + 50 + j*30;
        Look.text(g, "."+h.extension(), Look.font(13.5, true), Look.t.ink(), 14, line, 80);
        Look.text(g, "->", Look.code(13), Look.t.faint(), 92, line, 30);
        if (i == 1){ h.pic().paint(g, c, 122, line - 18, 24); }
        else{ Look.text(g, h.opening().map(model::programName).orElseThrow(), Look.font(13.5, false), Look.t.ink(), 122, line, c.getWidth() - 200); }
        Look.right(g, "who wrote this?", Look.font(12, false), Look.t.warmText(), c.getWidth() - 14, line);
      }
    }
  }
}
