package fileassociations;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;

final class HeadlessTest{
  public static void main(String[] args){
    LinuxAssociations.opener = () -> Optional.of(Map.of());
    var fa= new FileAssociations(null, null, null, null, () -> new IllegalStateException("NoScreen"), () -> new IllegalStateException("NoOpener"), null, _ -> { throw new AssertionError(); });
    var o= Rig.objective(Rig.one, Path.of(args[0], "editor"), Path.of(args[0], "picture.png"));
    List<Runnable> calls= List.of(() -> fa.setExtensions(Rig.familyId, List.of(), List.of(o)), () -> fa.releaseExtensions(Rig.familyId, List.of(Rig.one)), () -> fa.eradicateAll(Rig.familyId), fa::associations);
    for (var c : calls){
      try{ c.run(); System.out.println("done"); }
      catch (IllegalStateException e){ System.out.println(e.getMessage()); }
    }
  }
  @Test void withNoScreenEveryCallEndsWithNoScreen(){
    var java= Path.of(System.getProperty("java.home"), "bin", "java").toString();
    var p= Util.of(new ProcessBuilder(java, "-ea", "-Djava.awt.headless=true", "-cp", System.getProperty("java.class.path"), HeadlessTest.class.getName(), System.getProperty("java.io.tmpdir")).redirectErrorStream(true)::start);
    var out= new String(Util.of(() -> p.getInputStream().readAllBytes()), StandardCharsets.UTF_8);
    assertEquals(0, p.onExit().join().exitValue());
    assertEquals("NoScreen\nNoScreen\nNoScreen\nNoScreen\n", out);
  }
}
