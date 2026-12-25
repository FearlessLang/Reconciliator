package fileassociationmanager;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import fileassociations.Extension;
import fileassociations.Objective;

record Change(String extension, Optional<Opening> opening, Optional<Path> picture, Dress dress){
  Change opened(Opening o){ return new Change(extension, Optional.of(o), picture, dress); }
  Change pictured(Path p){ return new Change(extension, opening, Optional.of(p), dress); }
  Change dressed(Dress d){ return new Change(extension, opening, picture, d); }
  Pic pic(){ return picture.map(p -> Pic.dressed(p, dress, extension)).orElseGet(() -> Pic.type(extension)); }
  Objective objective(Extension e){ return Library.objective(e, opening.orElseThrow().command(), picture.isPresent() && dress == Dress.plain ? picture.get() : stored(Picture.png(pic().buffered(256)))); }
  static Path stored(byte[] png){
    var folder= Desk.here.ownFolder().resolve("made");
    try{
      Files.createDirectories(folder);
      return Files.write(folder.resolve(java.util.UUID.nameUUIDFromBytes(png)+".png"), png);
    }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
}
