package fileassociations;

import java.nio.file.Path;

record Kept(String extension, Path program, Path picture){
  static Kept of(Objective o){ return new Kept(o.extension().name(), o.program(), o.picture()); }
}
