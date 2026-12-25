package fileassociationmanager;

import java.awt.EventQueue;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import fileassociations.Extension;
import fileassociations.FamilyId;
import fileassociations.FileAssociations;
import fileassociations.IconAssociation;
import fileassociations.Objective;

final class Model{
  record Call(LocalTime time, String code, long millis, Optional<RuntimeException> failure){}
  List<IconAssociation> all= List.of();
  Map<String,List<IconAssociation>> byExtension= Map.of();
  Map<String,Opening> openings= Map.of();
  Set<String> gone= Set.of();
  Map<String,Found> files= Map.of();
  List<Program> programs= List.of();
  Map<String,Opening> asking= Map.of();
  final List<Call> journal= new ArrayList<>();
  final List<Runnable> watchers= new ArrayList<>();
  int busy;
  Predicate<List<Objective>> ask= _ -> true;
  private final Map<Object,String> names= new ConcurrentHashMap<>();
  private final ExecutorService worker= Executors.newSingleThreadExecutor(r -> new Thread(r, "library"));
  void changed(){ List.copyOf(watchers).forEach(Runnable::run); }
  String programName(Path program){ return names.computeIfAbsent(program, _ -> Desk.here.programName(program)); }
  String programName(Opening o){ return o.through().map(t -> names.computeIfAbsent(t, _ -> Desk.here.openerName(t).orElseGet(() -> Desk.here.programName(o.program())))).orElseGet(() -> programName(o.program())); }
  private static boolean isMine(IconAssociation a){ return a.familyId().equals(Library.mine); }
  List<String> changes(){ return Before.extensions().stream().filter(e -> !byExtension.containsKey(e) || byExtension.get(e).stream().anyMatch(Model::isMine)).toList(); }
  static Optional<Opening> opening(IconAssociation a){
    if (a.program().isEmpty()){ return Optional.empty(); }
    var program= a.program().get().javaPath();
    if (Opening.isOpener(program)){ return Opening.remembered(a.extension().name()); }
    var picked= Desk.here.pickable(program);
    var through= Files.exists(program) && Desk.here.trouble(picked).isPresent();
    return Optional.of(new Opening(picked, through ? Desk.here.through(a) : Optional.empty()));
  }
  static Optional<String> trouble(Opening o){ return o.through().isPresent() && Opening.opener().isPresent() ? Optional.empty() : Desk.here.trouble(o.program()); }
  private static Map<String,List<IconAssociation>> by(List<IconAssociation> all){ return all.stream().collect(Collectors.groupingBy(a -> a.extension().name(), LinkedHashMap::new, Collectors.toList())); }
  private static Map<String,Opening> openings(Map<String,List<IconAssociation>> by){
    var res= new LinkedHashMap<String,Opening>();
    by.forEach((e, l) -> opening(l.getFirst()).ifPresent(o -> res.put(e, o)));
    return res;
  }
  private static boolean isRemembered(String extension, Map<String,List<IconAssociation>> by){
    if (Before.of(extension).isPresent() && (!by.containsKey(extension) || isMine(by.get(extension).getFirst()))){ return false; }
    Before.remember(extension, Optional.ofNullable(by.get(extension)).flatMap(l -> opening(l.getFirst())));
    return true;
  }
  private List<Objective> objectives(List<Change> changes){ return changes.stream().map(c -> c.objective(extension(c.extension()))).toList(); }
  private static void settled(List<Change> changes, FamilyId f){ changes.forEach(c -> Desk.here.isSettled(c.extension(), f)); }
  List<String> waiting(FamilyId f){ return byExtension.entrySet().stream().filter(e -> !e.getValue().getFirst().familyId().equals(f) && e.getValue().stream().anyMatch(a -> a.familyId().equals(f))).map(Map.Entry::getKey).toList(); }
  void set(String code, FamilyId f, List<Change> silent, List<Change> asked, Consumer<Optional<RuntimeException>> after){
    var both= Stream.concat(silent.stream(), asked.stream()).toList();
    var remembered= new ArrayList<String>();
    asking = asked.stream().collect(Collectors.toMap(Change::extension, c -> c.opening().orElseThrow()));
    run(code, l -> {
      if (f.equals(Library.mine)){
        var by= by(l.associations());
        both.stream().map(Change::extension).filter(e -> isRemembered(e, by)).forEach(remembered::add);
      }
      l.setExtensions(f, objectives(silent), objectives(asked));
      both.forEach(c -> c.opening().orElseThrow().remember(c.extension()));
      settled(both, f);
    }, failure -> {
      if (failure.isPresent()){ remembered.stream().filter(e -> byExtension.getOrDefault(e, List.of()).stream().noneMatch(Model::isMine)).forEach(Before::forget); }
      after.accept(failure);
    });
  }
  void putBack(List<String> extensions, Consumer<Optional<RuntimeException>> after){
    run("releaseExtensions(familyId(\""+Library.mine+"\"), "+extensions.stream().map(e -> "."+e).toList()+")", l -> {
      var by= by(l.associations());
      var known= extensions.stream().filter(e -> Before.of(e).isPresent()).toList();
      var first= known.stream().filter(e -> !by.containsKey(e) || isMine(by.get(e).getFirst())).toList();
      l.releaseExtensions(Library.mine, known.stream().filter(e -> by.getOrDefault(e, List.of()).stream().anyMatch(Model::isMine)).map(this::extension).toList());
      known.forEach(e -> Desk.here.relist(e, Before.of(e).orElseThrow().lists()));
      known.forEach(e -> Desk.here.isSettled(e, Library.mine));
      var now= openings(by(l.associations()));
      var lost= first.stream().map(e -> Before.of(e).orElseThrow()).filter(b -> b.opening().filter(o -> trouble(o).isEmpty() && !o.equals(now.get(b.extension()))).isPresent()).map(Before::change).toList();
      l.setExtensions(Library.mine, objectives(lost), List.of());
      lost.forEach(c -> c.opening().orElseThrow().remember(c.extension()));
      settled(lost, Library.mine);
      known.forEach(Before::forget);
    }, after);
  }
  private void repaired(){
    if (Opening.opener().isEmpty()){ return; }
    var lost= all.stream().filter(a -> isMine(a) && a.program().filter(p -> Opening.isOpener(p.javaPath()) && !Files.exists(p.javaPath())).isPresent()).map(a -> a.extension().name()).flatMap(e -> Opening.remembered(e).map(o -> new Change(e, Optional.of(o), Optional.empty(), Dress.plain)).stream()).toList();
    if (!lost.isEmpty()){ set("setExtensions(familyId(\""+Library.mine+"\"), "+lost.stream().map(c -> "."+c.extension()).toList()+")", Library.mine, lost, List.of(), _ -> {}); }
  }
  void look(){
    if (busy > 0){ return; }
    Pic.painters.execute(() -> {
      var now= read();
      EventQueue.invokeLater(() -> { if (busy == 0 && !now.toString().equals(all.toString())){ run("associations()", _ -> {}, _ -> {}); } });
    });
  }
  void forgotten(){ Before.extensions().stream().filter(e -> byExtension.getOrDefault(e, List.of()).stream().noneMatch(Model::isMine)).forEach(Before::forget); }
  void refresh(){
    run("associations()", _ -> {}, _ -> {
      repaired();
      later(Found::files, f -> files = f);
      var now= all;
      later(() -> Desk.here.programs(now), l -> {
        programs = l;
        l.forEach(p -> names.put(p.path(), p.name()));
      });
    });
  }
  private <T> void later(java.util.function.Supplier<T> work, Consumer<T> done){
    Pic.painters.execute(() -> {
      var res= work.get();
      EventQueue.invokeLater(() -> {
        done.accept(res);
        changed();
      });
    });
  }
  void run(String code, Consumer<FileAssociations> action, Consumer<Optional<RuntimeException>> after){
    busy += 1;
    changed();
    worker.execute(() -> {
      Runnable shown= this::changed;
      try{ shown = done(code, action, after); }
      finally{ ended(shown); }
    });
  }
  private void ended(Runnable shown){
    EventQueue.invokeLater(() -> {
      busy -= 1;
      shown.run();
    });
  }
  private Runnable done(String code, Consumer<FileAssociations> action, Consumer<Optional<RuntimeException>> after){
    var start= System.nanoTime();
    var failure= failure(action);
    var millis= (System.nanoTime() - start)/1000000;
    var now= read();
    var by= by(now);
    var opened= openings(by);
    var missing= opened.entrySet().stream().filter(e -> !Files.exists(e.getValue().program(), LinkOption.NOFOLLOW_LINKS)).map(Map.Entry::getKey).collect(Collectors.toSet());
    now.stream().flatMap(a -> a.program().stream()).map(p -> p.javaPath()).forEach(this::programName);
    opened.values().forEach(this::programName);
    by.keySet().forEach(Types::name);
    return () -> {
      all = now;
      byExtension = by;
      openings = opened;
      gone = missing;
      if (!code.equals("associations()") || failure.isPresent()){ journal.addFirst(new Call(LocalTime.now(), code, millis, failure)); }
      Pic.typesChanged();
      after.accept(failure);
      changed();
    };
  }
  private Optional<RuntimeException> failure(Consumer<FileAssociations> action){
    try{
      action.accept(Library.asking(o -> ask.test(o)));
      return Optional.empty();
    }
    catch (RuntimeException e){ return Optional.of(e); }
  }
  private List<IconAssociation> read(){
    try{ return Library.asking(_ -> true).associations(); }
    catch (Failed _){ return all; }
  }
  Extension extension(String name){ return byExtension.containsKey(name) ? byExtension.get(name).getFirst().extension() : FileAssociations.extension(name); }
  void end(){
    ask = _ -> false;
    worker.shutdown();
    try{
      var ended= worker.awaitTermination(1, TimeUnit.MINUTES);
      assert ended;
    }
    catch (InterruptedException e){ throw new AssertionError(e); }
  }
}
