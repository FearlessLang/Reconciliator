package fileassociations;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

interface Desk{
  record Obstacles(List<Path> notWritable, List<Extension> blocked){
    boolean none(){ return notWritable.isEmpty() && blocked.isEmpty(); }
  }
  List<Objective> inEffect(FamilyId familyId);
  byte[] icon(FamilyId familyId, Objective objective);
  Optional<List<byte[]>> madeIcon(FileAssociations fa, Path picture);
  List<Objective> stored(FamilyId familyId);
  List<FamilyId> families();
  Obstacles obstacles(FamilyId familyId, Map<Objective,List<byte[]>> icons);
  Obstacles commit(FamilyId familyId, Map<Objective,List<byte[]>> icons);
  Obstacles release(FamilyId familyId, Predicate<Extension> gone, Set<Path> programs);
  default Obstacles eradicate(FamilyId familyId, Set<Path> programs){ return release(familyId, _ -> true, programs); }
}
