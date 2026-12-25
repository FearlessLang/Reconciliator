package fileassociationmanager;

import java.io.IOException;
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

record Found(int count, Path example){
  private static final Set<String> skipped= Set.of("node_modules", "target", "build", "out", "bin", "appdata", "library");
  static Map<String,Found> files(){
    var res= new HashMap<String,Found>();
    var end= System.nanoTime() + 4_000_000_000L;
    Desk.here.personalFolders().forEach(f -> walk(f, res, end));
    return Map.copyOf(res);
  }
  private static void walk(Path folder, Map<String,Found> res, long end){
    try{
      Files.walkFileTree(folder, Set.<FileVisitOption>of(), 7, new SimpleFileVisitor<>(){
        @Override public FileVisitResult preVisitDirectory(Path d, BasicFileAttributes a){
          var name= d.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
          return System.nanoTime() > end ? FileVisitResult.TERMINATE : !d.equals(folder) && (name.startsWith(".") || skipped.contains(name)) ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
        }
        @Override public FileVisitResult visitFile(Path f, BasicFileAttributes a){
          if (a.isRegularFile() && !f.toFile().isHidden()){ res.merge(Types.extension(f), new Found(1, f), (x, _) -> new Found(x.count() + 1, x.example())); }
          return FileVisitResult.CONTINUE;
        }
        @Override public FileVisitResult visitFileFailed(Path f, IOException e){ return FileVisitResult.CONTINUE; }
        @Override public FileVisitResult postVisitDirectory(Path d, IOException e){ return FileVisitResult.CONTINUE; }
      });
    }
    catch (IOException _){}
  }
}
