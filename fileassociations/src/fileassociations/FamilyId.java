package fileassociations;

public final class FamilyId{
  private final String name;
  FamilyId(String name){ this.name = name; }
  public String name(){ return name; }
  @Override public boolean equals(Object other){ return other instanceof FamilyId f && f.name.equals(name); }
  @Override public int hashCode(){ return name.hashCode(); }
  @Override public String toString(){ return name; }
}
