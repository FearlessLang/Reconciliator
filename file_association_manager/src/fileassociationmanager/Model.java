package fileassociationmanager;

import java.awt.EventQueue;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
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
import java.util.stream.Stream;

import fileassociations.Extension;
import fileassociations.FamilyId;
import fileassociations.FileAssociations;
import fileassociations.IconAssociation;
import fileassociations.Objective;

final class Model{
  List<IconAssociation> all= List.of();
  List<Held> now= List.of();
  Map<String,List<Held>> byExtension= Map.of();
  List<Program> programs= List.of();
  Draft asking;
  final List<Runnable> watchers= new ArrayList<>();
  int busy;
  Predicate<List<Objective>> ask= _ -> true;
  Consumer<RuntimeException> unread= _ -> {};
  private final Map<Object,String> names= new ConcurrentHashMap<>();
  private final ExecutorService worker= Executors.newSingleThreadExecutor(r -> new Thread(r, "library"));
  void changed(){ List.copyOf(watchers).forEach(Runnable::run); }
  String programName(Path program){ return names.computeIfAbsent(program, _ -> Demo.isExample(program) ? Demo.shown(program) : Desk.here.programName(program)); }
  String programName(Opening o){ return o.through().map(t -> names.computeIfAbsent(t, _ -> Desk.here.openerName(t).orElseGet(() -> Desk.here.programName(o.program())))).orElseGet(() -> programName(o.program())); }
  static Optional<Opening> opening(IconAssociation a){
    if (a.program().isEmpty()){ return Optional.empty(); }
    var program= a.program().get().javaPath();
    if (Demo.isExample(program)){ return Optional.of(new Opening(program, Optional.empty())); }
    if (Opening.isOpener(program)){ return Opening.remembered(a.extension().name()); }
    var picked= Desk.here.pickable(program);
    var through= Optional.of(picked).filter(p -> Files.exists(program) && Desk.here.trouble(p).isPresent()).flatMap(_ -> Desk.here.through(a));
    return Optional.of(new Opening(through.map(t -> Desk.here.present(picked, t)).orElse(picked), through));
  }
  static Optional<String> trouble(Opening o){
    if (Demo.isExample(o.program())){ return Optional.empty(); }
    return o.through().isPresent() && Opening.opener().isPresent() && Files.exists(o.program(), LinkOption.NOFOLLOW_LINKS) ? Optional.empty() : Desk.here.trouble(o.program());
  }
  private final Map<List<String>,Pic> icons= new ConcurrentHashMap<>();
  private Held held(IconAssociation a){
    var extension= a.extension().name();
    return new Held(a.familyId().name(), extension, opening(a), a.owner().name(), icons.computeIfAbsent(List.of(extension, a.icon().toString()), _ -> new Pic(s -> Desk.here.iconOf(a, s))));
  }
  private FamilyId family(String name){ return all.stream().map(IconAssociation::familyId).filter(f -> f.name().equals(name)).findFirst().orElseGet(() -> FileAssociations.familyId(name)); }
  private Extension extension(String name){ return all.stream().map(IconAssociation::extension).filter(e -> e.name().equals(name)).findFirst().orElseGet(() -> FileAssociations.extension(name)); }
  boolean isExtension(String name){ return name.matches("[a-z0-9]+") || byExtension.containsKey(name); }
  boolean isFamily(String name){
    try{ return family(name).name().equals(name); }
    catch (IllegalArgumentException _){ return false; }
  }
  private List<Objective> objectives(List<Draft.Item> items){ return items.stream().map(i -> new Objective(extension(i.extension()), FileAssociations.path(i.opening().orElseThrow().command()), FileAssociations.path(i.picture().orElseThrow()))).toList(); }
  boolean isDone(Draft d){
    return switch(d.verb()){
      case eradicate -> now.stream().noneMatch(h -> h.family().equals(d.family()));
      case release -> now.stream().noneMatch(h -> h.family().equals(d.family()) && d.extensions().contains(h.extension()));
      case set -> d.items().stream().allMatch(i -> Optional.ofNullable(byExtension.get(i.extension())).map(List::getFirst).filter(h -> h.family().equals(d.family()) && h.opening().equals(i.opening())).isPresent());
    };
  }
  void apply(Draft d, Consumer<Optional<RuntimeException>> after){
    var family= family(d.family());
    asking = d;
    run(l -> {
      var fresh= Desk.here.keep(d, all);
      try{ called(l, family, d); }
      catch (RuntimeException e){
        Desk.here.back(fresh);
        throw e;
      }
      if (d.verb() == Draft.Verb.set){ d.items().forEach(i -> i.opening().orElseThrow().remember(i.extension())); }
    }, after);
  }
  private void called(FileAssociations l, FamilyId family, Draft d){
    switch(d.verb()){
      case eradicate -> l.eradicateAll(family);
      case release -> l.releaseExtensions(family, d.extensions().stream().map(this::extension).toList());
      case set -> l.setExtensions(family, objectives(d.items(false)), objectives(d.items(true)));
    }
  }
  void work(Runnable work, Runnable after){
    run(_ -> work.run(), failure -> {
      failure.ifPresent(e -> { throw e; });
      after.run();
    });
  }
  void look(){
    if (busy > 0){ return; }
    Pic.painters.execute(() -> {
      var now= new ArrayList<IconAssociation>();
      read(now);
      EventQueue.invokeLater(() -> { if (busy == 0 && !now.toString().equals(all.toString())){ run(_ -> {}, _ -> {}); } });
    });
  }
  void refresh(){
    run(_ -> {}, failure -> {
      failure.ifPresent(unread);
      var now= all;
      Pic.painters.execute(() -> {
        var found= Desk.here.programs(now);
        EventQueue.invokeLater(() -> {
          programs = found;
          found.forEach(p -> names.put(p.path(), p.name()));
          changed();
        });
      });
    });
  }
  private void run(Consumer<FileAssociations> action, Consumer<Optional<RuntimeException>> after){
    busy += 1;
    changed();
    worker.execute(() -> {
      Runnable shown= this::changed;
      try{ shown = done(action, after); }
      finally{ ended(shown); }
    });
  }
  private void ended(Runnable shown){
    EventQueue.invokeLater(() -> {
      busy -= 1;
      shown.run();
    });
  }
  private Runnable done(Consumer<FileAssociations> action, Consumer<Optional<RuntimeException>> after){
    var worked= failure(action);
    var read= new ArrayList<IconAssociation>();
    var failure= Stream.of(worked, read(read)).flatMap(Optional::stream).findFirst();
    var held= read.stream().map(this::held).toList();
    held.stream().flatMap(h -> h.opening().stream()).forEach(this::programName);
    var by= held.stream().collect(Collectors.groupingBy(Held::extension, LinkedHashMap::new, Collectors.toList()));
    by.keySet().forEach(Types::name);
    return () -> {
      all = read;
      now = held;
      byExtension = by;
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
  private Optional<RuntimeException> read(List<IconAssociation> into){
    var res= failure(l -> into.addAll(l.associations()));
    if (res.isPresent()){ into.addAll(all); }
    return res;
  }
  void end(){
    ask = _ -> false;
    worker.close();
  }
}
