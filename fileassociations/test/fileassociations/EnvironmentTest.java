package fileassociations;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

final class EnvironmentTest{
  public static void main(String[] args){ associations().forEach(System.out::println); }
  private static List<String> associations(){
    var fa= new FileAssociations(null, null, null, null, () -> new IllegalStateException("NoScreen"), () -> new IllegalStateException("NoOpener"), null, _ -> { throw new AssertionError(); });
    return fa.associations().stream().map(String::valueOf).filter(a -> !a.contains("fassoc")).toList();
  }
  @Test void onWindowsTheEnvironmentVariablesOfTheCallerChangeNoCall(){
    if (!Util.isWindows()){ return; }
    var java= Path.of(System.getProperty("java.home"), "bin", "java").toString();
    var pb= new ProcessBuilder(java, "-ea", "--enable-native-access=ALL-UNNAMED", "-cp", System.getProperty("java.class.path"), EnvironmentTest.class.getName());
    List.of("PATH", "USERPROFILE", "TEMP", "TMP").forEach(n -> pb.environment().put(n, "C:\\nowhere"));
    var p= Util.of(pb.redirectErrorStream(true)::start);
    var out= new String(Util.of(() -> p.getInputStream().readAllBytes()), StandardCharsets.UTF_8);
    assertEquals(0, p.onExit().join().exitValue());
    assertEquals(associations(), out.lines().toList());
  }
}
