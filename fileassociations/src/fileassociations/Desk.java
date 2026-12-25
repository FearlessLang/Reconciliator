package fileassociations;

import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.Supplier;

interface Desk{
  record Obstacles(List<Path> notWritable, List<String> blocked){
    boolean none(){ return notWritable.isEmpty() && blocked.isEmpty(); }
  }
  record Shown(Kept kept, ByteBuffer icon){}
  List<Shown> inEffect(FamilyId familyId);
  List<IconAssociation> associations();
  Optional<List<byte[]>> madeIcon(FileAssociations fa, Path picture);
  List<Kept> stored(FamilyId familyId);
  Obstacles obstacles(FamilyId familyId, Map<Objective,List<byte[]>> icons);
  default boolean needsPerson(FamilyId familyId, Objective objective){ return false; }
  Obstacles commit(FamilyId familyId, Map<Objective,List<byte[]>> icons);
  Obstacles release(FamilyId familyId, Predicate<String> gone);
  Obstacles eradicate(FamilyId familyId);
  Optional<Map<String,String>> opener();
  default <T> T call(Map<String,String> environment, Supplier<T> body){ return body.get(); }
}
