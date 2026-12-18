package fileassociations;

public final class AbstractIcon{
  private final String text;
  AbstractIcon(String text){ this.text = text; }
  @Override public String toString(){ return text; }
}
