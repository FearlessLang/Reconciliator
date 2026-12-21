package fileassociations;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class EnvironmentTest{
  @TempDir Path tmp;
  Rig rig;
  @BeforeEach void desk(){ rig = new Rig(tmp); }
  @AfterEach void restored(){ rig.close(); }
  public static void main(String[] args){ associations().forEach(System.out::println); }
  private static List<String> associations(){
    var fa= new FileAssociations(null, null, null, null, () -> new IllegalStateException("NoScreen"), () -> new IllegalStateException("NoOpener"), null, _ -> { throw new AssertionError(); });
    return fa.associations().stream().map(String::valueOf).filter(a -> a.contains("fassoc")).toList();
  }
  @Test void onWindowsTheEnvironmentVariablesOfTheCallerChangeNoCall(){
    if (!Util.isWindows()){ return; }
    var command= HexFormat.ofDelimiter(",").formatHex(Util.windowsBytes("\"%USERPROFILE%\\fassocprogram.exe\" \"%1\"\0"));
    rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\.fassocone", "", "otherProgram.fassocone")+"\r\n["+Rig.hkcu+"Classes\\otherProgram.fassocone\\shell\\open\\command]\r\n@=hex(2):"+command+"\r\n");
    var java= Path.of(System.getProperty("java.home"), "bin", "java").toString();
    var pb= new ProcessBuilder(java, "-ea", "--enable-native-access=ALL-UNNAMED", "-cp", System.getProperty("java.class.path"), EnvironmentTest.class.getName());
    List.of("PATH", "USERPROFILE", "TEMP", "TMP").forEach(n -> pb.environment().put(n, "C:\\nowhere"));
    var p= Util.of(pb.redirectErrorStream(true)::start);
    var out= new String(Util.of(() -> p.getInputStream().readAllBytes()), StandardCharsets.UTF_8);
    assertEquals(0, p.onExit().join().exitValue());
    var mine= associations();
    assertEquals(1, mine.stream().filter(a -> a.contains(FileAssociations.path(Path.of(System.getenv("USERPROFILE"), "fassocprogram.exe")).base16())).count());
    assertEquals(mine, out.lines().toList());
  }
}
