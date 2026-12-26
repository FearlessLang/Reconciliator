package fileassociationmanager;

import java.util.List;
import java.util.Optional;

record Step(String title, String text, String look, Optional<Draft> needs, Optional<Draft> does, Optional<String> error, List<Held> scene, boolean easy, boolean runs){
  static Step of(String title, String text, String look){ return new Step(title, text, look, Optional.empty(), Optional.empty(), Optional.empty(), List.of(), false, true); }
  Step needs(Draft d){ return new Step(title, text, look, Optional.of(d), does, error, scene, easy, runs); }
  Step does(Draft d){ return new Step(title, text, look, needs, Optional.of(d), error, scene, easy, runs); }
  Step fails(String error){ return new Step(title, text, look, needs, does, Optional.of(error), scene, easy, runs); }
  Step scene(Held... scene){ return new Step(title, text, look, needs, does, error, List.of(scene), easy, runs); }
  Step basic(){ return new Step(title, text, look, needs, does, error, scene, true, runs); }
  Step told(){ return new Step(title, text, look, needs, does, error, scene, easy, false); }
  List<Held> before(Os os){ return needs.map(d -> Held.after(scene, d, os)).orElse(scene); }
  List<Held> after(Os os){ return error.isPresent() || does.isEmpty() ? before(os) : Held.after(before(os), does.get(), os); }
}
