package fileassociations;

import java.util.List;

public final class FamilyId{
  private final String name;
  FamilyId(String name){ this.name = name; }
  public String name(){ return name; }
  boolean made(){ return name.matches("[a-z]+") && !List.of("dyn", "public").contains(name); }
  @Override public boolean equals(Object other){ return other instanceof FamilyId f && f.name.equals(name); }
  @Override public int hashCode(){ return name.hashCode(); }
  @Override public String toString(){ return name; }
}
