package fileassociations;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.HexFormat;

public final class FilePath{
  private final byte[] bytes;
  FilePath(byte[] bytes){ this.bytes = bytes.clone(); }
  public byte[] bytes(){ return bytes.clone(); }
  public String base16(){ return "Base16:"+HexFormat.of().withUpperCase().formatHex(bytes); }
  public Path javaPath(){ return Util.path(bytes).orElseThrow(); }
  @Override public boolean equals(Object other){ return other instanceof FilePath p && Arrays.equals(p.bytes, bytes); }
  @Override public int hashCode(){ return Arrays.hashCode(bytes); }
  @Override public String toString(){ return base16(); }
}
