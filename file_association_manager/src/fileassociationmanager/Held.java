package fileassociationmanager;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

record Held(String family, String extension, Optional<Opening> opening, String owner, Pic pic){
  enum State{ planned, opens, yields, waits, leaving, left, absent }
  record Shown(Held held, State state, int item, Optional<Held> rival){}
  record Box(String family, List<Shown> all, int more){
    Box(String family, List<Shown> all){ this(family, all, 0); }
  }
  boolean isForeign(){ return !owner.equals(family); }
  private boolean isLike(Held o){ return family.equals(o.family) && extension.equals(o.extension); }
  static Held of(String family, Draft.Item i){ return new Held(family, i.extension(), i.opening(), family, i.picture().map(Pic::file).orElseGet(() -> Pic.type(i.extension()))); }
  private static Shown shown(List<Held> now, Held h, State state, int item){ return new Shown(h, state, item, now.stream().filter(o -> o.extension.equals(h.extension)).findFirst().filter(o -> !o.family.equals(h.family))); }
  private static Shown shown(List<Held> now, Held h, int item){
    var res= shown(now, h, State.opens, item);
    return res.rival().isEmpty() ? res : shown(now, h, State.waits, item);
  }
  static List<Held> after(List<Held> now, Draft d, Os os){
    var named= d.extensions();
    if (d.verb() != Draft.Verb.set){ return now.stream().filter(h -> !h.family.equals(d.family()) || d.verb() == Draft.Verb.release && !named.contains(h.extension)).toList(); }
    var stay= now.stream().filter(h -> !named.contains(h.extension) || os != Os.windows && !h.family.equals(d.family()));
    return Stream.concat(d.items().stream().map(i -> of(d.family(), i)), stay).toList();
  }
  static List<Box> boxes(List<Held> before, List<Held> now, Draft d, boolean applied, Set<String> also){
    var names= d.extensions();
    var families= new LinkedHashSet<>(List.of(d.family()));
    Stream.of(now, before).flatMap(List::stream).filter(h -> names.contains(h.extension) || also.contains(h.family)).forEach(h -> families.add(h.family));
    return families.stream().map(f -> new Box(f, box(before, now, d, applied, f, also))).filter(b -> b.family().equals(d.family()) || !b.all().isEmpty()).toList();
  }
  private static List<Shown> box(List<Held> before, List<Held> now, Draft d, boolean applied, String family, Set<String> also){
    var own= family.equals(d.family());
    var names= d.extensions();
    var plans= own && !applied && d.verb() == Draft.Verb.set;
    var res= new ArrayList<Shown>();
    if (plans){ for (int i= 0; i < d.items().size(); i += 1){ res.add(shown(now, of(family, d.items().get(i)), State.planned, i)); } }
    if (own && !applied && d.verb() == Draft.Verb.release){ for (int i= 0; i < d.items().size(); i += 1){ if (now.stream().noneMatch(of(family, d.items().get(i))::isLike)){ res.add(shown(now, of(family, d.items().get(i)), State.absent, i)); } } }
    now.stream().filter(h -> h.family.equals(family) && (own || also.contains(family) || names.contains(h.extension)) && !(plans && names.contains(h.extension))).forEach(h -> {
      var leaves= own && !applied && !plans && (d.verb() == Draft.Verb.eradicate || names.contains(h.extension));
      var s= shown(now, h, names.indexOf(h.extension));
      var yields= !own && !applied && d.verb() == Draft.Verb.set && s.item >= 0 && s.state == State.opens;
      res.add(leaves ? shown(now, h, State.leaving, s.item) : yields ? shown(now, h, State.yields, s.item) : s);
    });
    if (applied){ before.stream().filter(h -> h.family.equals(family) && now.stream().noneMatch(h::isLike)).forEach(h -> res.add(shown(now, h, State.left, names.indexOf(h.extension)))); }
    return res.stream().sorted(Comparator.comparingInt(s -> s.item == -1 ? names.size() : s.item)).toList();
  }
  static List<Box> boxes(List<Held> now, List<Held> some){
    var families= some.stream().map(Held::family).distinct();
    return families.map(f -> new Box(f, some.stream().filter(h -> h.family.equals(f)).map(h -> shown(now, h, -1)).toList())).toList();
  }
}
