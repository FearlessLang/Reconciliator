package fileassociations;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

interface Desk{
  record Obstacles(List<Path> notWritable, List<String> blocked){
    boolean none(){ return notWritable.isEmpty() && blocked.isEmpty(); }
  }
  List<IconAssociation> inEffect(FamilyId familyId);
  List<IconAssociation> associations();
  Optional<List<byte[]>> madeIcon(FileAssociations fa, Path picture);
  List<Kept> stored(FamilyId familyId);
  Obstacles obstacles(FamilyId familyId, Map<Objective,List<byte[]>> icons);
  Obstacles commit(FamilyId familyId, Map<Objective,List<byte[]>> icons);
  Obstacles release(FamilyId familyId, Predicate<String> gone);
  Obstacles eradicate(FamilyId familyId);
}
