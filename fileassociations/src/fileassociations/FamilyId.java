package fileassociations;

public final class FamilyId{
  private final String name;
  final String stored;
  FamilyId(String name){ this(name, name); }
  FamilyId(String name, String stored){ this.name = name; this.stored = stored; }
  public String name(){ return name; }
  @Override public boolean equals(Object other){ return other instanceof FamilyId f && f.stored.equals(stored); }
  @Override public int hashCode(){ return stored.hashCode(); }
  @Override public String toString(){ return name; }
}
