package fileassociations;

import java.nio.file.Path;

record Kept(String extension, Path program){
  static Kept of(Objective o){ return new Kept(o.extension().name(), o.program()); }
}
