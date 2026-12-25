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
  record Shown(String extension, FilePath program, ByteBuffer icon){
    Shown(Kept kept, ByteBuffer icon){ this(kept.extension(), kept.program(), icon); }
  }
  List<Shown> inEffect(FamilyId familyId);
  List<IconAssociation> associations();
  List<byte[]> madeIcon(IntFunction<byte[]> drawn);
  Change toSet(FamilyId familyId, Map<Objective,List<byte[]>> icons);
  Change toRelease(FamilyId familyId, Predicate<String> gone, boolean everything);
  Optional<Map<String,String>> opener();
  default <T> T call(Map<String,String> environment, Supplier<T> body){ return body.get(); }
}
