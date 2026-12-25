package fileassociationmanager;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.Optional;

import fileassociations.Objective;

record Change(String extension, Optional<Opening> opening, Optional<Path> picture, Dress dress){
  Change opened(Opening o){ return new Change(extension, Optional.of(o), picture, dress); }
  Change pictured(Path p){ return new Change(extension, opening, Optional.of(p), dress); }
  Change dressed(Dress d){ return new Change(extension, opening, picture, d); }
  Pic pic(){ return picture.map(p -> Pic.dressed(p, dress, extension)).orElseGet(() -> Pic.type(extension)); }
  Objective objective(Model model){ return Library.objective(model.extension(extension), opening.orElseThrow().used(extension), made()); }
  private Path made(){
    if (picture.isPresent() && dress == Dress.plain){ return picture.get(); }
    var folder= Desk.here.ownFolder().resolve("made");
    try{
      Files.createDirectories(folder);
      return Files.write(folder.resolve(HexFormat.of().formatHex(extension.getBytes(StandardCharsets.UTF_8))+".png"), Picture.png(pic().buffered(256)));
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
}
