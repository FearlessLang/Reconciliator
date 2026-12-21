package fileassociations;

public record Extension(String name){
  public Extension{ Util.check(name.matches("[a-z0-9]+")); }
}
