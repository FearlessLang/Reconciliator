package fileassociationmanager;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

record Shortcut(Path target, boolean plain){
  static Optional<Shortcut> read(Path file){
    byte[] bytes;
    try{ bytes = Files.readAllBytes(file); }
    catch (IOException e){ throw new UncheckedIOException(e); }
    try{ return read(MemorySegment.ofArray(bytes)); }
    catch (IndexOutOfBoundsException | java.nio.file.InvalidPathException _){ return Optional.empty(); }
  }
  private static Optional<Shortcut> read(MemorySegment s){
    var flags= number(s, 20);
    var at= 76L + ((flags & 1) == 0 ? 0 : 2 + half(s, 76));
    var info= at;
    if ((flags & 2) != 0){ at += number(s, at); }
    var plain= (flags & 0x20) == 0;
    for (int bit= 4; bit <= 0x40; bit *= 2){
      if ((flags & bit) != 0){ at += 2 + half(s, at)*((flags & 0x80) == 0 ? 1L : 2L); }
    }
    for (var size= number(s, at); size >= 4; at += size, size = number(s, at)){
      if (number(s, at + 4) == 0xA0000001){ return Optional.of(new Shortcut(Path.of(Windows.expanded(s.getString(at + 268, StandardCharsets.UTF_16LE))), plain)); }
    }
    var local= (flags & 2) != 0 && (number(s, info + 8) & 1) != 0;
    if (!local){ return Optional.empty(); }
    var unicode= number(s, info + 4) >= 0x24;
    var base= unicode ? s.getString(info + number(s, info + 28), StandardCharsets.UTF_16LE) : ansi(s, info + number(s, info + 16));
    var rest= unicode ? s.getString(info + number(s, info + 32), StandardCharsets.UTF_16LE) : ansi(s, info + number(s, info + 24));
    return Optional.of(new Shortcut(Path.of(base+rest), plain));
  }
  private static String ansi(MemorySegment s, long at){
    var end= at;
    while (s.get(ValueLayout.JAVA_BYTE, end) != 0){ end += 1; }
    return new String(s.asSlice(at, end - at).toArray(ValueLayout.JAVA_BYTE), Charset.forName(System.getProperty("native.encoding")));
  }
  private static int number(MemorySegment s, long at){ return s.get(ValueLayout.JAVA_INT_UNALIGNED, at); }
  private static int half(MemorySegment s, long at){ return Short.toUnsignedInt(s.get(ValueLayout.JAVA_SHORT_UNALIGNED, at)); }
}
