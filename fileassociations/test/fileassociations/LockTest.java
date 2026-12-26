package fileassociations;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class LockTest{
  @TempDir Path tmp;
  public static void main(String[] args){
    var folder= Path.of(args[0]);
    try (var ch= FileChannel.open(folder.resolve("mimeapps.list"), StandardOpenOption.WRITE); var _= ch.lock()){
      Util.ofV(() -> Files.createFile(folder.resolve("held")));
      until(() -> Files.exists(folder.resolve("release")));
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  static void until(BooleanSupplier ok){
    try{ for (var i= 0; !ok.getAsBoolean(); i += 1){ assertTrue(i < 1500); Thread.sleep(20); } }
    catch (InterruptedException e){ throw new AssertionError(e); }
  }
  @Test void aFileThatAnotherProgramLocksIsChangedOnlyAfterThatProgramUnlocksIt() throws Exception{
    var file= tmp.resolve("mimeapps.list");
    Util.write(file, "before\n");
    var java= Path.of(System.getProperty("java.home"), "bin", "java").toString();
    var first= new ProcessBuilder(java, "-ea", "-cp", System.getProperty("java.class.path"), LockTest.class.getName(), tmp.toString()).inheritIO().start();
    until(() -> Files.exists(tmp.resolve("held")));
    var writer= new Thread(() -> Util.write(file, "after\n"));
    writer.start();
    writer.join(500);
    writer.interrupt();
    writer.join(500);
    assertTrue(writer.isAlive());
    if (!Util.isWindows()){ assertEquals("before\n", Files.readString(file)); }
    Files.createFile(tmp.resolve("release"));
    writer.join();
    assertEquals(0, first.waitFor());
    assertEquals("after\n", Files.readString(file));
  }
}
