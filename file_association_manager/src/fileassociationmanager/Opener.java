package fileassociationmanager;

import java.nio.file.Path;

public final class Opener{
  public static void main(String[] args){
    var file= Path.of(args[0]);
    Opening.remembered(Types.extension(file)).flatMap(Opening::through).ifPresentOrElse(t -> Desk.here.openThrough(file, t), () -> Desk.here.openAsked(file));
  }
}
