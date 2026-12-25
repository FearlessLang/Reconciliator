package fileassociations;

import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.IntFunction;
import java.util.function.Predicate;
import java.util.function.Supplier;

interface Desk{
  record Change(List<Path> notWritable, List<String> blocked, Runnable commit){
    boolean able(){ return notWritable.isEmpty() && blocked.isEmpty(); }
    Change done(){ commit.run(); return this; }
  }
  record Obstacles(List<Path> notWritable, List<String> blocked){
    boolean none(){ return notWritable.isEmpty() && blocked.isEmpty(); }
  }
  record Shown(Kept kept, ByteBuffer icon){}
  List<Shown> inEffect(FamilyId familyId);
  List<IconAssociation> associations();
  List<byte[]> madeIcon(IntFunction<byte[]> drawn);
  default Obstacles obstacles(FamilyId familyId, Map<Objective,List<byte[]>> icons){ throw new AssertionError(); }
  default Obstacles commit(FamilyId familyId, Map<Objective,List<byte[]>> icons){ throw new AssertionError(); }
  default Obstacles release(FamilyId familyId, Predicate<String> gone, boolean everything){ throw new AssertionError(); }
  default Change toSet(FamilyId familyId, Map<Objective,List<byte[]>> icons){
    var o= obstacles(familyId, icons);
    return new Change(o.notWritable(), o.blocked(), () -> commit(familyId, icons));
  }
  default Change toRelease(FamilyId familyId, Predicate<String> gone, boolean everything){
    var o= release(familyId, gone, everything);
    return new Change(o.notWritable(), o.blocked(), () -> {});
  }
  Optional<Map<String,String>> opener();
  default <T> T call(Map<String,String> environment, Supplier<T> body){ return body.get(); }
}
