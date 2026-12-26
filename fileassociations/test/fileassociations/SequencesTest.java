package fileassociations;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class SequencesTest{
  private static final List<FamilyId> families= List.of(Rig.familyId, Rig.otherFamilyId);
  @TempDir Path tmp;
  @Test void afterEachCallOfARandomSequenceTheLastSetOfAnExtensionIsInEffectAndNothingStaysAtTheEnd(){
    var rig= new Rig(tmp);
    try{ for (var seed : List.of(1, 2, 3, 4, 5, 6)){ sequence(rig, new Random(seed)); } }
    finally{ rig.close(); }
  }
  private static void sequence(Rig rig, Random r){
    var before= rig.snapshot();
    var kept= new HashMap<Extension,LinkedHashMap<FamilyId,Objective>>();
    Rig.extensions.forEach(e -> kept.put(e, new LinkedHashMap<>()));
    var calls= new ArrayList<String>();
    for (var i= 0; i < 6; i += 1){
      var f= families.get(r.nextInt(2));
      var es= Rig.extensions.stream().filter(_ -> r.nextInt(3) > 0).toList();
      if (r.nextInt(3) == 0){
        calls.add("release "+f+" "+es);
        rig.fa(true).releaseExtensions(f, es);
        es.forEach(e -> kept.get(e).remove(f));
      }
      else{
        var os= es.stream().map(e -> rig.objective(e, r.nextBoolean() ? "editor" : "viewer", 1 + r.nextInt(2))).toList();
        calls.add("set "+f+" "+os.stream().map(o -> o.extension()+" "+o.program().javaPath().getFileName()+" "+o.picture().javaPath().getFileName()).toList());
        rig.fa(true).setExtensions(f, os, List.of());
        os.forEach(o -> set(kept.get(o.extension()), f, o));
      }
      var expected= kept.entrySet().stream().sorted(Map.Entry.comparingByKey(Comparator.comparing(Extension::name))).flatMap(e -> e.getValue().entrySet().stream().map(k -> k.getKey()+" "+Kept.of(k.getValue()))).toList();
      assertEquals(expected, rig.fa(true).associations().stream().filter(a -> families.contains(a.familyId())).map(a -> a.familyId()+" "+Rig.kept(a)).toList(), calls.toString());
      kept.forEach((e, all) -> all.values().stream().findFirst().ifPresent(o -> assertEquals(Optional.of(o.program().javaPath()), rig.opener(e), calls.toString())));
    }
    families.forEach(rig.fa(true)::eradicateAll);
    assertEquals(before, rig.snapshot(), calls.toString());
  }
  private static void set(LinkedHashMap<FamilyId,Objective> kept, FamilyId f, Objective o){
    if (o.equals(kept.get(f)) && o.equals(kept.firstEntry().getValue())){ return; }
    if (Util.isWindows()){ kept.clear(); }
    kept.putFirst(f, o);
  }
}
