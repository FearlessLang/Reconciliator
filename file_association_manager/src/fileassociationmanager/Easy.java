package fileassociationmanager;

import java.awt.Color;
import java.awt.EventQueue;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.awt.dnd.DnDConstants;
import java.awt.dnd.DropTarget;
import java.awt.dnd.DropTargetAdapter;
import java.awt.dnd.DropTargetDragEvent;
import java.awt.dnd.DropTargetDropEvent;
import java.awt.dnd.DropTargetEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;


final class Easy{
  static final class State{
    final Map<String,Change> pending= new LinkedHashMap<>();
    final List<String> dropped= new ArrayList<>();
    final Set<String> themed= new HashSet<>();
    final Map<String,Path> worn= new HashMap<>();
    int shelf;
    boolean rare;
    boolean locked;
    boolean asking= true;
    List<Change> done= List.of();
    Map<String,Change> forgotten= Map.of();
    int back;
    void fresh(){
      done = List.of();
      forgotten = Map.of();
      back = 0;
    }
    List<String> chosen= List.of();
    List<String> dressing= List.of();
    String text= "";
    String words= "";
    String group= "suggested";
  }
  private record Flip(long start, Pic old){}
  private record Shelf(String name, String picture, Supplier<List<String>> types){}
  private static final List<String> common= List.of("jpg", "png", "gif", "mp3", "mp4", "txt", "zip", "csv", "epub", "svg", "wav", "mov", "mkv", "webp", "heic", "m4a", "psd", "rar", "avi", "bmp", "ico", "7z", "ttf", "ics", "md", "json", "tif", "flac", "srt", "stl");
  private final JFrame frame;
  private final Stage stage;
  private final Effects effects;
  private final Model model;
  private final State state;
  private final List<Shelf> shelves= new ArrayList<>();
  private final Listed<Shelf> menu= new Listed<>(0, 40, false, false, this::shelf);
  private final Listed<String> wall= new Listed<String>(150, 182, true, true, this::card);
  private final Listed<Picture> palette= new Listed<Picture>(66, 66, true, false, Easy::picture).filled(62).tips(Picture::title).pointed(this::peek);
  private final Listed<String> groups= new Listed<String>(38, 34, true, false, this::group).filled(38).tips(IconPicker::named).pointed(n -> named(Optional.ofNullable(n)));
  private final javax.swing.JLabel groupName= Ui.label(" ", 12.5, true, Look.t.soft());
  private final Listed<String> themes= new Listed<String>(130, 96, true, false, this::theme).filled(118).pointed(this::preview);
  private final javax.swing.JScrollPane themeRoom= Ui.scroll(themes);
  private final Ui.Field find= new Ui.Field("", "png, music, paint ...", Pic.of("symbol/search"), t -> {
    state().text = t;
    walls();
  });
  private final Ui.Field pictures= new Ui.Field("", "Find: cat, rocket ...", Pic.of("symbol/search"), t -> {
    state().words = t;
    palettes();
  });
  private final javax.swing.JScrollPane room= Ui.scroll(palette);
  private final javax.swing.JLabel title= Ui.label("", 26, true, Look.t.ink());
  private final javax.swing.JLabel hint= Ui.label("", 13, false, Look.t.soft());
  private final JPanel shop= Flex.col(10);
  private final JPanel bar= Flex.row(12);
  private final JPanel headButtons= Flex.row(6);
  private Shelf shelf;
  private Map<String,Picture> peeked= Map.of();
  private String previewed;
  private final Map<String,Flip> flips= new HashMap<>();
  private final javax.swing.Timer flipping= new javax.swing.Timer(15, _ -> flip());
  private Map<Shelf,Integer> counts= Map.of();
  private List<String> waiting= List.of();
  private List<String> kept= List.of();
  private int high;
  private final javax.swing.Timer rising= new javax.swing.Timer(12, _ -> rise());
  private State state(){ return state; }
  Easy(JFrame frame, Stage stage, Effects effects, Model model, State state){
    this.state = state;
    this.frame = frame;
    this.stage = stage;
    this.effects = effects;
    this.model = model;
    shelves.add(new Shelf("For you", "symbol/heart", this::mostUsed));
    shelves.add(new Shelf("My changes", "symbol/sparkles", () -> Stream.concat(state.pending.keySet().stream(), model.changes().stream()).distinct().toList()));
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
      wall.top();
    });
    groups.show(IconPicker.groups);
    groups.setSelectedIndex(IconPicker.groups.indexOf(state.group));
    groups.onChoice(l -> {
      if (l.isEmpty()){ return; }
      state.group = l.getFirst();
      pictures.setText("");
      palettes();
    });
    wall.filled(isNarrow() ? 112 : 146).onChoice(l -> {
      state.chosen = l;
      if (!l.isEmpty()){ state.dressing = List.of(); }
      shop();
    });
    palette.blank("symbol/search", IconPicker.nothing);
    palette.onOpen(p -> change(chosen(), c -> c.pictured(p.file())), 1);
    pictures.addActionListener(_ -> palette.items().stream().limit(pictures.getText().isBlank() ? 0 : 1).forEach(p -> change(chosen(), c -> c.pictured(p.file()))));
    themes.show(IconPicker.groups);
    themes.onChoice(l -> l.forEach(this::preview)).onOpen(n -> {
      preview(n);
      wear(peeked);
    }, 1);
    var carrying= new Carrying();
    palette.addMouseListener(carrying);
    palette.addMouseMotionListener(carrying);
  }
  private boolean isNarrow(){ return frame.getWidth() < 1120; }
  private boolean isLow(){ return frame.getHeight() < 620; }
  JPanel view(){
    var ask= new Ui.Switch("Confirm programs", state.asking, on -> state.asking = on);
    ask.setToolTipText("Ask before another program opens your files");
    var line= Ui.painted(10, 9, (g, c) -> {
      g.setColor(Look.t.line());
      g.fill(Look.round(4, 2, c.getWidth() - 8, 1, 0));
    });
    var options= Flex.col(4, line, new Ui.Switch("Show all types", state.rare, on -> {
      state.rare = on;
      refresh();
    }), new Ui.Switch("Show locked types", state.locked, on -> {
      state.locked = on;
      refresh();
    }), ask);
    var left= Flex.padded(Flex.col(8, find, Flex.grow(Flex.sized(Ui.scroll(menu), 10, 10)), options), 12, 10, 12, 10);
    var head= Flex.padded(Flex.col(0, Flex.row(12, Flex.grow(Flex.sized(title, 10, 38)), headButtons), hint), 0, 7, 0, 20);
    var middle= Flex.padded(Flex.col(8, head, Flex.grow(Flex.sized(Ui.scroll(wall), 10, 10))), 14, 14, 8, 8);
    var centre= Flex.tall(Flex.grow(Flex.col(0, Flex.grow(Ui.card(16, 6, middle)), bar)));
    var right= Flex.tall(Flex.sized(Ui.card(16, 6, Flex.padded(shop, 14, 14, 10, 14)), isNarrow() ? 306 : 404, 10));
    var res= Flex.padded(Flex.row(4, Flex.tall(Flex.sized(Ui.card(16, 6, left), isNarrow() ? 194 : 216, 10)), centre, right), 0, 12, 12, 12);
    new DropTarget(res, DnDConstants.ACTION_COPY, new Dropping(res));
    var chosen= state.chosen;
    find.setText(state.text);
    pictures.setText(state.words);
    refresh();
    high = goal();
    Flex.sized(bar, 10, high);
    wall.choose(chosen);
    return res;
  }
  void refresh(){
    state.pending.replaceAll((e, c) -> c.opening().isPresent() ? c : new Change(e, opening(e), c.picture(), c.dress()));
    waiting = model.waiting(Library.mine).stream().map(a -> a.extension().name()).toList();
    kept = model.changes();
    counts = shelves.stream().collect(Collectors.toMap(s -> s, s -> s.types().get().size()));
    walls();
    shop();
    bar();
    menu.repaint();
  }
  private boolean isKnown(String extension){ return Types.types.containsKey(extension) || model.byExtension.containsKey(extension) || model.files.containsKey(extension); }
  private boolean isShown(String extension){
    if (Types.isReserved(extension)){ return state.locked; }
    return state.rare || common.contains(extension) || Types.types.containsKey(extension) && model.byExtension.containsKey(extension) || model.files.containsKey(extension) || state.pending.containsKey(extension) || state.dropped.contains(extension);
  }
  private List<String> mostUsed(){
    var found= model.files.entrySet().stream().filter(e -> Types.types.containsKey(e.getKey()) || e.getValue().count() > 2 && !e.getKey().isEmpty()).sorted(Comparator.comparingInt(e -> -e.getValue().count())).map(Map.Entry::getKey);
    return Stream.of(state.dropped.stream(), found, common.stream(), state.pending.keySet().stream()).flatMap(s -> s).distinct().filter(e -> !Types.isReserved(e) || state.locked || state.dropped.contains(e)).limit(state.rare ? 200 : 40).toList();
  }
  private List<String> ofKind(Types.Kind kind){
    return everything().filter(e -> Types.kind(e) == kind).filter(this::isShown).toList();
  }
  private Stream<String> everything(){ return Stream.of(Types.types.keySet().stream(), model.byExtension.keySet().stream().sorted(), model.files.keySet().stream().filter(e -> !e.isEmpty()).sorted(), state.dropped.stream()).flatMap(s -> s).distinct(); }
  private void walls(){
    var text= find.getText().strip().toLowerCase(Locale.ROOT).replaceFirst("^[.]", "");
    if (!text.isEmpty()){ menu.clearSelection(); }
    else if (menu.isSelectionEmpty()){ menu.setSelectedIndex(state.shelf); }
    var list= new ArrayList<>(text.isEmpty() ? shelf.types().get() : everything().filter(e -> found(e, text)).sorted(Comparator.comparing((String e) -> !e.startsWith(text)).thenComparing(e -> !isShown(e))).limit(120).toList());
    var nothing= list.isEmpty() && !text.isEmpty();
    if (nothing && text.matches("[a-z0-9]+")){ list.add(text); }
    var mine= shelf == shelves.get(1) && text.isEmpty();
    var previews= List.of("Pictures", "Videos").contains(shelf.name()) && text.isEmpty();
    var hidden= state.locked || !text.isEmpty() ? 0 : (int)everything().filter(e -> Types.isReserved(e) && Types.kind(e).name().equals(shelf.name()) && Types.types.containsKey(e)).count();
    var blank= mine ? "Nothing yet\nWhat you change appears here, and you can put it back." : !text.isEmpty() ? "Nothing has this name\nDrop one of your files here instead." : hidden > 0 ? "These types are locked\nThe switch \"Show locked types\" shows them." : "This computer has no such files\nThe switch \"Show all types\" shows them.";
    wall.blank(mine ? "symbol/sparkles" : "symbol/search", blank);
    wall.show(list);
    title.setText(text.isEmpty() ? shelf.name() : nothing ? list.isEmpty() ? "Nothing is called \""+text+"\"" : "A new type: ."+text : "Found: "+list.size());
    hint.setText(nothing ? list.isEmpty() ? "" : "Nothing here knows it yet. Dress it, and your files get a face." : hidden > 0 && !list.isEmpty() ? hidden+" more types are locked. A switch at the left shows them." : list.isEmpty() ? "" : list.stream().allMatch(Types::isReserved) ? "These types are locked. Click a card to read why." : mine ? "Put everything back before you delete this program." : previews ? "Big icons can show the content of a file. Lists show your picture." : "Click a card, or drag a picture on it.");
    var open= list.stream().filter(e -> !Types.isReserved(e)).toList();
    if (!state.dressing.isEmpty()){ state.dressing = mine ? List.of() : open; }
    headButtons.removeAll();
    var undone= mine ? model.changes() : List.<String>of();
    var late= undone.stream().filter(waiting::contains).toList();
    if (!late.isEmpty()){ headButtons.add(new Ui.Btn("Finish "+late.size(), Pic.of("symbol/sparkles"), Ui.Kind.primary, () -> confirm(late)).tip("Windows still uses something else for these types")); }
    if (!undone.isEmpty()){ headButtons.add(back("Put everything back", () -> all(undone))); }
    if (!mine && !open.isEmpty()){
      if (frame.getWidth() >= 1000){ headButtons.add(new Ui.Btn("Select all", null, Ui.Kind.soft, () -> wall.setSelectionInterval(0, list.size() - 1))); }
      headButtons.add(new Ui.Btn("Dress all", Pic.of("object/theater_masks"), Ui.Kind.soft, () -> themes(open)));
    }
    headButtons.revalidate();
    if (wall.getSelectedValuesList().isEmpty()){ shop(); }
  }
  private void all(List<String> types){
    var one= types.size() == 1;
    stage.open(Dialogs.told("symbol/undo", one ? "Put ."+types.getFirst()+" back?" : "Put "+types.size()+" types back?", "Your files look and open again as they did before. This program forgets the pictures you chose for them.", new Ui.Btn("Keep my pictures", null, Ui.Kind.soft, stage::close), new Ui.Btn(one ? "Put it back" : "Put them back", null, Ui.Kind.primary, () -> {
      stage.close();
      putBack(types);
    })), 500, 0, () -> {});
  }
  private Ui.Btn back(String text, Runnable action){
    var res= new Ui.Btn(text, Pic.of("symbol/undo"), Ui.Kind.soft, action);
    res.setEnabled(model.busy == 0);
    return res;
  }
  private static boolean isPicture(Path file){ return List.of("png", "svg", "jpg", "jpeg", "gif", "bmp", "ico", "tif", "tiff").contains(Types.extension(file)); }
  private boolean found(String extension, String text){ return extension.startsWith(text) || text.length() > 1 && (Types.name(extension)+" "+Types.kind(extension).name()+" "+openingNow(extension).map(model::programName).orElse("")).toLowerCase(Locale.ROOT).contains(text); }
  private void palettes(){
    var text= pictures.getText().strip();
    var type= chosen().isEmpty() ? "png" : chosen().getFirst();
    var list= !text.isEmpty() ? Picture.searched(text) : IconPicker.of(state.group, type);
    if (!list.equals(palette.items())){
      palette.show(list);
      palette.top();
    }
    groups.repaint();
    named(Optional.empty());
  }
  private void named(Optional<String> group){ groupName.setText(group.isPresent() || pictures.getText().isBlank() ? IconPicker.named(group.orElse(state.group)) : "Found: "+palette.items().size()); }
  private List<String> chosen(){ return wall.getSelectedValuesList().stream().filter(e -> !Types.isReserved(e)).toList(); }
  private Change changeOf(String extension){ return state.pending.getOrDefault(extension, new Change(extension, opening(extension), Optional.empty(), Dress.plain)); }
  private Optional<Opening> opening(String extension){ return Optional.ofNullable(model.usable.get(extension)).or(() -> Ranking.best(model.programs, List.of(extension)).stream().filter(p -> Ranking.fit(p, extension) >= 50).findFirst().map(p -> new Opening(p.path(), Optional.empty()))); }
  private void change(List<String> extensions, UnaryOperator<Change> how){
    state.fresh();
    extensions.forEach(e -> {
      var old= changeOf(e);
      var now= how.apply(old);
      var isSame= now.picture().equals(old.picture()) && now.dress() == old.dress();
      if (!isSame){
        flip(e, 0);
        state.themed.remove(e);
      }
      state.pending.put(e, now);
    });
    model.changed();
  }
  private void flip(String extension, double wait){
    if (Look.still){ return; }
    flips.put(extension, new Flip(System.nanoTime() + (long)(wait*1e6), now(extension)));
    flipping.start();
  }
  private void flip(){
    flips.values().removeIf(f -> System.nanoTime() - f.start() > 320_000_000L);
    if (flips.isEmpty()){ flipping.stop(); }
    wall.repaint();
  }
  private double wait(String extension){
    var i= wall.items().indexOf(extension);
    if (i < 0){ return 0; }
    var cell= wall.getCellBounds(i, i);
    var seen= wall.getVisibleRect();
    return Math.min(420, Math.hypot(seen.getMaxX() - cell.getCenterX(), seen.y - cell.getCenterY())/2);
  }
  private void peek(Picture p){ peek(p == null ? Map.of() : chosen().stream().collect(Collectors.toMap(e -> e, _ -> p))); }
  private void preview(String theme){
    if (theme != null && theme.equals(previewed) && !peeked.isEmpty()){ return; }
    previewed = theme;
    peek(theme == null ? Map.of() : themed(state.dressing, theme));
  }
  private void peek(Map<String,Picture> pictures){
    peeked = pictures;
    wall.repaint();
    shop.repaint();
  }
  private Path sample(String extension){ return Optional.ofNullable(state.worn.get(extension)).filter(Files::exists).orElseGet(() -> Picture.suggested(extension, 1).getFirst().file()); }
  private List<String> loose(List<String> types){ return types.stream().filter(e -> !state.pending.containsKey(e) || state.pending.get(e).picture().isEmpty() || state.themed.contains(e)).toList(); }
  private Pic now(String extension){
    if (peeked.containsKey(extension)){ return Pic.dressed(peeked.get(extension).file(), state.pending.containsKey(extension) ? state.pending.get(extension).dress() : Dress.plain, extension); }
    return state.pending.containsKey(extension) ? state.pending.get(extension).pic() : Pic.type(extension);
  }
  private Optional<Opening> openingNow(String extension){ return state.pending.containsKey(extension) ? state.pending.get(extension).opening() : Optional.ofNullable(model.openings.get(extension)); }
  private void shelf(Graphics2D g, Shelf s, Listed.Cell c){
    Expert.marked(g, c);
    Pic.of(s.picture()).paint(g, c.where(), 9, 8, 24);
    var count= counts.getOrDefault(s, 0);
    var end= count == 0 ? c.w() - 14 : Look.right(g, ""+count, Look.font(12, false), Look.t.faint(), c.w() - 14, 25);
    Look.text(g, s.name(), Look.font(13, c.chosen()), Look.t.ink(), 41, 25, end - 46);
  }
  private void card(Graphics2D g, String extension, Listed.Cell c){
    var change= state.pending.containsKey(extension);
    var reserved= Types.isReserved(extension);
    var lift= c.hot() ? 2 : 0;
    Look.card(g, 7, 7 - lift, c.w() - 14, c.h() - 14, 16, c.chosen() ? Look.mix(Look.t.raised(), Look.t.accent(), 0.10) : Look.t.raised(), c.hot() ? 7 : 3);
    var flip= flips.get(extension);
    var age= flip == null ? 1 : Math.clamp((System.nanoTime() - flip.start())/3.2e8, 0, 1);
    var turn= Math.cos(Math.PI*age);
    var now= now(extension);
    now.tint(c.where());
    var shown= turn > 0 ? flip.old() : now;
    var tint= shown.tint(c.where());
    g.setPaint(new GradientPaint(0, 7f - lift, Look.a(tint, reserved ? 0 : (int)(Math.abs(turn)*(Look.dark ? 74 : 88))), 0, 112f - lift, Look.a(tint, 0)));
    g.fill(Look.round(7, 7 - lift, c.w() - 14, c.h() - 14, 16));
    if (c.chosen() || c.hot()){ Look.outline(g, 7, 7 - lift, c.w() - 14, c.h() - 14, 16, c.chosen() ? Look.t.accent() : Look.a(Look.t.accent(), 130), c.chosen() ? 2.5 : 1.5); }
    var size= Math.min(c.w() - 40, c.hot() ? 90 : 84);
    shown.paint(g, c.where(), (c.w() - size)/2, 60 - size/2.0 - lift, size, reserved ? 0.45f : 1f, Math.abs(turn));
    Look.centered(g, isKnown(extension) ? Types.name(extension) : "A new type", Look.font(13.5, true), Look.t.ink(), 12, 122 - lift, c.w() - 24);
    Look.centered(g, "."+extension, Look.font(12.5, false), Look.t.soft(), 14, 138 - lift, c.w() - 28);
    if (reserved){ Pic.of("symbol/lock").paint(g, c.where(), c.w() - 40, 14 - lift, 22); }
    else if (change || waiting.contains(extension)){
      var badge= change ? 39 : 82;
      pill(g, change ? "new" : "not in use", c.w() - 14 - badge, 14 - lift, badge);
    }
    var opening= openingNow(extension);
    if (opening.isEmpty() && model.all.isEmpty()){
      g.setColor(Look.a(Look.t.faint(), 50));
      g.fill(Look.round(c.w()/2 - 38, 150 - lift, 76, 10, 5));
      return;
    }
    if (change && opening.isEmpty()){
      var wide= Math.min(c.w() - 28, 108);
      pill(g, "needs a program", (c.w() - wide)/2, 146 - lift, wide);
      return;
    }
    var gone= !change && model.gone.contains(extension);
    var name= gone ? "program is gone" : opening.map(model::programName).orElse("no program");
    var wide= Math.min(c.w() - 44, g.getFontMetrics(Look.able(Look.font(12, false), name)).stringWidth(name) + 1);
    var x= (c.w() - wide - 20)/2;
    opening.ifPresent(o -> Pic.program(o.program()).paint(g, c.where(), x, 148 - lift, 16));
    Look.text(g, name, Look.font(12, false), gone ? Look.t.bad() : opening.isPresent() ? Look.t.ink() : Look.t.faint(), opening.isPresent() ? x + 20 : x + 10, 160 - lift, wide + 1);
  }
  private static void pill(Graphics2D g, String text, double x, double y, double wide){
    g.setColor(Look.t.warm());
    g.fill(Look.round(x, y, wide, 19, 9.5));
    Look.centered(g, text, Look.font(12, true), Look.onWarm, x + 3, y + 14, wide - 6);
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
    Pic.of(IconPicker.faces(name).getFirst()).paint(g, c.where(), (c.w() - 26)/2, 4, 26);
  }
  private void shop(){ Focus.kept(shop, this::newShop); }
  private void newShop(){
    shop.removeAll();
    if (!peeked.isEmpty() && state.dressing.isEmpty()){ peek(Map.of()); }
    var all= wall.getSelectedValuesList();
    if (!state.dressing.isEmpty()){ dressing(); }
    else if (all.isEmpty()){ welcome(); }
    else if (chosen().isEmpty()){ locked(all.getFirst()); }
    else{ bench(chosen()); }
    shop.revalidate();
    shop.repaint();
  }
  private void dressing(){
    var done= new Ui.Btn("Done", null, Ui.Kind.soft, () -> {
      state.dressing = List.of();
      shop();
    });
    shop.add(Flex.row(8, Flex.grow(Ui.label("Dress all", 20, true, Look.t.ink())), done));
    shop.add(Ui.words((state.dressing.size() == 1 ? "1 type gets a new picture." : state.dressing.size()+" types get new pictures.")+" Try as many themes as you like: nothing is real until you say so.", 13, Look.t.soft()));
    shop.add(Flex.grow(Flex.sized(themeRoom, 10, 10)));
  }
  private void welcome(){
    var tall= frame.getHeight() >= 700;
    var sky= tall ? 150 : 104;
    shop.add(Ui.painted(10, sky, (g, c) -> {
      sky(g, c.getWidth(), sky);
      var show= List.of("animal/cat", "vehicle/rocket", "fantasy/dragon", "food/pizza", "nature/rainbow");
      var step= Math.min(66, (c.getWidth() - 30)/5);
      for (int i= 0; i < show.size(); i += 1){ Pic.of(show.get(i)).paint(g, c, (c.getWidth() - 5.0*step)/2 + i*step + (step - (tall ? 52 : 46))/2.0, (tall ? 26 : 8) + Math.abs(i - 2)*(tall ? 10 : 6), tall ? 52 : 46); }
      Look.centered(g, "Give your files a new face", Look.font(17, true), Color.white, 10, sky - (tall ? 18 : 14), c.getWidth() - 20);
    }));
    var types= loose(wall.items().stream().filter(e -> !Types.isReserved(e)).toList());
    if (!types.isEmpty() && shelf != shelves.get(1)){
      shop.add(Ui.label(types.size() == 1 ? "One click dresses ."+types.getFirst() : "One click dresses these "+types.size()+" types", 14, true, Look.t.ink()));
      for (var three : List.of(List.of("animal", "food", "fantasy"), List.of("vehicle", "suggested", "all"))){
        var row= Flex.row(8);
        three.forEach(n -> row.add(Flex.grow(theme(n, types))));
        shop.add(row);
      }
    }
    var changed= shelves.get(1).types().get();
    if (shelf == shelves.get(1) && !changed.isEmpty()){
      var pairs= new Listed<String>(0, 58, false, false, this::pair);
      pairs.show(changed);
      pairs.onOpen(t -> {
        wall.choose(List.of(t));
        wall.ensureIndexIsVisible(wall.getSelectedIndex());
      }, 1);
      shop.add(Ui.label("Before and now", 15, true, Look.t.ink()));
      shop.add(Flex.grow(Flex.sized(Ui.scroll(pairs), 10, 10)));
      return;
    }
    var steps= List.of("symbol/cursor", "Click a card", "It is a type of file. Ctrl chooses more.", "symbol/photo_editor", "Choose a picture and a program", "Or drag a picture on a card.", "symbol/sparkles", "Make it real", "The files themselves never change.", "symbol/undo", "Not happy? Put it back", "It remembers how it was.");
    shop.add(Flex.grow(Ui.painted(10, 10, (g, c) -> {
      for (int i= 0; i < Math.min(steps.size(), c.getHeight()/50*3); i += 3){
        Pic.of(steps.get(i)).paint(g, c, 8, 8, 32);
        Look.text(g, steps.get(i + 1), Look.font(13.5, true), Look.t.ink(), 52, 22, c.getWidth() - 54);
        Look.text(g, steps.get(i + 2), Look.font(12, false), Look.t.soft(), 52, 39, c.getWidth() - 54);
        g.translate(0, 50);
      }
    })));
  }
  private Ui.Tap theme(String name, List<String> types){
    var res= new Ui.Tap(80, 88, (g, t, hot) -> theme(g, name, types, new Listed.Cell(t.getWidth(), 88, false, hot, t)), () -> wear(peeked.isEmpty() ? themed(types, name) : peeked));
    res.getModel().addChangeListener(_ -> {
      var on= res.isShowing() && res.getModel().isRollover();
      if (on == peeked.isEmpty()){ peek(on ? themed(types, name) : Map.of()); }
    });
    return res;
  }
  private void pair(Graphics2D g, String extension, Listed.Cell c){
    Expert.marked(g, c);
    var isNew= state.pending.containsKey(extension);
    (isNew ? Pic.type(extension) : Pic.file(Before.face(extension))).paint(g, c.where(), 10, 8, 42);
    Pic.of("symbol/forward").paint(g, c.where(), 60, 19, 20);
    now(extension).paint(g, c.where(), 88, 8, 42);
    Look.text(g, "."+extension, Look.font(14, true), Look.t.ink(), 142, 26, c.w() - 150);
    Look.text(g, isNew ? "not real yet" : waiting.contains(extension) ? "not in use" : Types.name(extension), Look.font(12, false), isNew || waiting.contains(extension) ? Look.t.warmText() : Look.t.soft(), 142, 43, c.w() - 150);
  }
  private void theme(Graphics2D g, String name, Listed.Cell c){ theme(g, name, state.dressing, c); }
  private static void theme(Graphics2D g, String name, List<String> types, Listed.Cell c){
    var big= c.w() > 160;
    Look.card(g, 3, 3, c.w() - 6, c.h() - 8, 14, c.hot() ? Look.mix(Look.t.card(), Look.t.accent(), 0.12) : Look.t.raised(), c.hot() ? 5 : 2);
    var count= big ? 4 : 3;
    var size= big ? 36 : Math.min(34, (c.w() - 20)/3);
    var step= (c.w() - (big ? 28 : 16))/count;
    for (int i= 0; i < count; i += 1){ (name.equals("suggested") ? Picture.suggested(types.get(i%types.size()), count).get(i).pic() : Pic.of(IconPicker.faces(name).get(i))).paint(g, c.where(), (c.w() - step*count)/2 + i*step + (step - size)/2, 13 + i%2*6, size); }
    Look.centered(g, IconPicker.named(name), Look.font(big ? 13.5 : 12.5, true), Look.t.ink(), 6, c.h() - 17, c.w() - 12);
  }
  private static void sky(Graphics2D g, double w, double h){
    var room= new Area(Look.round(0, 0, w, h, 14));
    g.setPaint(new GradientPaint(0, 0, new Color(0x3B7BEA), (float)w, (float)h, new Color(0x7A4BD8)));
    g.fill(room);
    hill(g, room, new Color(255, 255, 255, 26), new Ellipse2D.Double(w*0.55, -h*0.7, w*0.8, h*1.5));
    hill(g, room, new Color(20, 20, 90, 40), new Ellipse2D.Double(-w*0.3, h*0.55, w*0.9, h));
  }
  private static void hill(Graphics2D g, Area room, Color color, Ellipse2D shape){
    var seen= new Area(shape);
    seen.intersect(room);
    g.setColor(color);
    g.fill(seen);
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
    shop.add(Flex.hug(new Ui.Btn("Open these settings", Pic.of("symbol/settings"), Ui.Kind.soft, Desk.here::openSettings)));
  }
  private void bench(List<String> types){
    var one= types.getFirst();
    var first= changeOf(one);
    var bench= isLow() ? Flex.col(10) : shop;
    if (frame.getHeight() >= 700){ shop.add(Ui.painted(10, frame.getHeight() < 800 ? 104 : 148, (g, c) -> scene(g, c, types))); }
    var known= openingNow(one);
    var same= types.stream().map(this::openingNow).distinct().count() == 1;
    var trouble= known.flatMap(Model::trouble);
    var before= Optional.ofNullable(model.openings.get(one));
    var other= state.pending.containsKey(one) && known.isPresent() && !known.equals(before);
    bench.add(new Ui.Tap(10, 54, (g, t, hot) -> {
      Look.card(g, 1, 1, t.getWidth() - 2, t.getHeight() - 2, 12, hot ? Look.mix(Look.t.card(), Look.t.accent(), 0.08) : Look.t.raised(), 0);
      var programs= types.stream().flatMap(e -> openingNow(e).stream()).map(Opening::program).distinct().limit(3).toList();
      if (!same){ for (int i= programs.size() - 1; i >= 0; i -= 1){ Pic.program(programs.get(i)).paint(g, t, 8 + i*9, 9 + i*7, 22); } }
      if (same){ known.ifPresentOrElse(o -> Pic.program(o.program()).paint(g, t, 12, 11, 32), () -> Pic.of("symbol/window").paint(g, t, 12, 11, 32)); }
      Look.text(g, !same ? "Different programs" : known.map(model::programName).orElse("Choose a program"), Look.font(14.5, true), Look.t.ink(), 56, 24, t.getWidth() - 126);
      Look.text(g, trouble.isPresent() ? "can not open them, choose another" : other && same ? "now: "+before.map(model::programName).orElse("no program") : !same ? "Each type keeps its own program" : known.isEmpty() ? "for a double click on "+(types.size() == 1 ? "these files" : "them") : "opens "+(types.size() == 1 ? "these files" : "them"), Look.font(12, false), trouble.isPresent() ? Look.t.bad() : other && same ? Look.t.warmText() : Look.t.soft(), 56, 41, t.getWidth() - 126);
      Look.text(g, "Change", Look.font(12.5, true), Look.t.link(), t.getWidth() - 62, 32, 60);
    }, () -> programs(List.of(types), 0)));
    var sample= first.picture().orElseGet(() -> sample(one));
    if (waiting.contains(one) && !state.pending.containsKey(one)){ bench.add(new Ui.Btn("Your change is not in use", Pic.of("symbol/warning"), Ui.Kind.soft, () -> confirm(types))); }
    var dresses= Flex.row(5);
    Stream.of(Dress.values()).forEach(d -> dresses.add(Flex.grow(new Ui.Tap(66, 68, (g, t, hot) -> {
      var on= first.dress() == d && first.picture().isPresent();
      Look.card(g, 1, 1, t.getWidth() - 2, t.getHeight() - 2, 11, on ? Look.mix(Look.t.card(), Look.t.accent(), 0.14) : hot ? Look.mix(Look.t.card(), Look.t.accent(), 0.06) : Look.t.card(), 0);
      if (on){ Look.outline(g, 1, 1, t.getWidth() - 2, t.getHeight() - 2, 11, Look.t.accent(), 2); }
      Pic.dressed(sample, d, one).paint(g, t, (t.getWidth() - 40)/2.0, 6, 40);
      Look.centered(g, d.title, Look.font(12, on), Look.t.soft(), 2, 60, t.getWidth() - 4);
    }, () -> change(types, c -> c.picture().isPresent() ? c.dressed(d) : c.pictured(sample(c.extension())).dressed(d))))));
    bench.add(dresses);
    bench.add(Flex.row(6, Flex.grow(pictures), new Ui.Btn("", Pic.of("symbol/fullscreen"), Ui.Kind.soft, () -> large(types)).tip("All pictures, large and with their names"), new Ui.Btn(isNarrow() ? "" : "Surprise me", Pic.of("game/dice"), Ui.Kind.soft, () -> surprise(types)).tip("Surprise me")));
    bench.add(groups);
    bench.add(groupName);
    if (isLow()){
      bench.add(palette);
      Ui.replaced(room, new Ui.Filling(bench));
    }
    shop.add(Flex.grow(Flex.sized(room, 10, 10)));
    var last= Flex.row(6, Flex.grow(new Ui.Btn("My own picture", Pic.of("document/folder_open"), Ui.Kind.ghost, () -> Desk.here.chosenPicture().ifPresent(p -> own(types, p)))));
    if (types.stream().anyMatch(state.pending::containsKey)){
      var forget= new Ui.Btn(types.size() == 1 ? "Forget it" : "Forget them", Pic.of("symbol/remove"), Ui.Kind.ghost, () -> forget(types));
      forget.setEnabled(model.busy == 0);
      last.add(Flex.grow(forget));
    }
    else if (model.changes().containsAll(types)){ last.add(Flex.grow(back(types.size() == 1 ? "Put it back" : "Put them back", () -> all(types)))); }
    else if (types.size() == 1 && model.files.containsKey(one) && !List.of("Programming", Types.other.name()).contains(Types.kind(one).name())){ last.add(Flex.grow(new Ui.Btn("Open one of mine", Pic.of("symbol/play"), Ui.Kind.ghost, () -> Pic.painters.execute(() -> Desk.here.open(model.files.get(one).example()))).tip("Opens "+model.files.get(one).example().getFileName()))); }
    shop.add(last);
    palettes();
  }
  private void scene(Graphics2D g, JComponent c, List<String> types){
    double w= c.getWidth();
    var low= c.getHeight() < 148;
    sky(g, w, c.getHeight());
    if (low){ g.translate(0, -8); }
    var small= low ? 60 : 88;
    var one= types.getFirst();
    if (types.size() > 1){
      var size= low ? 46 : 54;
      var top= low ? 22 : 26;
      var more= types.size() > 5 ? types.size() - 4 : 0;
      var shown= types.stream().limit(more > 0 ? 4 : 5).toList();
      var step= size + 8;
      var left= (w - step*(shown.size() + (more > 0 ? 1 : 0)) + 8)/2;
      for (int i= 0; i < shown.size(); i += 1){ now(shown.get(i)).paint(g, c, left + i*step, top, size); }
      if (more > 0){
        g.setColor(new Color(255, 255, 255, 56));
        g.fill(new Ellipse2D.Double(left + 4*step + size/2.0 - 22, top + size/2.0 - 22, 44, 44));
        Look.centered(g, "+"+more, Look.font(14, true), Color.white, left + 4*step, top + size/2.0 + 5, size);
      }
      Look.centered(g, types.size()+" types of files", Look.font(16, true), Color.white, 10, small + 38, w - 20);
      return;
    }
    var change= state.pending.containsKey(one) || peeked.containsKey(one);
    var listed= !isNarrow();
    var room= listed ? w - 104 : w;
    var isWorn= !change && kept.contains(one) && !waiting.contains(one);
    var x= change || isWorn ? room - 90 : room/2;
    if (change || isWorn){
      (isWorn ? Pic.file(Before.face(one)) : Pic.type(one)).paint(g, c, 16, 32, 52, 0.85f);
      Pic.of("symbol/forward").paint(g, c, 78, 46, 26);
    }
    now(one).paint(g, c, x - small/2.0, 14, small);
    var name= Optional.ofNullable(model.files.get(one)).map(f -> f.example().getFileName().toString()).filter(n -> n.length() < 22).orElse("example."+one);
    Look.centered(g, name, Look.font(13, true), Color.white, x - 78, small + 31, 156);
    Look.centered(g, Types.name(one), Look.font(12, false), new Color(255, 255, 255, 200), x - 78, small + 47, 156);
    if (!listed){ return; }
    g.setColor(new Color(255, 255, 255, 235));
    var left= w - 104.0;
    g.fill(Look.round(left, 16, 92, small + 28, 10));
    now(one).paint(g, c, left + 8, 22, 32);
    Look.text(g, "."+one, Look.font(12, true), new Color(0x33415C), left + 44, 43, 46);
    for (int i= 1; i < (low ? 3 : 4); i += 1){
      now(one).paint(g, c, left + 8, 38 + i*20, 16);
      g.setColor(new Color(0xD5DCEA));
      g.fill(Look.round(left + 30, 43 + i*20, 50 - i*6, 6, 3));
    }
  }
  private void large(List<String> types){
    stage.open(new IconPicker(types.getFirst(), p -> {
      stage.close();
      if (p.startsWith(Picture.folder)){ change(types, c -> c.pictured(p)); }
      else{ own(types, p); }
    }).view(stage::close), 860, 640, () -> {});
  }
  private void own(List<String> types, Path picture){
    Pic.painters.execute(() -> {
      try{
        var file= Library.squared(picture);
        EventQueue.invokeLater(() -> change(types, c -> c.pictured(file)));
      }
      catch (Failed e){ EventQueue.invokeLater(() -> told("This picture does not work", e.getMessage())); }
    });
  }
  private void told(String title, String text){ stage.open(Dialogs.told("symbol/face_sad", title, text, new Ui.Btn("Close", null, Ui.Kind.primary, stage::close)), 500, 0, () -> {}); }
  private void programs(List<List<String>> all, int at){
    if (at == all.size()){ return; }
    var types= all.get(at);
    var picker= new ProgramPicker(model, types, o -> {
      stage.close();
      change(types, c -> c.opened(o));
      programs(all, at + 1);
    });
    var skip= new Ui.Btn("Skip ."+types.getFirst(), null, Ui.Kind.ghost, () -> {
      stage.close();
      programs(all, at + 1);
    });
    var close= new Ui.Btn("Cancel", null, Ui.Kind.ghost, stage::close);
    stage.open(all.size() == 1 ? picker.view("", close) : picker.view("  ("+(at + 1)+" of "+all.size()+")", skip, close), 760, 620, () -> model.watchers.remove(picker.watcher));
  }
  private void surprise(List<String> types){
    if (types.size() > 1 && state.group.equals("suggested") && pictures.getText().isEmpty()){ wear(themed(types, "suggested")); return; }
    wear(spread(types, palette.items().size() < 2 ? Picture.all : palette.items()));
  }
  private static Map<String,Picture> spread(List<String> types, List<Picture> pictures){
    var from= new ArrayList<>(pictures);
    Collections.shuffle(from);
    var res= new LinkedHashMap<String,Picture>();
    types.forEach(t -> res.put(t, from.get(res.size()%from.size())));
    return res;
  }
  private static Map<String,Picture> themed(List<String> types, String theme){
    if (!theme.equals("suggested")){ return spread(types, IconPicker.of(theme, "")); }
    var res= new LinkedHashMap<String,Picture>();
    for (var t : types){
      var all= new ArrayList<>(Picture.suggested(t, 8));
      Collections.shuffle(all);
      res.put(t, all.stream().filter(p -> !res.containsValue(p)).findFirst().orElse(all.getFirst()));
    }
    return res;
  }
  private void wear(Map<String,Picture> pictures){
    state.fresh();
    pictures.keySet().forEach(e -> flip(e, wait(e)));
    peeked = Map.of();
    pictures.forEach(this::dressed);
    model.changed();
  }
  private void dressed(String extension, Picture picture){
    state.pending.put(extension, changeOf(extension).pictured(picture.file()));
    state.themed.add(extension);
  }
  private void themes(List<String> types){
    state.dressing = types;
    wall.clearSelection();
    shop();
  }
  private void forget(List<String> types){
    var gone= new LinkedHashMap<>(state.pending);
    gone.keySet().retainAll(types);
    state.fresh();
    state.forgotten = gone;
    types.forEach(state.pending::remove);
    model.changed();
  }
  private void bar(){ Focus.kept(bar, this::newBar); }
  private void newBar(){
    bar.removeAll();
    if (!state.pending.isEmpty()){ ready(); }
    else if (!state.done.isEmpty()){ happy(); }
    else if (!state.forgotten.isEmpty()){ sorry(); }
    else if (state.back > 0){ told(state.back == 1 ? "1 type is as before" : state.back+" types are as before", Look.t.good()); }
    rising.start();
    bar.repaint();
  }
  private int goal(){ return bar.getComponentCount() == 0 ? 0 : 76; }
  private void rise(){
    var goal= goal();
    high += Integer.signum(goal - high)*Math.min(Look.still ? 76 : 10, Math.abs(goal - high));
    if (high == goal){
      rising.stop();
      if (wall.getSelectedIndices().length == 1){ EventQueue.invokeLater(() -> wall.ensureIndexIsVisible(wall.getSelectedIndex())); }
    }
    Flex.sized(bar, 10, high);
    bar.revalidate();
  }
  private void bar(JPanel inside){ bar.add(Flex.grow(Ui.card(16, 6, Flex.padded(Flex.sized(inside, 10, 64), 8, 16, 8, 12)))); }
  private void ready(){
    var list= state.pending.values().stream().filter(c -> c.opening().isPresent()).toList();
    var open= state.pending.values().stream().filter(c -> c.opening().isEmpty()).toList();
    var missing= open.size() == 1 ? "."+open.getFirst().extension()+" needs a program" : open.size()+" need a program";
    var text= model.busy > 0 ? "Working ..." : open.isEmpty() ? list.size()+" ready" : list.isEmpty() ? missing : isNarrow() ? missing : list.size()+" of "+state.pending.size()+" ready";
    var shown= Stream.concat(list.stream(), open.stream()).limit(4).toList();
    var faces= Ui.painted(50 + 30*(shown.size() - 1), 48, (g, c) -> {
      for (int i= shown.size() - 1; i >= 0; i -= 1){ shown.get(i).pic().paint(g, c, i*30, 4, 40); }
    });
    var go= new Ui.Btn("Make it real", Pic.of("symbol/sparkles"), Ui.Kind.primary, () -> make(list));
    go.setEnabled(!list.isEmpty() && model.busy == 0);
    var small= isNarrow() || !open.isEmpty() && frame.getWidth() < 1200;
    var inside= Flex.row(small ? 6 : 12);
    if (open.isEmpty() && frame.getWidth() >= 900){ inside.add(faces); }
    var choose= !open.isEmpty() && model.busy == 0;
    if (!choose || !isNarrow()){ inside.add(Flex.grow(Ui.label(text, 15, true, Look.t.ink()))); }
    if (choose){
      var pick= new Ui.Btn(isNarrow() ? missing : "Choose programs", null, Ui.Kind.soft, () -> programs(open.stream().map(c -> List.of(c.extension())).toList(), 0));
      inside.add(isNarrow() ? Flex.grow(pick) : pick);
    }
    var cancel= new Ui.Btn(small ? "" : "Forget all", small ? Pic.of("symbol/remove") : null, Ui.Kind.ghost, () -> forget(List.copyOf(state.pending.keySet())));
    cancel.setEnabled(model.busy == 0);
    inside.add(cancel.tip("Forget the changes that are not real yet"));
    inside.add(go);
    bar(inside);
  }
  private void sorry(){
    var one= state.forgotten.size() == 1;
    var bring= new Ui.Btn(one ? "Bring it back" : "Bring them back", isNarrow() ? null : Pic.of("symbol/undo"), Ui.Kind.soft, () -> {
      state.pending.putAll(state.forgotten);
      state.forgotten = Map.of();
      model.changed();
    });
    told(isNarrow() ? "Forgotten" : one ? "1 change is gone" : state.forgotten.size()+" changes are gone", Look.t.soft(), bring);
  }
  private void told(String text, Color color, Ui.Btn... more){
    var inside= Flex.row(isNarrow() ? 6 : 12, Flex.grow(Ui.label(text, 15, true, color)));
    Stream.of(more).forEach(inside::add);
    inside.add(new Ui.Btn("OK", null, Ui.Kind.ghost, () -> {
      state.fresh();
      bar();
    }));
    bar(inside);
  }
  private void happy(){
    var types= state.done.stream().map(Change::extension).toList();
    var text= types.size() == 1 ? isNarrow() ? "Done!" : "Done with ."+types.getFirst()+"!" : "Done with "+types.size()+" types!";
    var gap= isNarrow() ? 6 : 12;
    var inside= Flex.row(gap, Flex.grow(Flex.row(gap, Flex.sized(Ui.painted(40, 40, (g, c) -> Pic.of("symbol/ok").paint(g, c, 0, 0, 40)), 44, 44), Flex.grow(Ui.label(text, 15, true, Look.t.good())))));
    var one= types.stream().filter(model.files::containsKey).findFirst().orElse(types.getFirst());
    inside.add(new Ui.Btn("Show me", Pic.of("document/folder_open"), Ui.Kind.soft, () -> Pic.painters.execute(() -> Desk.here.shown(example(one)))));
    inside.add(back(isNarrow() ? "" : "Put back", () -> all(types)).tip("Put back"));
    inside.add(new Ui.Btn("Great", null, Ui.Kind.primary, () -> {
      state.done = List.of();
      bar();
    }));
    bar(inside);
  }
  private Path example(String extension){ return Optional.ofNullable(model.files.get(extension)).map(f -> f.example()).orElseGet(() -> Desk.here.example(extension)); }
  private boolean isSame(Change c){ return c.opening().equals(Optional.ofNullable(model.openings.get(c.extension()))); }
  private void make(List<Change> list){
    model.ask = o -> Dialogs.asked(stage, model, o);
    var ask= list.stream().collect(Collectors.partitioningBy(c -> state.asking && !isSame(c)));
    model.set("setExtensions(familyId(\""+Library.mine+"\"), "+list.stream().map(c -> "."+c.extension()).toList()+")", Library.mine, ask.get(false), ask.get(true), failure -> {
      if (failure.isPresent()){ sad(failure.get()); return; }
      list.forEach(c -> {
        state.pending.remove(c.extension(), c);
        c.picture().ifPresent(p -> state.worn.put(c.extension(), p));
      });
      settle(list);
    });
  }
  private void settle(List<Change> list){
    waiting = model.waiting(Library.mine).stream().map(a -> a.extension().name()).toList();
    done(list.stream().filter(c -> !waiting.contains(c.extension())).toList());
    confirm(list.stream().map(Change::extension).toList());
  }
  private void done(List<Change> list){
    state.fresh();
    state.done = list;
    model.changed();
    if (!list.isEmpty()){ effects.party(list.stream().map(Change::pic).toList(), list.stream().map(c -> wall.items().indexOf(c.extension())).filter(i -> i >= 0).map(i -> wall.getCellBounds(i, i)).filter(wall.getVisibleRect()::intersects).map(r -> SwingUtilities.convertPoint(wall, r.x + r.width/2, r.y + 52, effects.getParent())).toList()); }
  }
  private void confirm(List<String> types){
    var late= model.waiting(Library.mine);
    var all= types.stream().flatMap(e -> late.stream().filter(a -> a.extension().name().equals(e))).toList();
    Confirm.open(stage, model, all, true, l -> done(Stream.concat(state.done.stream(), l.stream().map(e -> new Change(e, Optional.empty(), Optional.empty(), Dress.plain))).toList()));
  }
  private void putBack(List<String> types){
    model.putBack(types, (failure, asking) -> {
      state.fresh();
      state.back = failure.isPresent() ? 0 : types.size() - asking.size();
      failure.ifPresent(this::sad);
      model.changed();
      Confirm.open(stage, model, asking, false, _ -> {});
    });
  }
  boolean isUnfinished(){ return !state.pending.isEmpty(); }
  private void sad(RuntimeException e){
    if (e instanceof Failed f && f.error.equals("Refused")){ return; }
    told("This did not work", e instanceof Failed ? e.getMessage() : "The computer answered in an unexpected way: "+e);
  }
  private void dropped(List<Path> files, Optional<Optional<String>> program, Point where, JComponent view){
    var card= wall.item(SwingUtilities.convertPoint(view, where, wall));
    var first= files.getFirst();
    var isProgram= program.isPresent();
    var onShop= SwingUtilities.isDescendingFrom(view.findComponentAt(where), shop) && !chosen().isEmpty();
    if (isProgram || isPicture(first) && (onShop || card != null)){
      if (card != null && !wall.isSelectedIndex(wall.items().indexOf(card))){ wall.setSelectedIndex(wall.items().indexOf(card)); }
      if (card == null && chosen().isEmpty()){ told("Drop the program on a card", "Then this program opens these files."); }
      if (chosen().isEmpty()){ return; }
      if (!isProgram){ own(chosen(), first); return; }
      program.get().ifPresentOrElse(t -> told("This program does not work here", t), () -> change(chosen(), c -> c.opened(new Opening(first, Optional.empty()))));
      return;
    }
    if (files.size() == 1 && (onShop || card != null) && List.of("webp", "heic", "heif", "avif", "jxl", "psd", "raw", "tga").contains(Types.extension(first))){
      told("This picture does not work", "This program can not read ."+Types.extension(first)+" pictures. Save it as PNG or JPG, and drop it again.");
      return;
    }
    var types= files.stream().filter(f -> !Files.isDirectory(f)).map(Types::extension).filter(e -> e.matches("[a-z0-9]+")).distinct().toList();
    if (types.isEmpty() && files.stream().anyMatch(f -> !Files.isDirectory(f) && !Types.extension(f).isEmpty())){ told("This program can not change this type", "Only types with the letters a to z and 0 to 9 work."); return; }
    if (types.isEmpty()){ told("This has no type", "Folders, and files without a dot in the name, have no type. Drop another file here to see the card of its type."); return; }
    types.forEach(t -> {
      state.dropped.remove(t);
      state.dropped.addFirst(t);
    });
    menu.setSelectedIndex(0);
    find.setText("");
    refresh();
    wall.choose(types);
    wall.top();
  }
  private final class Dropping extends DropTargetAdapter{
    private final JComponent view;
    Dropping(JComponent view){ this.view = view; }
    @Override public void dragOver(DropTargetDragEvent e){
      if (stage.isVisible() || !e.isDataFlavorSupported(DataFlavor.javaFileListFlavor)){ e.rejectDrag(); return; }
      e.acceptDrag(DnDConstants.ACTION_COPY);
      wall.lit(wall.item(SwingUtilities.convertPoint(view, e.getLocation(), wall)));
    }
    @Override public void dragEnter(DropTargetDragEvent e){ dragOver(e); }
    @Override public void dragExit(DropTargetEvent e){ wall.lit(null); }
    @SuppressWarnings("unchecked") @Override public void drop(DropTargetDropEvent e){
      wall.lit(null);
      e.acceptDrop(DnDConstants.ACTION_COPY);
      try{
        if (!e.isDataFlavorSupported(DataFlavor.javaFileListFlavor)){ e.dropComplete(false); return; }
        var files= (List<File>)e.getTransferable().getTransferData(DataFlavor.javaFileListFlavor);
        e.dropComplete(true);
        Pic.painters.execute(() -> {
          var picked= files.stream().map(File::toPath).map(Desk.here::pickable).toList();
          var program= Optional.of(picked.getFirst()).filter(Desk.here::isProgram).map(Desk.here::trouble);
          EventQueue.invokeLater(() -> dropped(picked, program, e.getLocation(), view));
        });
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
      if (type == null || Types.isReserved(type)){ return; }
      var file= picture.file();
      wall.setSelectedIndex(wall.items().indexOf(type));
      change(List.of(type), c -> c.pictured(file));
    }
  }
}
