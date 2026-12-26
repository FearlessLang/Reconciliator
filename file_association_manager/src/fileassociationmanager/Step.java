package fileassociationmanager;

import java.util.List;
import java.util.Optional;

record Step(String title, String text, String look, List<Draft> needs, Optional<Draft> does, Optional<String> error, List<Held> scene, boolean easy, boolean runs){
  static Step of(String title, String text, String look){ return new Step(title, text, look, List.of(), Optional.empty(), Optional.empty(), List.of(), false, true); }
  Step needs(Draft... all){ return new Step(title, text, look, List.of(all), does, error, scene, easy, runs); }
  Step does(Draft d){ return new Step(title, text, look, needs, Optional.of(d), error, scene, easy, runs); }
  Step fails(String error){ return new Step(title, text, look, needs, does, Optional.of(error), scene, easy, runs); }
  Step scene(Held... scene){ return new Step(title, text, look, needs, does, error, List.of(scene), easy, runs); }
  Step basic(){ return new Step(title, text, look, needs, does, error, scene, true, runs); }
  Step told(){ return new Step(title, text, look, needs, does, error, scene, easy, false); }
  List<Held> before(Os os){
    var res= scene;
    for (var d : needs){ res = Held.after(res, d, os); }
    return res;
  }
  List<Held> after(Os os){ return error.isPresent() || does.isEmpty() ? before(os) : Held.after(before(os), does.get(), os); }
}
