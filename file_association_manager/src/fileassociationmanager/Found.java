package fileassociationmanager;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

record Found(int count, Path example){
  private static final Set<String> skipped= Set.of("node_modules", "target", "build", "out", "bin", "appdata", "library");
  static Map<String,Found> files(){
    var res= new HashMap<String,Found>();
    Desk.here.personalFolders().forEach(f -> walk(f, res, System.nanoTime() + 2_000_000_000L));
    return Map.copyOf(res);
  }
  private static boolean isSkipped(String name){ return name.startsWith(".") || skipped.contains(name); }
  private static void walk(Path folder, Map<String,Found> res, long end){
    try{
      Files.walkFileTree(folder, Set.<FileVisitOption>of(), 7, new SimpleFileVisitor<>(){
        @Override public FileVisitResult preVisitDirectory(Path d, BasicFileAttributes a){
          return System.nanoTime() > end ? FileVisitResult.TERMINATE : !d.equals(folder) && isSkipped(d.getFileName().toString().toLowerCase(Locale.ROOT)) ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
        }
        @Override public FileVisitResult visitFile(Path f, BasicFileAttributes a){
          if (!a.isDirectory() && Types.extension(f).matches("[a-z0-9]+") && !f.toFile().isHidden()){ res.merge(Types.extension(f), new Found(1, f), (x, _) -> new Found(x.count() + 1, x.example())); }
          return FileVisitResult.CONTINUE;
        }
        @Override public FileVisitResult visitFileFailed(Path f, IOException e){ return FileVisitResult.CONTINUE; }
        @Override public FileVisitResult postVisitDirectory(Path d, IOException e){ return FileVisitResult.CONTINUE; }
      });
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
}
