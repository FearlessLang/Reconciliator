package fileassociationmanager;

import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.dnd.DnDConstants;
import java.awt.dnd.DropTarget;
import java.awt.dnd.DropTargetAdapter;
import java.awt.dnd.DropTargetDropEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import fileassociations.Extension;
import fileassociations.FileAssociations;

final class Easy{
  static final class State{
    final Map<String,Change> pending= new LinkedHashMap<>();
    final List<String> dropped= new ArrayList<>();
    int shelf;
    boolean rare;
    boolean locked;
    boolean asking= true;
    List<String> done= List.of();
  }
  private record Shelf(String name, String picture, Supplier<List<String>> types){}
  private static final List<String> common= List.of("jpg", "png", "gif", "txt", "mp3", "mp4", "zip", "csv", "md", "epub", "svg", "wav", "mkv", "json", "xml", "py", "java", "stl", "ttf", "ini", "log", "webp", "psd", "rar");
  private final JFrame frame;
  private final Stage stage;
  private final Effects effects;
  private final Model model;
  private final State state;
  private final List<Shelf> shelves= new ArrayList<>();
  private final Listed<Shelf> menu= new Listed<>(0, 40, false, false, this::shelf);
  private final Listed<String> wall= new Listed<String>(150, 166, true, true, this::card).filled(146);
  private final Listed<Picture> palette= new Listed<Picture>(66, 66, true, false, Easy::picture).filled(62).tips(Picture::title);
  private final Listed<String> groups= new Listed<String>(38, 34, true, false, this::group).filled(38).tips(IconPicker::named);
  private final Ui.Field find= new Ui.Field("", "png, music, paint ...", Pic.of("symbol/search"), _ -> walls());
  private final Ui.Field pictures= new Ui.Field("", "Find a picture: cat, rocket ...", Pic.of("symbol/search"), _ -> palettes());
  private final javax.swing.JLabel title= Ui.label("", 20, true, Look.t.ink());
  private final javax.swing.JLabel hint= Ui.label("", 13, false, Look.t.soft());
  private final JPanel shop= Flex.col(10);
  private final JPanel bar= Flex.row(12);
  private final JPanel headButtons= Flex.row(6);
  private Shelf shelf;
  private String group= "suggested";
  private Map<Shelf,Integer> counts= Map.of();
  private int high;
  private final javax.swing.Timer rising= new javax.swing.Timer(12, _ -> rise());
  Easy(JFrame frame, Stage stage, Effects effects, Model model, State state){
    this.state = state;
    this.frame = frame;
    this.stage = stage;
    this.effects = effects;
    this.model = model;
    shelves.add(new Shelf("For you", "symbol/heart", this::mostUsed));
    shelves.add(new Shelf("My changes", "symbol/sparkles", model::changes));
    Types.kinds.forEach(k -> shelves.add(new Shelf(k.name(), k.picture(), () -> ofKind(k))));
    shelf = shelves.get(state.shelf);
    menu.show(shelves);
    menu.setSelectedIndex(state.shelf);
    menu.onChoice(l -> {
      if (l.isEmpty()){ return; }
      shelf = l.getFirst();
      state.shelf = shelves.indexOf(shelf);
      wall.clearSelection();
      find.setText("");
      walls();
      wall.scrollRectToVisible(new java.awt.Rectangle(0, 0, 1, 1));
    });
    groups.show(IconPicker.groups);
    groups.setSelectedIndex(0);
    groups.onChoice(l -> {
      if (l.isEmpty()){ return; }
      group = l.getFirst();
      pictures.setText("");
      palettes();
    });
    wall.onChoice(_ -> shop());
    palette.onOpen(p -> change(chosen(), c -> c.pictured(p.file())), 1);
    var carrying= new Carrying();
    palette.addMouseListener(carrying);
    palette.addMouseMotionListener(carrying);
  }
  JPanel view(){
    var options= Flex.col(4, new Ui.Switch("Rare types too", state.rare, on -> {
      state.rare = on;
      walls();
    }), new Ui.Switch("Show locked types", state.locked, on -> {
      state.locked = on;
      walls();
    }), new Ui.Switch("Ask before changing", state.asking, on -> state.asking = on));
    var left= Flex.padded(Flex.col(8, find, Flex.grow(Flex.sized(Ui.scroll(menu), 10, 10)), options), 12, 10, 12, 10);
    var head= Flex.row(12, Flex.grow(Flex.sized(Flex.col(1, title, hint), 10, 46)), headButtons);
    var middle= Flex.padded(Flex.col(8, head, Flex.grow(Flex.sized(Ui.scroll(wall), 10, 10))), 14, 18, 8, 8);
    var centre= Flex.tall(Flex.grow(Flex.col(0, Flex.grow(Ui.card(16, 6, middle)), bar)));
    var right= Flex.tall(Flex.sized(Ui.card(16, 6, Flex.padded(shop, 14, 14, 10, 14)), 404, 10));
    var res= Flex.padded(Flex.row(4, Flex.tall(Flex.sized(Ui.card(16, 6, left), 216, 10)), centre, right), 0, 12, 12, 12);
    new DropTarget(res, DnDConstants.ACTION_COPY, new Dropping(res));
    refresh();
    return res;
  }
  void refresh(){
    counts = shelves.stream().collect(Collectors.toMap(s -> s, s -> s.types().get().size()));
    walls();
    shop();
    bar();
    menu.repaint();
  }
  private boolean isKnown(String extension){ return Types.types.containsKey(extension) || model.byExtension.containsKey(extension) || model.files.containsKey(extension); }
  private boolean isReserved(String extension){ return FileAssociations.reservedExtensions.stream().map(Extension::name).anyMatch(extension::equals); }
  private boolean isShown(String extension){
    if (isReserved(extension)){ return state.locked; }
    return state.rare || Types.types.containsKey(extension) && model.byExtension.containsKey(extension) || model.files.containsKey(extension) || state.pending.containsKey(extension) || state.dropped.contains(extension);
  }
  private List<String> mostUsed(){
    var found= model.files.entrySet().stream().filter(e -> Types.types.containsKey(e.getKey()) || e.getValue().count() > 2 && !e.getKey().isEmpty()).sorted(Comparator.comparingInt(e -> -e.getValue().count())).map(Map.Entry::getKey);
    return Stream.of(state.dropped.stream(), found, common.stream(), state.pending.keySet().stream()).flatMap(s -> s).distinct().filter(e -> !isReserved(e) || state.locked || state.dropped.contains(e)).limit(state.rare ? 200 : 40).toList();
  }
  private List<String> ofKind(Types.Kind kind){
    return everything().filter(e -> Types.kind(e) == kind).filter(this::isShown).toList();
  }
  private Stream<String> everything(){ return Stream.of(Types.types.keySet().stream(), model.byExtension.keySet().stream().sorted(), model.files.keySet().stream().filter(e -> !e.isEmpty()).sorted(), state.dropped.stream()).flatMap(s -> s).distinct(); }
  private void walls(){
    var text= find.getText().strip().toLowerCase(Locale.ROOT).replaceFirst("^[.]", "");
    var list= new ArrayList<>(text.isEmpty() ? shelf.types().get() : everything().filter(e -> found(e, text)).sorted(Comparator.comparing((String e) -> !e.startsWith(text)).thenComparing(e -> !isShown(e))).limit(120).toList());
    if (list.isEmpty() && text.matches("[a-z0-9]+")){ list.add(text); }
    var blank= shelf == shelves.get(1) && text.isEmpty() ? "Nothing yet\nWhat you change appears here, and you can put it back." : !text.isEmpty() ? "Nothing has this name\nDrop one of your files here instead." : "This computer has no such files\nSwitch on the rare types to see them all.";
    wall.blank(shelf == shelves.get(1) && text.isEmpty() ? "symbol/sparkles" : "object/magnifying_glass", blank);
    wall.show(list);
    title.setText(text.isEmpty() ? shelf.name() : "Found: "+list.size());
    var previews= List.of("Pictures", "Videos").contains(shelf.name()) && text.isEmpty();
    hint.setText(list.isEmpty() ? "" : previews ? "Big icons can show the content of a file. Lists show your picture." : "Click a card, or drag a picture on it.");
    headButtons.removeAll();
    if (text.isEmpty() && shelf == shelves.get(1) && !list.isEmpty()){ headButtons.add(back("Put everything back", Ui.Kind.soft, list)); }
    else if (!list.isEmpty()){
      headButtons.add(new Ui.Btn("Select all", null, Ui.Kind.ghost, () -> wall.setSelectionInterval(0, list.size() - 1)));
      headButtons.add(new Ui.Btn("Dress all", Pic.of("object/theater_masks"), Ui.Kind.soft, () -> themes(list.stream().filter(e -> !isReserved(e)).toList())));
    }
    headButtons.revalidate();
  }
  private Ui.Btn back(String text, Ui.Kind kind, List<String> types){
    var res= new Ui.Btn(text, Pic.of("symbol/undo"), kind, () -> putBack(types));
    res.setEnabled(model.busy == 0);
    return res;
  }
  private static boolean isPicture(Path file){ return List.of("png", "svg", "jpg", "jpeg", "gif", "bmp", "ico", "tif").contains(Types.extension(file)); }
  private boolean found(String extension, String text){ return extension.startsWith(text) || text.length() > 1 && (Types.name(extension)+" "+Types.kind(extension).name()+" "+openingNow(extension).map(o -> model.programName(o.program())).orElse("")).toLowerCase(Locale.ROOT).contains(text); }
  private void palettes(){
    var text= pictures.getText().strip();
    var type= chosen().isEmpty() ? "png" : chosen().getFirst();
    palette.show(!text.isEmpty() ? Picture.searched(text) : IconPicker.of(group, type));
    palette.scrollRectToVisible(new java.awt.Rectangle(0, 0, 1, 1));
    groups.repaint();
  }
  private List<String> chosen(){ return wall.getSelectedValuesList().stream().filter(e -> !isReserved(e)).toList(); }
  private Change changeOf(String extension){ return state.pending.getOrDefault(extension, new Change(extension, kept(extension).or(() -> suggested(extension)), Optional.empty(), Dress.plain)); }
  private Optional<Opening> kept(String extension){ return Optional.ofNullable(model.openings.get(extension)).filter(o -> Model.trouble(o).isEmpty()); }
  private Optional<Opening> suggested(String extension){ return Ranking.best(model.programs, extension).stream().findFirst().map(p -> new Opening(p.path(), Optional.empty())); }
  private void change(List<String> extensions, UnaryOperator<Change> how){
    state.done = List.of();
    extensions.forEach(e -> state.pending.put(e, how.apply(changeOf(e))));
    refresh();
  }
  private Pic now(String extension){ return state.pending.containsKey(extension) ? state.pending.get(extension).pic() : Pic.type(extension); }
  private Optional<Opening> openingNow(String extension){ return state.pending.containsKey(extension) ? state.pending.get(extension).opening() : Optional.ofNullable(model.openings.get(extension)); }
  private void shelf(Graphics2D g, Shelf s, Listed.Cell c){
    Expert.marked(g, c);
    Pic.of(s.picture()).paint(g, c.where(), 10, 8, 24);
    Look.text(g, s.name(), Look.font(13, c.chosen()), Look.t.ink(), 44, 25, c.w() - 84);
    var count= counts.getOrDefault(s, 0);
    if (count > 0){ Look.text(g, ""+count, Look.font(11.5, false), Look.t.faint(), c.w() - 36, 25, 30); }
  }
  private void card(Graphics2D g, String extension, Listed.Cell c){
    var change= state.pending.containsKey(extension);
    var reserved= isReserved(extension);
    var lift= c.hot() ? 2 : 0;
    var side= change ? Look.t.warm() : Look.t.accent();
    Look.card(g, 7, 7 - lift, c.w() - 14, c.h() - 14, 16, change ? Look.mix(Look.t.raised(), Look.t.warm(), 0.12) : c.chosen() ? Look.mix(Look.t.raised(), Look.t.accent(), 0.14) : Look.t.raised(), c.hot() ? 7 : 3);
    if (change || c.chosen()){ Look.outline(g, 7, 7 - lift, c.w() - 14, c.h() - 14, 16, side, c.chosen() ? 2.5 : 1.5); }
    g.setPaint(new java.awt.RadialGradientPaint((float)(c.w()/2), 52f - lift, 62f, new float[]{0, 1}, new Color[]{Look.a(Dress.color(extension), reserved ? 0 : 58), Look.a(Dress.color(extension), 0)}));
    g.fill(Look.round(9, 9 - lift, c.w() - 18, 88, 14));
    var size= c.hot() ? 74 : 68;
    now(extension).paint(g, c.where(), (c.w() - size)/2, 52 - size/2.0 - lift, size, reserved ? 0.45f : 1f);
    Look.centered(g, "."+extension, Look.font(15, true), Look.t.ink(), 14, 107 - lift, c.w() - 28);
    Look.centered(g, isKnown(extension) ? Types.name(extension) : "a new type of file", Look.font(12, false), Look.t.soft(), 14, 123 - lift, c.w() - 28);
    if (reserved){ Pic.of("symbol/lock").paint(g, c.where(), c.w() - 40, 14 - lift, 22); }
    else if (change){
      g.setColor(Look.t.warm());
      g.fill(Look.round(c.w() - 53, 14 - lift, 39, 19, 9.5));
      Look.centered(g, "new", Look.font(12, true), Color.white, c.w() - 53, 28 - lift, 39);
    }
    var opening= openingNow(extension);
    if (opening.isEmpty() && model.all.isEmpty()){
      g.setColor(Look.a(Look.t.faint(), 50));
      g.fill(Look.round(c.w()/2 - 38, 134 - lift, 76, 10, 5));
      return;
    }
    var gone= !change && model.gone.contains(extension);
    var name= gone ? "program is gone" : opening.map(o -> model.programName(o.program())).orElse("no program");
    var wide= Math.min(c.w() - 52, g.getFontMetrics(Look.font(12, false)).stringWidth(name) + 1);
    var x= (c.w() - wide - 20)/2;
    opening.ifPresent(o -> Pic.program(o.program()).paint(g, c.where(), x, 132 - lift, 16));
    Look.text(g, name, Look.font(12, false), gone ? Look.t.bad() : opening.isPresent() ? Look.t.ink() : Look.t.faint(), opening.isPresent() ? x + 20 : x + 10, 144 - lift, wide + 1);
  }
  private static void picture(Graphics2D g, Picture p, Listed.Cell c){
    if (c.hot()){
      g.setColor(Look.a(Look.t.accent(), 34));
      g.fill(Look.round(2, 2, c.w() - 4, c.h() - 4, 12));
    }
    var size= c.hot() ? 54 : 46;
    p.pic().paint(g, c.where(), (c.w() - size)/2, (c.h() - size)/2, size);
  }
  private void group(Graphics2D g, String name, Listed.Cell c){
    if (c.hot() || c.chosen() && pictures.getText().isEmpty()){
      g.setColor(Look.a(Look.t.accent(), c.chosen() ? 70 : 34));
      g.fill(Look.round(0, 1, c.w(), c.h() - 2, 7));
    }
    Pic.of(IconPicker.face(name)).paint(g, c.where(), (c.w() - 26)/2, 4, 26);
  }
  private void shop(){
    shop.removeAll();
    var all= wall.getSelectedValuesList();
    if (all.isEmpty()){ welcome(); }
    else if (chosen().isEmpty()){ locked(all.getFirst()); }
    else{ bench(chosen()); }
    shop.revalidate();
    shop.repaint();
  }
  private void welcome(){
    shop.add(Ui.painted(10, 190, (g, c) -> {
      sky(g, c.getWidth(), 190);
      var show= List.of("animal/cat", "vehicle/rocket", "fantasy/dragon", "food/pizza", "nature/rainbow");
      for (int i= 0; i < show.size(); i += 1){ Pic.of(show.get(i)).paint(g, c, c.getWidth()/2.0 - 165 + i*68, 52 + Math.abs(i - 2)*13, 58); }
      Look.centered(g, "Give your files a new face", Look.font(17, true), Color.white, 10, 158, c.getWidth() - 20);
    }));
    var steps= List.of("symbol/cursor", "Click a card", "Each card is a type of file. You can select many of them.", "symbol/photo_editor", "Choose a picture and a program", "Or drag a picture on a card. Nothing changes yet.", "symbol/sparkles", "Make it real", "Only the icon and the program change.", "symbol/undo", "Not happy? Put it back", "This program remembers how it was before.");
    for (int i= 0; i < steps.size(); i += 3){
      var n= i;
      shop.add(Ui.painted(10, 58, (g, c) -> {
        Pic.of(steps.get(n)).paint(g, c, 10, 9, 38);
        Look.text(g, steps.get(n + 1), Look.font(14, true), Look.t.ink(), 62, 26, c.getWidth() - 66);
        Look.text(g, steps.get(n + 2), Look.font(12, false), Look.t.soft(), 62, 44, c.getWidth() - 66);
      }));
    }
  }
  private static void sky(Graphics2D g, double w, double h){
    g.setClip(Look.round(0, 0, w, h, 14));
    g.setPaint(new GradientPaint(0, 0, new Color(0x3B7BEA), (float)w, (float)h, new Color(0x7A4BD8)));
    g.fill(Look.round(0, 0, w, h, 14));
    g.setColor(new Color(255, 255, 255, 26));
    g.fill(new java.awt.geom.Ellipse2D.Double(w*0.55, -h*0.7, w*0.8, h*1.5));
    g.setColor(new Color(20, 20, 90, 40));
    g.fill(new java.awt.geom.Ellipse2D.Double(-w*0.3, h*0.55, w*0.9, h));
    g.setClip(null);
  }
  private void locked(String extension){
    shop.add(Ui.painted(10, 190, (g, c) -> {
      sky(g, c.getWidth(), 190);
      Pic.type(extension).paint(g, c, c.getWidth()/2.0 - 48, 26, 96);
      Pic.of("symbol/lock").paint(g, c, c.getWidth()/2.0 + 24, 84, 44);
      Look.centered(g, "."+extension, Look.font(17, true), Color.white, 10, 160, c.getWidth() - 20);
    }));
    shop.add(Ui.label("This type is locked", 17, true, Look.t.ink()));
    shop.add(Ui.words("Some files start programs, and some belong to the browser or to the office programs. The computer can stop working well when these change, so this program never touches them.", 14, Look.t.soft()));
    shop.add(Ui.words("You can still choose their program in the settings of your computer.", 14, Look.t.soft()));
  }
  private void bench(List<String> types){
    var one= types.getFirst();
    var first= changeOf(one);
    if (frame.getHeight() >= 700){ shop.add(Ui.painted(10, frame.getHeight() < 800 ? 104 : 148, (g, c) -> scene(g, c, types))); }
    var known= openingNow(one);
    var same= types.stream().map(this::openingNow).distinct().count() == 1;
    var trouble= known.flatMap(Model::trouble);
    var before= Optional.ofNullable(model.openings.get(one));
    var other= state.pending.containsKey(one) && known.isPresent() && !known.equals(before);
    shop.add(new Ui.Tap(10, 54, (g, t, hot) -> {
      Look.card(g, 1, 1, t.getWidth() - 2, t.getHeight() - 2, 12, hot ? Look.mix(Look.t.card(), Look.t.accent(), 0.08) : Look.t.raised(), 0);
      if (same){ known.ifPresentOrElse(o -> Pic.program(o.program()).paint(g, t, 12, 11, 32), () -> Pic.of("symbol/window").paint(g, t, 12, 11, 32)); }
      Look.text(g, !same ? "Different programs" : known.map(o -> model.programName(o.program())).orElse("Choose a program"), Look.font(14, true), Look.t.ink(), 56, 24, t.getWidth() - 140);
      Look.text(g, trouble.isPresent() ? "can not be kept, choose another one" : other && same ? "will open them; now: "+before.map(o -> model.programName(o.program())).orElse("no program") : "opens "+(types.size() == 1 ? "these files" : "them")+" on a double click", Look.font(12, false), trouble.isPresent() ? Look.t.bad() : other && same ? Look.t.warmText() : Look.t.soft(), 56, 41, t.getWidth() - 140);
      Look.text(g, "Change", Look.font(12.5, true), Look.t.accent(), t.getWidth() - 62, 32, 60);
    }, () -> program(types)));
    var sample= first.picture().orElseGet(() -> Picture.suggested(one, 1).getFirst().file());
    var dresses= Flex.row(5);
    Stream.of(Dress.values()).forEach(d -> dresses.add(Flex.grow(new Ui.Tap(66, 68, (g, t, hot) -> {
      var on= first.dress() == d && first.picture().isPresent();
      Look.card(g, 1, 1, t.getWidth() - 2, t.getHeight() - 2, 11, on ? Look.mix(Look.t.card(), Look.t.accent(), 0.14) : hot ? Look.mix(Look.t.card(), Look.t.accent(), 0.06) : Look.t.card(), 0);
      if (on){ Look.outline(g, 1, 1, t.getWidth() - 2, t.getHeight() - 2, 11, Look.t.accent(), 2); }
      Pic.dressed(sample, d, one).paint(g, t, (t.getWidth() - 40)/2.0, 6, 40, first.picture().isPresent() ? 1f : 0.55f);
      Look.centered(g, d.title, Look.font(12, on), Look.t.soft(), 2, 60, t.getWidth() - 4);
    }, () -> change(types, c -> c.picture().isPresent() ? c.dressed(d) : c.pictured(Picture.suggested(c.extension(), 1).getFirst().file()).dressed(d))))));
    shop.add(dresses);
    shop.add(Flex.row(6, Flex.grow(pictures), new Ui.Btn("Surprise me", Pic.of("game/dice"), Ui.Kind.soft, () -> surprise(types))));
    shop.add(groups);
    shop.add(Flex.grow(Flex.sized(Ui.scroll(palette), 10, 10)));
    var last= Flex.row(6, Flex.grow(new Ui.Btn("My own picture", Pic.of("document/folder_open"), Ui.Kind.ghost, () -> Desk.here.chosenPicture(frame).ifPresent(p -> own(types, p)))));
    if (types.stream().anyMatch(state.pending::containsKey)){ last.add(Flex.grow(new Ui.Btn("Cancel this change", Pic.of("symbol/remove"), Ui.Kind.ghost, () -> forget(types)))); }
    else if (model.changes().containsAll(types)){ last.add(Flex.grow(back("Put it back", Ui.Kind.ghost, types))); }
    else if (types.size() == 1 && model.files.containsKey(one)){ last.add(Flex.grow(new Ui.Btn("Try one", Pic.of("symbol/play"), Ui.Kind.ghost, () -> Desk.here.open(model.files.get(one).example())))); }
    shop.add(last);
    palettes();
  }
  private void scene(Graphics2D g, JComponent c, List<String> types){
    double w= c.getWidth();
    sky(g, w, c.getHeight());
    if (c.getHeight() < 148){ g.translate(0, -8); }
    var small= c.getHeight() < 148 ? 60 : 88;
    var one= types.getFirst();
    if (types.size() > 1){
      var shown= types.stream().limit(9).toList();
      var step= Math.min(58, (w - 90)/Math.max(1, shown.size() - 1));
      for (int i= 0; i < shown.size(); i += 1){ now(shown.get(i)).paint(g, c, (w - step*(shown.size() - 1))/2 - 30 + i*step, 20 + (i%2)*8, small == 88 ? 60 : 48); }
      Look.centered(g, types.size()+" types of files", Look.font(16, true), Color.white, 10, small + 38, w - 20);
      return;
    }
    var change= state.pending.containsKey(one);
    var x= change ? w - 194 : (w - 104)/2;
    if (change){
      Pic.type(one).paint(g, c, 16, 32, 52, 0.85f);
      Pic.of("symbol/forward").paint(g, c, 78, 46, 26);
    }
    now(one).paint(g, c, x - small/2.0, 14, small);
    var name= Optional.ofNullable(model.files.get(one)).map(f -> f.example().getFileName().toString()).filter(n -> n.length() < 22).orElse("example."+one);
    Look.centered(g, name, Look.font(13, true), Color.white, x - 78, small + 31, 156);
    Look.centered(g, Types.name(one), Look.font(11.5, false), new Color(255, 255, 255, 200), x - 78, small + 47, 156);
    g.setColor(new Color(255, 255, 255, 235));
    var left= w - 104.0;
    g.fill(Look.round(left, 16, 92, small + 28, 10));
    var ink= new Color(0x33415C);
    for (int i= 0; i < (small == 88 ? 4 : 3); i += 1){
      var size= i == 0 ? 32 : 16;
      now(one).paint(g, c, left + 8, i == 0 ? 24 : 44 + i*22, size);
      g.setColor(new Color(0xD5DCEA));
      if (i > 0){ g.fill(Look.round(left + 30, 49 + i*22, 50 - i*6, 6, 3)); }
      else{ Look.text(g, "."+one, Look.font(12, true), ink, left + 44, 45, 46); }
    }
  }
  private void own(List<String> types, Path picture){
    try{
      var file= Library.squared(picture);
      change(types, c -> c.pictured(file));
    }
    catch (Failed e){ told("This picture does not work", e.getMessage()); }
  }
  private void told(String title, String text){ stage.open(Dialogs.told("symbol/face_sad", title, text, new Ui.Btn("Close", null, Ui.Kind.primary, stage::close)), 500, 250, () -> {}); }
  private void program(List<String> types){
    var one= types.size() == 1 ? types.getFirst() : "";
    stage.open(new ProgramPicker(frame, model, types.getFirst(), o -> {
      stage.close();
      change(types, c -> c.opened(o));
    }).view(stage::close), 760, 620, () -> {});
  }
  private void surprise(List<String> types){
    if (types.size() > 1 && group.equals("suggested") && pictures.getText().isEmpty()){ themed(types, "suggested"); return; }
    spread(types, palette.items().size() < 2 ? Picture.all : palette.items());
  }
  private void spread(List<String> types, List<Picture> pictures){
    var from= new ArrayList<>(pictures);
    Collections.shuffle(from);
    state.done = List.of();
    for (int i= 0; i < types.size(); i += 1){ state.pending.put(types.get(i), changeOf(types.get(i)).pictured(from.get(i%from.size()).file())); }
    refresh();
  }
  private void themed(List<String> types, String theme){
    if (!theme.equals("suggested")){ spread(types, IconPicker.of(theme, "")); return; }
    var used= new HashSet<Picture>();
    state.done = List.of();
    for (var t : types){
      var all= new ArrayList<>(Picture.suggested(t, 8));
      Collections.shuffle(all);
      var picture= all.stream().filter(used::add).findFirst().orElse(all.getFirst());
      state.pending.put(t, changeOf(t).pictured(picture.file()));
    }
    refresh();
  }
  private void themes(List<String> types){
    var themes= new Listed<String>(230, 118, true, false, (g, name, c) -> {
      Look.card(g, 5, 5, c.w() - 10, c.h() - 10, 14, c.hot() ? Look.mix(Look.t.card(), Look.t.accent(), 0.12) : Look.t.raised(), c.hot() ? 5 : 2);
      var some= IconPicker.of(name, types.getFirst());
      var step= (c.w() - 40)/4;
      for (int i= 0; i < 4; i += 1){ some.get(name.equals("suggested") ? i : (i*some.size()/4 + 3)%some.size()).pic().paint(g, c.where(), 20 + i*step + (step - 44)/2, 18 + i%2*7, 44); }
      Look.centered(g, name.equals("suggested") ? "What fits best" : name.equals("all") ? "A wild mix" : IconPicker.named(name), Look.font(14, true), Look.t.ink(), 10, 96, c.w() - 20);
    }).filled(200);
    themes.show(IconPicker.groups);
    themes.onOpen(t -> {
      stage.close();
      themed(types, t);
    }, 1);
    var head= Flex.row(12, Flex.grow(Flex.col(2, Ui.label("Dress all", 20, true, Look.t.ink()), Ui.label(types.size()+" types of files get new pictures. Nothing is real until you say so.", 13, false, Look.t.soft()))), new Ui.Btn("Cancel", null, Ui.Kind.ghost, stage::close));
    stage.open(Flex.padded(Flex.col(12, head, Flex.grow(Flex.sized(Ui.scroll(themes), 10, 10))), 22, 24, 20, 24), 760, 620, () -> {});
  }
  private void forget(List<String> types){
    types.forEach(state.pending::remove);
    refresh();
  }
  private void bar(){
    bar.removeAll();
    if (!state.pending.isEmpty()){ ready(); }
    else if (!state.done.isEmpty()){ happy(); }
    rising.start();
    bar.repaint();
  }
  private void rise(){
    var goal= bar.getComponentCount() == 0 ? 0 : 76;
    high += Integer.signum(goal - high)*Math.min(10, Math.abs(goal - high));
    if (high == goal){ rising.stop(); }
    Flex.sized(bar, 10, high);
    bar.revalidate();
  }
  private void ready(){
    var list= List.copyOf(state.pending.values());
    var open= list.stream().filter(c -> c.opening().isEmpty()).toList();
    var text= open.isEmpty() ? (list.size() == 1 ? "1 change ready" : list.size()+" changes ready") : "."+open.getFirst().extension()+" needs a program";
    var shown= (open.isEmpty() ? list : open.subList(0, 1)).stream().limit(4).toList();
    var faces= Ui.painted(50 + 30*(shown.size() - 1), 48, (g, c) -> {
      for (int i= shown.size() - 1; i >= 0; i -= 1){ shown.get(i).pic().paint(g, c, i*30, 4, 40); }
    });
    var go= new Ui.Btn("Make it real", Pic.of("symbol/sparkles"), Ui.Kind.primary, () -> make(list));
    go.setEnabled(open.isEmpty() && model.busy == 0);
    if (model.busy > 0){ text = "Working ..."; }
    var inside= Flex.row(12, faces, Flex.grow(Ui.label(text, 15, true, Look.t.ink())));
    if (!open.isEmpty()){ inside.add(new Ui.Btn("Choose it", Pic.of("symbol/window"), Ui.Kind.soft, () -> program(open.stream().map(Change::extension).toList()))); }
    else if (wall.getWidth() > 400){ inside.add(new Ui.Btn("Cancel "+(list.size() == 1 ? "it" : "all"), null, Ui.Kind.ghost, () -> forget(List.copyOf(state.pending.keySet())))); }
    inside.add(go);
    bar.add(Flex.grow(Ui.card(16, 6, Flex.padded(inside, 8, 16, 8, 12))));
  }
  private void happy(){
    var text= state.done.size() == 1 ? "Done! Your ."+state.done.getFirst()+" files changed." : "Done! "+state.done.size()+" types of files changed.";
    var types= state.done;
    var inside= Flex.row(12, Flex.sized(Ui.painted(40, 40, (g, c) -> Pic.of("symbol/ok").paint(g, c, 0, 0, 40)), 44, 44), Flex.grow(Ui.label(text, 15, true, Look.t.good())), back("Put back", Ui.Kind.soft, types), new Ui.Btn("Great", null, Ui.Kind.primary, () -> {
      state.done = List.of();
      bar();
    }));
    bar.add(Flex.grow(Ui.card(16, 6, Flex.padded(inside, 8, 16, 8, 12))));
  }
  private void make(List<Change> list){
    model.ask = o -> Dialogs.asked(stage, model, o);
    var none= List.<Change>of();
    model.set("setExtensions(familyId(\""+Library.mine+"\"), "+list.stream().map(c -> "."+c.extension()).toList()+")", Library.mine, state.asking ? none : list, state.asking ? list : none, failure -> {
      if (failure.isPresent()){ sad(failure.get()); return; }
      list.forEach(c -> state.pending.remove(c.extension()));
      state.done = list.stream().map(Change::extension).toList();
      refresh();
      effects.party(list.stream().map(c -> now(c.extension())).toList());
    });
  }
  private void putBack(List<String> types){
    model.putBack(types, failure -> {
      state.done = List.of();
      if (failure.isPresent()){ sad(failure.get()); }
      refresh();
    });
  }
  private void sad(RuntimeException e){
    if (e instanceof Failed f && f.error.equals("Refused")){ return; }
    told("This did not work", e instanceof Failed ? e.getMessage() : "The computer answered in an unexpected way: "+e);
  }
  private void dropped(List<Path> files, Point where, JComponent view){
    var card= wall.item(SwingUtilities.convertPoint(view, where, wall));
    var first= Desk.here.pickable(files.getFirst());
    var isProgram= Desk.here.isProgram(first);
    var onShop= SwingUtilities.isDescendingFrom(view.findComponentAt(where), shop) && !chosen().isEmpty();
    if (isProgram || isPicture(first) && (onShop || card != null)){
      if (card != null && !wall.isSelectedIndex(wall.items().indexOf(card))){ wall.setSelectedIndex(wall.items().indexOf(card)); }
      if (chosen().isEmpty() && isProgram){ told("Drop the program on a card", "Then this program opens these files."); }
      if (chosen().isEmpty()){ return; }
      if (!isProgram){ own(chosen(), first); return; }
      Desk.here.trouble(first).ifPresentOrElse(t -> told("This program does not work here", t), () -> change(chosen(), c -> c.opened(new Opening(first, Optional.empty()))));
      return;
    }
    var types= files.stream().filter(Files::isRegularFile).map(Types::extension).filter(e -> e.matches("[a-z0-9]+")).distinct().toList();
    if (types.isEmpty()){ told("This has no type", "Folders, and files without a dot in the name, have no type. Drop another file here to see the card of its type."); return; }
    types.forEach(t -> {
      state.dropped.remove(t);
      state.dropped.addFirst(t);
    });
    menu.setSelectedIndex(0);
    find.setText("");
    refresh();
    wall.setSelectedIndices(types.stream().mapToInt(t -> wall.items().indexOf(t)).filter(i -> i >= 0).toArray());
    wall.scrollRectToVisible(new java.awt.Rectangle(0, 0, 1, 1));
  }
  private final class Dropping extends DropTargetAdapter{
    private final JComponent view;
    Dropping(JComponent view){ this.view = view; }
    @SuppressWarnings("unchecked") @Override public void drop(DropTargetDropEvent e){
      e.acceptDrop(DnDConstants.ACTION_COPY);
      try{
        if (!e.isDataFlavorSupported(DataFlavor.javaFileListFlavor)){ e.dropComplete(false); return; }
        var files= (List<File>)e.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
        e.dropComplete(true);
        dropped(files.stream().map(File::toPath).toList(), e.getLocation(), view);
      }
      catch (UnsupportedFlavorException | IOException x){ throw new UncheckedIOException(new IOException(x)); }
    }
  }
  private final class Carrying extends MouseAdapter{
    private Picture picture;
    private Point from;
    private boolean moving;
    @Override public void mousePressed(MouseEvent e){
      picture = palette.item(e.getPoint());
      from = e.getPoint();
      moving = false;
    }
    @Override public void mouseDragged(MouseEvent e){
      if (picture == null || !moving && from.distance(e.getPoint()) < 6){ return; }
      moving = true;
      effects.carry(picture.pic(), SwingUtilities.convertPoint(palette, e.getPoint(), effects.getParent()));
      wall.lit(wall.item(SwingUtilities.convertPoint(palette, e.getPoint(), wall)));
    }
    @Override public void mouseReleased(MouseEvent e){
      if (!moving){ return; }
      moving = false;
      effects.drop();
      wall.lit(null);
      var type= wall.item(SwingUtilities.convertPoint(palette, e.getPoint(), wall));
      if (type == null || isReserved(type)){ return; }
      var file= picture.file();
      wall.setSelectedIndex(wall.items().indexOf(type));
      change(List.of(type), c -> c.pictured(file));
    }
  }
}
