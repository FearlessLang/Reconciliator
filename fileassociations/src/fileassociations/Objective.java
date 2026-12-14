package fileassociations;

import java.nio.file.Path;

public record Objective(Extension extension, Path program, Path picture){
  public Objective{ Util.check(program.isAbsolute() && picture.isAbsolute(), "The Objective of the extension \""+extension.name()+"\" is not valid: the program \""+program+"\" and the picture \""+picture+"\" must both be absolute paths."); }
}
