package fileassociations;

import java.util.Arrays;

public final class AbstractIcon{
  private final byte[] bytes;
  AbstractIcon(byte[] bytes){ this.bytes = bytes; }
  @Override public boolean equals(Object other){ return other instanceof AbstractIcon i && Arrays.equals(i.bytes, bytes); }
  @Override public int hashCode(){ return Arrays.hashCode(bytes); }
}
