package fileassociationmanager;

import java.awt.EventQueue;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import fileassociations.Extension;
import fileassociations.FileAssociations;
import fileassociations.IconAssociation;
import fileassociations.Objective;

final class Model{
  record Call(LocalTime time, String code, long millis, Optional<RuntimeException> failure){}
  List<IconAssociation> all= List.of();
  Map<String,List<IconAssociation>> byExtension= Map.of();
  Map<String,Opening> openings= Map.of();
  Map<String,Found> files= Map.of();
  List<Program> programs= List.of();
  final List<Call> journal= new ArrayList<>();
  final List<Runnable> watchers= new ArrayList<>();
  int busy;
  Predicate<List<Objective>> ask= _ -> true;
  private final Map<Path,String> names= new ConcurrentHashMap<>();
  private final ExecutorService worker= Executors.newSingleThreadExecutor(r -> {
    var res= new Thread(r, "library");
    res.setDaemon(true);
    return res;
  });
  void changed(){ List.copyOf(watchers).forEach(Runnable::run); }
  String programName(Path program){ return names.computeIfAbsent(program, Desk.here::programName); }
  Optional<IconAssociation> first(String extension){ return Optional.ofNullable(byExtension.get(extension)).map(List::getFirst); }
  Optional<Path> opener(String extension){ return first(extension).flatMap(IconAssociation::program).map(p -> p.javaPath()); }
  static Optional<Opening> opening(IconAssociation a){
    if (a.program().isEmpty()){ return Optional.empty(); }
    var program= a.program().get().javaPath();
    if (Opening.opener().equals(Optional.of(program))){ return Opening.remembered(a.extension().name()); }
    var picked= Desk.here.pickable(program);
    var through= Files.exists(program) && Desk.here.trouble(picked).isPresent();
    return Optional.of(new Opening(picked, through ? Optional.of(a.familyId().name()) : Optional.empty()));
  }
  static Optional<String> trouble(Opening o){
    if (o.through().isEmpty()){ return Desk.here.trouble(o.program()); }
    return Opening.opener().isPresent() ? Optional.empty() : Desk.here.trouble(o.program());
  }
  void look(){
    Pic.painters.execute(() -> {
      var found= Found.files();
      EventQueue.invokeLater(() -> {
        files = found;
        changed();
      });
    });
  }
  boolean mine(String extension){ return first(extension).filter(a -> a.familyId().equals(Library.mine)).isPresent(); }
  void make(List<Change> changes, boolean asking, Consumer<Optional<RuntimeException>> after){
    run("setExtensions(familyId(\""+Library.mine+"\"), "+changes.stream().map(c -> "."+c.extension()).toList()+")", l -> {
      changes.forEach(c -> Before.remember(c.extension(), Optional.ofNullable(openings.get(c.extension()))));
      var objectives= changes.stream().map(c -> c.objective(this)).toList();
      l.setExtensions(Library.mine, asking ? List.of() : objectives, asking ? objectives : List.of());
    }, failure -> {
      if (failure.isPresent()){ changes.stream().map(Change::extension).filter(e -> !mine(e)).forEach(Before::forget); }
      after.accept(failure);
    });
  }
  void putBack(List<String> extensions, Consumer<Optional<RuntimeException>> after){
    var held= extensions.stream().filter(e -> byExtension.getOrDefault(e, List.of()).stream().anyMatch(a -> a.familyId().equals(Library.mine))).map(this::extension).toList();
    var ours= extensions.stream().filter(this::mine).toList();
    run("releaseExtensions(familyId(\""+Library.mine+"\"), "+extensions.stream().map(e -> "."+e).toList()+")", l -> {
      l.releaseExtensions(Library.mine, held);
      var now= new LinkedHashMap<String,Opening>();
      l.associations().forEach(a -> opening(a).ifPresent(o -> now.putIfAbsent(a.extension().name(), o)));
      var lost= ours.stream().flatMap(e -> Before.of(e).stream()).filter(b -> b.opening().filter(o -> trouble(o).isEmpty() && !o.equals(now.get(b.extension()))).isPresent()).toList();
      if (lost.isEmpty()){ return; }
      l.setExtensions(Library.mine, lost.stream().map(b -> Library.objective(extension(b.extension()), b.opening().orElseThrow().used(b.extension()), b.picture())).toList(), List.of());
    }, failure -> {
      if (failure.isEmpty()){ extensions.forEach(Before::forget); }
      after.accept(failure);
    });
  }
  void refresh(){ run("associations()", _ -> {}, _ -> {}); }
  void run(String code, Consumer<FileAssociations> action, Consumer<Optional<RuntimeException>> after){
    busy += 1;
    changed();
    worker.execute(() -> {
      var start= System.nanoTime();
      var failure= failure(action);
      var millis= (System.nanoTime() - start)/1000000;
      var now= read();
      var found= programs.isEmpty() ? Desk.here.programs(now) : programs;
      var by= now.stream().collect(Collectors.groupingBy(a -> a.extension().name(), LinkedHashMap::new, Collectors.toList()));
      var opened= new LinkedHashMap<String,Opening>();
      by.forEach((e, l) -> opening(l.getFirst()).ifPresent(o -> opened.put(e, o)));
      now.stream().flatMap(a -> a.program().stream()).map(p -> p.javaPath()).forEach(this::programName);
      EventQueue.invokeLater(() -> {
        busy -= 1;
        all = now;
        byExtension = by;
        openings = opened;
        programs = found;
        found.forEach(p -> names.put(p.path(), p.name()));
        if (!code.equals("associations()") || failure.isPresent()){ journal.addFirst(new Call(LocalTime.now(), code, millis, failure)); }
        Pic.typesChanged();
        changed();
        after.accept(failure);
      });
    });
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
}
