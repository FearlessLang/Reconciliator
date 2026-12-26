package fileassociations;

public final class Extension{
  private final String name;
  Extension(String name){ this.name = name; }
  public String name(){ return name; }
  @Override public boolean equals(Object other){ return other instanceof Extension e && e.name.equals(name); }
  @Override public int hashCode(){ return name.hashCode(); }
  @Override public String toString(){ return name; }
}
