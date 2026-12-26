package fileassociationmanager;

import java.awt.Graphics2D;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.swing.JComponent;
import javax.swing.JPanel;

final class Computer{
  enum Lens{
    family("By family"), program("By program"), extension("By extension");
    final String title;
    Lens(String title){ this.title = title; }
  }
  static final class State{
    Lens lens= Lens.family;
    String search= "";
    Object chosen;
  }
  private record Row(Object key, String name, String about, Optional<Pic> pic, List<Held> all){}
  private final Model model;
  private final State state;
  private final Consumer<Draft> start;
  private final Runnable again;
  private final int width;
  private final JPanel room= new JPanel(new java.awt.BorderLayout());
  private final Listed<Row> list= new Listed<>(0, 52, false, false, Computer::row);
  Computer(Model model, State state, int width, Consumer<Draft> start, Runnable again){
    this.model = model;
    this.state = state;
    this.width = width;
    this.start = start;
    this.again = again;
    room.setOpaque(false);
    list.keyed(Row::key).blank("symbol/search", "Nothing has this name");
    list.onChoice(l -> {
      if (l.isEmpty()){ return; }
      state.chosen = l.getFirst().key();
      detail();
    });
    find();
  }
  private void find(){
    list.show(rows());
    if (list.items().stream().noneMatch(r -> r.key().equals(state.chosen))){ state.chosen = list.items().isEmpty() ? null : list.items().getFirst().key(); }
    list.choose(list.items().stream().filter(r -> r.key().equals(state.chosen)).toList());
    detail();
  }
  private void to(Lens lens, Object chosen){
    state.lens = lens;
    state.chosen = chosen;
    state.search = "";
    again.run();
  }
  private Optional<Runnable> way(Lens lens, Object to){ return state.lens == lens ? Optional.empty() : Optional.of(() -> to(lens, to)); }
  JComponent view(){
    var tabs= Flex.row(2);
    for (var l : Lens.values()){
      tabs.add(new Ui.Btn(l.title, null, state.lens == l ? Ui.Kind.chosen : Ui.Kind.ghost, () -> to(l, null)));
    }
    var search= new Ui.Field(state.search, "Search", Pic.of("symbol/search"), t -> {
      state.search = t;
      find();
    });
    var left= Flex.col(8, search);
    if (state.lens == Lens.family){ left.add(button("+ New family", Draft.set(""))); }
    left.add(Flex.grow(Flex.sized(Ui.scroll(list), 10, 10)));
    var top= Flex.row(12, Ui.card(12, 0, tabs), Flex.grow(Ui.words("All the families, programs and extensions of this computer. Nothing changes until you press Apply.", 12.5, Look.t.soft())));
    return Flex.col(10, top, Flex.grow(Flex.row(12, Flex.tall(Flex.sized(left, 250, 10)), Flex.tall(Flex.grow(Flex.sized(room, 10, 10))))));
  }
  private static void row(Graphics2D g, Row r, Listed.Cell c){
    Listed.marked(g, c);
    r.pic().ifPresent(p -> p.paint(g, c.where(), 8, 10, 32));
    var x= r.pic().isPresent() ? 48 : 12;
    Look.text(g, r.name(), Look.font(13.5, true), Look.t.ink(), x, 23, c.w() - x - 12);
    Look.text(g, r.about(), Look.font(12, false), Look.t.soft(), x, 41, c.w() - x - 12);
  }
  private static String count(long n, String one, String many){ return n == 1 ? "1 "+one : n+" "+many; }
  private Row family(String f, List<Held> all){
    var programs= all.stream().flatMap(h -> h.opening().stream()).distinct().toList();
    var name= programs.isEmpty() ? "no program" : model.programName(programs.getFirst())+(programs.size() > 1 ? " and "+(programs.size() - 1)+" more" : "");
    return new Row(f, f, name+", "+count(all.stream().map(Held::extension).distinct().count(), "extension", "extensions"), Optional.of(programs.isEmpty() ? Pic.of("symbol/question") : Pic.program(programs.getFirst().program())), all);
  }
  private Row program(Opening o, List<Held> all){ return new Row(o, model.programName(o), count(all.stream().map(Held::extension).distinct().count(), "extension", "extensions")+" in "+count(all.stream().map(Held::family).distinct().count(), "family", "families"), Optional.of(Pic.program(o.program())), all); }
  private Row extension(String e, List<Held> all){ return new Row(e, "."+e, "opens with "+all.getFirst().opening().map(model::programName).orElse("no program")+(all.size() > 1 ? ", "+count(all.size() - 1, "more family", "more families") : ""), Optional.of(all.getFirst().pic()), all); }
  private List<Row> rows(){
    var rows= switch(state.lens){
      case family -> model.now.stream().collect(Collectors.groupingBy(Held::family)).entrySet().stream().map(e -> family(e.getKey(), e.getValue()));
      case program -> model.now.stream().filter(h -> h.opening().isPresent()).collect(Collectors.groupingBy(h -> h.opening().orElseThrow())).entrySet().stream().map(e -> program(e.getKey(), e.getValue()));
      case extension -> model.byExtension.entrySet().stream().map(e -> extension(e.getKey(), e.getValue()));
    };
    var text= state.search.strip().toLowerCase(Locale.ROOT);
    return rows.filter(r -> (r.name()+" "+r.about()).toLowerCase(Locale.ROOT).contains(text)).sorted(java.util.Comparator.comparing((Row r) -> !isDemo(r)).thenComparing(r -> r.about().startsWith("no program")).thenComparing(r -> r.name().toLowerCase(Locale.ROOT))).toList();
  }
  private static boolean isDemo(Row r){ return r.all().stream().anyMatch(h -> Demo.families.contains(h.family())); }
  private void detail(){
    room.removeAll();
    list.items().stream().filter(r -> r.key().equals(state.chosen)).findFirst().ifPresentOrElse(r -> room.add(detail(r)), () -> room.add(nothing()));
    room.revalidate();
    room.repaint();
  }
  private JComponent nothing(){
    var name= state.search.strip().replaceFirst("^[.]", "").toLowerCase(Locale.ROOT);
    if (state.lens != Lens.extension || !model.isExtension(name)){ return Flex.col(0); }
    return Flex.col(12, Ui.words("No family has ."+name+" on this computer. You can give ."+name+" to a family.", 13.5, Look.t.ink()), Flex.hug(Flex.row(8, button("Open ."+name+" with a program", Draft.set(Demo.families.getFirst(), Draft.bare(name))))));
  }
  private JComponent detail(Row r){
    var families= new TreeSet<>(r.all().stream().map(Held::family).toList());
    var wide= width - 250 - 12 - 24;
    var diagram= new Diagram(model, new Diagram.Lit(), wide, s -> way(Lens.extension, s.held().extension()), o -> way(Lens.program, o));
    var res= Flex.col(12, Ui.words(text(r, families.size()), 13.5, Look.t.ink()), actions(r));
    Held.boxes(model.now, r.all()).forEach(b -> res.add(diagram.box(b, false, way(Lens.family, b.family()).<JComponent>map(w -> Flex.hug(new Ui.Btn(b.family(), null, Ui.Kind.soft, w))).orElseGet(() -> Ui.label(b.family(), 16, true, Look.t.ink())))));
    return Ui.scroll(new Ui.Filling(res));
  }
  private String text(Row r, int families){
    return switch(state.lens){
      case family -> "The family "+r.name()+": "+r.about()+".";
      case program -> r.name()+" opens "+r.about()+"."+(families > 1 ? " Each family is one application, or one part of it, that uses this program." : "");
      case extension -> r.name()+" "+r.about()+"."+(families > 1 ? " The first family opens the files. The others wait." : "")+(Types.isReserved((String)r.key()) ? " "+r.name()+" is reserved: setExtensions throws your exception for ReservedExtension." : "");
    };
  }
  private JPanel actions(Row r){
    var mine= Demo.families.getFirst();
    var buttons= switch(state.lens){
      case family -> Stream.of(button("Give it an extension", Draft.set(r.name())), button("Release an extension", Draft.release(r.name())), button("Remove this family", Draft.eradicate(r.name())));
      case program -> Stream.of(button("Open one more extension with it", Draft.set(mine, Draft.bare("").opened((Opening)r.key()))));
      case extension -> Stream.of(button("Open it with another program", Draft.set(mine, Draft.bare((String)r.key()))), button("Release it from its first family", Draft.release(r.all().getFirst().family(), (String)r.key())));
    };
    var res= Flex.row(8);
    buttons.forEach(res::add);
    return Flex.hug(res);
  }
  private Ui.Btn button(String text, Draft d){ return new Ui.Btn(text, null, Ui.Kind.soft, () -> start.accept(d)); }
}
