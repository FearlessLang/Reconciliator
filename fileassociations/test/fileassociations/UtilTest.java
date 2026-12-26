package fileassociations;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.condition.OS.WINDOWS;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.io.TempDir;

final class UtilTest{
  @Test void aWrongFamilyIdOrExtensionIsAnIllegalArgument(){
    for (var n : List.of("CSV", "", "tar.gz", "a-b")){ assertThrows(IllegalArgumentException.class, () -> FileAssociations.extension(n), n); }
    for (var n : List.of("Fassoc", "", "fassoc1", "dyn", "public", "drive", "virtualstore", "a.b")){ assertThrows(IllegalArgumentException.class, () -> FileAssociations.familyId(n), n); }
    assertEquals("a".repeat(300)+"4", FileAssociations.extension("a".repeat(300)+"4").name());
    assertEquals(Path.of("a.png").toAbsolutePath(), FileAssociations.path(Path.of("a.png")).javaPath());
    assertEquals("a".repeat(300), FileAssociations.familyId("a".repeat(300)).name());
    assertEquals("csv", FileAssociations.familyId("csv").toString());
  }
  @Test void aPathRoundTripsThroughItsStoredBytes(){
    var paths= Util.isWindows() ? List.of(Path.of("C:\\pictures\\a b.png"), Path.of("\\\\server\\share\\a b.png")) : List.of(Path.of("/pictures/a b.png"));
    for (var p : paths){ assertEquals(Optional.of(p), Util.path(Util.bytes(p))); }
    assertEquals("C:\\a.png", Util.windowsString(Util.windowsBytes("C:\\a.png")));
    assertEquals(0, Util.windowsBytes("C:\\a.png")[1]);
  }
  @Test void aPathShowsAsTheBase16OfItsBytes(){
    var p= FileAssociations.path(Path.of("a b"));
    assertEquals("Base16:"+HexFormat.of().withUpperCase().formatHex(p.bytes()), p.toString());
    if (!Util.isWindows()){ assertEquals("Base16:2F612062", FileAssociations.path(Path.of("/a b")).base16()); }
  }
  @Test void aToolOfTheDeskThatFailsIsABrokenEnvironment(){
    assertEquals("Broken Environment", assertThrows(Error.class, () -> Util.req(List.of("false"))).getMessage());
    assertEquals("Broken Environment", assertThrows(Error.class, () -> Util.req(List.of(Path.of("missing").toAbsolutePath().toString()))).getMessage());
  }
  @Test void storedBytesThatAreNotAnAbsolutePathAreNoPath(){
    var stored= Util.isWindows() ? List.of(Util.windowsBytes("A"), Util.windowsBytes("/\0a")) : List.of(new byte[]{0x41}, new byte[]{0x2f, 0, 0x61});
    stored.forEach(b -> assertEquals(Optional.empty(), Util.filePath(b)));
    assertEquals(Optional.empty(), Util.path(new byte[0]));
    var p= Path.of("/tmp/a b").toAbsolutePath();
    assertEquals(Optional.of(p), Util.filePath(Util.bytes(p)).map(FilePath::javaPath));
  }
  @Test void theBytesOfAPathAreTheSameWhenItIsAFolder(@TempDir Path tmp){
    var p= tmp.resolve("a.png");
    var before= Util.bytes(p);
    Util.ofV(() -> Files.createDirectories(p));
    assertArrayEquals(before, Util.bytes(p));
  }
  @DisabledOnOs(WINDOWS) @Test void aWrittenFileKeepsItsPermissions(@TempDir Path tmp){
    var file= tmp.resolve("shared.txt");
    Util.write(file, "a");
    var shared= PosixFilePermissions.fromString("rw-r--r--");
    Util.ofV(() -> Files.setPosixFilePermissions(file, shared));
    Util.write(file, "b");
    assertEquals(shared, Util.of(() -> Files.getPosixFilePermissions(file)));
  }
  @DisabledOnOs(WINDOWS) @Test void aNewFileGetsThePermissionsThatEveryProgramGivesToANewFile(@TempDir Path tmp){
    Util.write(tmp.resolve("written.txt"), "a");
    var made= Util.of(() -> Files.createFile(tmp.resolve("made.txt")));
    assertEquals(Util.of(() -> Files.getPosixFilePermissions(made)), Util.of(() -> Files.getPosixFilePermissions(tmp.resolve("written.txt"))));
  }
}
