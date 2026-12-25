package fileassociationmanager;

import java.awt.EventQueue;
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
      now.stream().flatMap(a -> a.program().stream()).map(p -> p.javaPath()).forEach(this::programName);
      EventQueue.invokeLater(() -> {
        busy -= 1;
        all = now;
        byExtension = now.stream().collect(Collectors.groupingBy(a -> a.extension().name(), LinkedHashMap::new, Collectors.toList()));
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
