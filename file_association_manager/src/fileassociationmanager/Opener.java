package fileassociationmanager;

public final class Opener{
  public static void main(String[] args){
    var file= Desk.here.opened(args);
    Opening.remembered(Types.extension(file)).flatMap(Opening::through).ifPresentOrElse(t -> Desk.here.openThrough(file, t), () -> Desk.here.openAsked(file));
  }
}
