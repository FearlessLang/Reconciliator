package fileassociations;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class UtilTest{
  @Test void aWrongFamilyIdOrExtensionIsAnIllegalArgument(){
    for (var n : List.of("CSV", "", "abcdefghijklmno", "tar.gz")){ assertThrows(IllegalArgumentException.class, () -> new Extension(n), n); }
    for (var n : List.of("abcdefghijklmnopqrstuvwxy", "Fassoc", "", "fassoc1")){ assertThrows(IllegalArgumentException.class, () -> FileAssociations.familyId(n), n); }
    assertEquals("abcdefghijklm4", new Extension("abcdefghijklm4").name());
    var absolute= Path.of("a.png").toAbsolutePath();
    assertEquals("The Objective of the extension \"csv\" is not valid: the program \"editor\" and the picture \""+absolute+"\" must both be absolute paths.", assertThrows(IllegalArgumentException.class, () -> new Objective(new Extension("csv"), Path.of("editor"), absolute)).getMessage());
    assertThrows(IllegalArgumentException.class, () -> new Objective(new Extension("csv"), absolute, Path.of("a.png")));
    assertEquals("abcdefghijklmnopqrstuvwx", FileAssociations.familyId("abcdefghijklmnopqrstuvwx").name());
  }
  @Test void aPathRoundTripsThroughItsStoredBytes(){
    var p= Util.isWindows() ? Path.of("C:\\pictures\\a b.png") : Path.of("/pictures/a b.png");
    assertEquals(Optional.of(p), Util.path(Util.bytes(p)));
    assertEquals("C:\\a.png", Util.windowsString(Util.windowsBytes("C:\\a.png")));
    assertEquals(0, Util.windowsBytes("C:\\a.png")[1]);
  }
  @Test void aToolOfTheDeskThatFailsIsABrokenEnvironment(){
    assertEquals("Broken Environment", assertThrows(Error.class, () -> Util.req(List.of("false"))).getMessage());
    assertEquals("Broken Environment", assertThrows(Error.class, () -> Util.req(List.of(Path.of("missing").toAbsolutePath().toString()))).getMessage());
  }
  @Test void storedBytesThatAreNotAnAbsolutePathAreNoPath(){
    assertEquals(Optional.empty(), Util.unhex("41"));
    assertEquals(Optional.empty(), Util.unhex("2f0061"));
    assertEquals(Optional.empty(), Util.path(new byte[0]));
    var p= Path.of("/tmp/a b").toAbsolutePath();
    assertEquals(Optional.of(p), Util.unhex(Util.hex(p)));
  }
  @Test void theBytesOfAPathAreTheSameWhenItIsAFolder(@TempDir Path tmp){
    var p= tmp.resolve("a.png");
    var before= Util.bytes(p);
    Util.ofV(() -> Files.createDirectories(p));
    assertArrayEquals(before, Util.bytes(p));
  }
  @Test void aWrittenFileKeepsItsPermissions(@TempDir Path tmp){
    if (Util.isWindows()){ return; }
    var file= tmp.resolve("shared.txt");
    Util.write(file, "a");
    var shared= PosixFilePermissions.fromString("rw-r--r--");
    Util.ofV(() -> Files.setPosixFilePermissions(file, shared));
    Util.write(file, "b");
    assertEquals(shared, Util.of(() -> Files.getPosixFilePermissions(file)));
  }
}
