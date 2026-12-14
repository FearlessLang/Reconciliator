package fileassociations;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

interface Desk{
  record Obstacles(List<Path> notWritable, List<Extension> blocked){
    boolean none(){ return notWritable.isEmpty() && blocked.isEmpty(); }
  }
  List<Kept> inEffect(FamilyId familyId);
  byte[] icon(FamilyId familyId, Kept kept);
  Optional<List<byte[]>> madeIcon(FileAssociations fa, Path picture);
  List<Kept> stored(FamilyId familyId);
  List<FamilyId> families();
  Obstacles obstacles(FamilyId familyId, Map<Objective,List<byte[]>> icons);
  Obstacles commit(FamilyId familyId, Map<Objective,List<byte[]>> icons);
  Obstacles release(FamilyId familyId, Predicate<String> gone);
  default Obstacles eradicate(FamilyId familyId){ return release(familyId, _ -> true); }
}
