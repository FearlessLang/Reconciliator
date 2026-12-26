package fileassociationmanager;

import java.util.List;
import java.util.Optional;

record Step(String title, String text, String look, List<Draft> needs, Optional<Draft> does, Optional<String> error, List<Held> scene, boolean easy, boolean runs, boolean waits){
  static Step of(String title, String text, String look){ return new Step(title, text, look, List.of(), Optional.empty(), Optional.empty(), List.of(), false, true, false); }
  Step needs(Draft... all){ return new Step(title, text, look, List.of(all), does, error, scene, easy, runs, waits); }
  Step does(Draft d){ return new Step(title, text, look, needs, Optional.of(d), error, scene, easy, runs, waits); }
  Step fails(String error){ return new Step(title, text, look, needs, does, Optional.of(error), scene, easy, runs, waits); }
  Step scene(Held... scene){ return new Step(title, text, look, needs, does, error, List.of(scene), easy, runs, waits); }
  Step basic(){ return new Step(title, text, look, needs, does, error, scene, true, runs, waits); }
  Step told(){ return new Step(title, text, look, needs, does, error, scene, easy, false, waits); }
  Step choosing(){ return new Step(title, text, look, needs, does, error, scene, easy, runs, true); }
  private boolean isLike(Held h){ return scene.stream().anyMatch(s -> s.isForeign() == h.isForeign() && (does.orElseThrow().verb() == Draft.Verb.eradicate ? s.family().equalsIgnoreCase(h.family()) : s.extension().equals(h.extension()))); }
  List<Held> found(Os os, List<Held> now){
    var res= os == Os.here ? now.stream().filter(this::isLike).toList() : List.<Held>of();
    return res.stream().filter(h -> h.family().equals(res.getFirst().family())).toList();
  }
  List<Held> before(Os os, List<Held> now){
    var found= found(os, now);
    var res= found.isEmpty() ? scene : found;
    for (var d : needs){ res = Held.after(res, d, os); }
    return res;
  }
  List<Held> after(Os os, List<Held> now){ return error.isPresent() || does.isEmpty() ? before(os, now) : Held.after(before(os, now), does.get(), os); }
}
