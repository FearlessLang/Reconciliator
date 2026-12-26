package fileassociationmanager;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import java.util.stream.Stream;

final class Windows{
  static final String user= "HKEY_CURRENT_USER\\";
  static final String machine= "HKEY_LOCAL_MACHINE\\";
  static final String classes= "HKEY_CLASSES_ROOT\\";
  private static final int nameMax= 16384;
  private static final Map<String,MethodHandle> handles= new ConcurrentHashMap<>();
  private static final class Native{
    @SuppressWarnings("restricted") static final SymbolLookup lib= Stream.of("advapi32.dll", "kernel32.dll", "version.dll", "shell32.dll", "ole32.dll", "user32.dll", "shlwapi.dll", "dwmapi.dll", "comdlg32.dll", "gdi32.dll").map(l -> SymbolLookup.libraryLookup(l, Arena.global())).reduce(SymbolLookup::or).orElseThrow();
  }
  static int call(String function, Object... args){ return (int)called(ValueLayout.JAVA_INT, function, args); }
  @SuppressWarnings("restricted") private static MethodHandle handle(MemorySegment function, MemoryLayout result, Object... args){
    return Linker.nativeLinker().downcallHandle(function, FunctionDescriptor.of(result, Stream.of(args).map(a -> a instanceof Integer ? ValueLayout.JAVA_INT : a instanceof Long ? ValueLayout.JAVA_LONG : ValueLayout.ADDRESS).toArray(MemoryLayout[]::new)));
  }
  private static Object called(MemoryLayout result, String function, Object... args){
    var handle= handles.computeIfAbsent(function, f -> handle(Native.lib.find(f).orElseThrow(), result, args));
    try{ return handle.invokeWithArguments(args); }
    catch (Throwable e){ throw new AssertionError(e); }
  }
  @SuppressWarnings("restricted") private static int method(int index, Object... args){
    var table= ((MemorySegment)args[0]).reinterpret(8).get(ValueLayout.ADDRESS, 0).reinterpret(8L*index + 8);
    try{ return (int)handle(table.getAtIndex(ValueLayout.ADDRESS, index), ValueLayout.JAVA_INT, args).invokeWithArguments(args); }
    catch (Throwable e){ throw new AssertionError(e); }
  }
  static Optional<BufferedImage> icon(Path file, int size){
    try (var arena= Arena.ofConfined()){
      call("CoInitializeEx", MemorySegment.NULL, 2);
      var id= arena.allocate(16);
      call("CLSIDFromString", wide(arena, "{BCC18B79-BA16-442F-80C4-8A59C30C463B}"), id);
      var res= arena.allocate(ValueLayout.ADDRESS);
      if (call("SHCreateItemFromParsingName", wide(arena, file.toString()), MemorySegment.NULL, id, res) != 0){ return Optional.empty(); }
      var item= res.get(ValueLayout.ADDRESS, 0);
      var made= method(3, item, (long)size << 32 | size, 4, res) == 0;
      method(2, item);
      return made ? Optional.of(pixels(arena, res.get(ValueLayout.ADDRESS, 0))) : Optional.empty();
    }
  }
  static Optional<BufferedImage> extracted(String file, int index, int size){
    try (var arena= Arena.ofConfined()){
      var res= arena.allocate(ValueLayout.ADDRESS);
      if (call("PrivateExtractIconsW", wide(arena, file), index, size, size, res, arena.allocate(ValueLayout.JAVA_INT), 1, 0) != 1){ return Optional.empty(); }
      var icon= res.get(ValueLayout.ADDRESS, 0);
      if (icon.equals(MemorySegment.NULL)){ return Optional.empty(); }
      var about= arena.allocate(32, 8);
      call("GetIconInfo", icon, about);
      call("DestroyIcon", icon);
      var mask= pixels(arena, about.get(ValueLayout.ADDRESS, 16));
      if (about.get(ValueLayout.ADDRESS, 24).equals(MemorySegment.NULL)){ return Optional.empty(); }
      var color= pixels(arena, about.get(ValueLayout.ADDRESS, 24));
      var w= color.getWidth();
      var all= IntStream.range(0, w*color.getHeight());
      if (all.anyMatch(i -> color.getRGB(i%w, i/w) >>> 24 > 0)){ return Optional.of(color); }
      IntStream.range(0, w*color.getHeight()).filter(i -> (mask.getRGB(i%w, i/w) & 0xFFFFFF) == 0).forEach(i -> color.setRGB(i%w, i/w, 0xFF000000 | color.getRGB(i%w, i/w)));
      return Optional.of(color);
    }
  }
  private static BufferedImage pixels(Arena arena, MemorySegment bitmap){
    var about= arena.allocate(32, 8);
    call("GetObjectW", bitmap, 32, about);
    var w= about.get(ValueLayout.JAVA_INT, 4);
    var h= about.get(ValueLayout.JAVA_INT, 8);
    var info= arena.allocateFrom(ValueLayout.JAVA_INT, 40, w, -h, 32 << 16 | 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
    var data= arena.allocate(ValueLayout.JAVA_INT, (long)w*h);
    var screen= called(ValueLayout.ADDRESS, "GetDC", MemorySegment.NULL);
    call("GetDIBits", screen, bitmap, 0, h, data, info, 0);
    call("ReleaseDC", MemorySegment.NULL, screen);
    call("DeleteObject", bitmap);
    var res= new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
    res.getRaster().setDataElements(0, 0, w, h, data.toArray(ValueLayout.JAVA_INT));
    return res;
  }
  @SuppressWarnings("restricted") static String lastArgument(){
    try (var arena= Arena.ofConfined()){
      var count= arena.allocate(ValueLayout.JAVA_INT);
      var all= ((MemorySegment)called(ValueLayout.ADDRESS, "CommandLineToArgvW", called(ValueLayout.ADDRESS, "GetCommandLineW"), count)).reinterpret(Long.MAX_VALUE);
      return all.getAtIndex(ValueLayout.ADDRESS, count.get(ValueLayout.JAVA_INT, 0) - 1).reinterpret(Long.MAX_VALUE).getString(0, StandardCharsets.UTF_16LE);
    }
  }
  static Optional<String> asked(int what, String about){
    try (var arena= Arena.ofConfined()){
      call("CoInitializeEx", MemorySegment.NULL, 2);
      var res= arena.allocate(2L*nameMax);
      var size= arena.allocateFrom(ValueLayout.JAVA_INT, nameMax);
      return call("AssocQueryStringW", 0, what, wide(arena, about), MemorySegment.NULL, res, size) == 0 ? Optional.of(res.getString(0, StandardCharsets.UTF_16LE)) : Optional.empty();
    }
  }
  static boolean has(String key){ return opened(key, 0x20019, h -> {}); }
  static void open(String file, String through){ open(file, null, through, through == null ? 0x100 : 0x101); }
  static void openAsked(Path file){ open(file.toString(), "openas", null, 0x10C); }
  private static void open(String file, String verb, String through, int how){
    try (var arena= Arena.ofConfined()){
      call("CoInitializeEx", MemorySegment.NULL, 2);
      var info= arena.allocate(112, 8);
      info.set(ValueLayout.JAVA_INT, 0, 112);
      info.set(ValueLayout.JAVA_INT, 4, how);
      info.set(ValueLayout.ADDRESS, 16, verb == null ? MemorySegment.NULL : wide(arena, verb));
      info.set(ValueLayout.ADDRESS, 24, wide(arena, file));
      info.set(ValueLayout.JAVA_INT, 48, 1);
      info.set(ValueLayout.ADDRESS, 72, through == null ? MemorySegment.NULL : wide(arena, through));
      call("ShellExecuteExW", info);
    }
  }
  static void shown(Path file){
    try (var arena= Arena.ofConfined()){
      call("CoInitializeEx", MemorySegment.NULL, 2);
      var place= called(ValueLayout.ADDRESS, "ILCreateFromPathW", wide(arena, file.toString()));
      call("SHOpenFolderAndSelectItems", place, 0, MemorySegment.NULL, 0);
      called(ValueLayout.ADDRESS, "ILFree", place);
    }
  }
  static Optional<Path> chosen(String title, String filter, String start){
    try (var arena= Arena.ofConfined()){
      call("CoInitializeEx", MemorySegment.NULL, 2);
      var res= arena.allocate(2L*nameMax);
      var info= arena.allocate(152, 8);
      info.set(ValueLayout.JAVA_INT, 0, 152);
      info.set(ValueLayout.ADDRESS, 8, (MemorySegment)called(ValueLayout.ADDRESS, "GetForegroundWindow"));
      info.set(ValueLayout.ADDRESS, 24, wide(arena, filter));
      info.set(ValueLayout.ADDRESS, 48, res);
      info.set(ValueLayout.JAVA_INT, 56, nameMax);
      info.set(ValueLayout.ADDRESS, 80, wide(arena, start));
      info.set(ValueLayout.ADDRESS, 88, wide(arena, title));
      info.set(ValueLayout.JAVA_INT, 96, 0x8180C);
      return call("GetOpenFileNameW", info) == 0 ? Optional.empty() : Optional.of(Path.of(res.getString(0, StandardCharsets.UTF_16LE)));
    }
  }
  static MemorySegment wide(Arena arena, String text){ return arena.allocateFrom(ValueLayout.JAVA_CHAR, (text+"\0").toCharArray()); }
  private static int reg(Arena arena, String function, String key, Object... rest){
    var root= MemorySegment.ofAddress(key.startsWith(classes) ? 0x80000000L : key.startsWith(machine) ? 0x80000002L : 0x80000001L);
    return call(function, Stream.concat(Stream.of(root, wide(arena, key.substring(key.indexOf('\\') + 1))), Stream.of(rest)).toArray());
  }
  static List<String> keys(String key){ return enumerated("RegEnumKeyExW", key); }
  static List<String> names(String key){ return enumerated("RegEnumValueW", key); }
  private static List<String> enumerated(String function, String key){
    try (var arena= Arena.ofConfined()){
      var opened= arena.allocate(ValueLayout.ADDRESS);
      if (reg(arena, "RegOpenKeyExW", key, 0, 0x20019, opened) != 0){ return List.of(); }
      var handle= opened.get(ValueLayout.ADDRESS, 0);
      var name= arena.allocate(2L*nameMax);
      var size= arena.allocate(ValueLayout.JAVA_INT);
      var res= new ArrayList<String>();
      for (int i= 0; ; i += 1){
        size.set(ValueLayout.JAVA_INT, 0, nameMax);
        if (call(function, handle, i, name, size, MemorySegment.NULL, MemorySegment.NULL, MemorySegment.NULL, MemorySegment.NULL) != 0){ break; }
        res.add(name.getString(0, StandardCharsets.UTF_16LE));
      }
      call("RegCloseKey", handle);
      return List.copyOf(res);
    }
  }
  static void write(String key, String name, String text){
    try (var arena= Arena.ofConfined()){
      var data= wide(arena, text);
      var none= text.isEmpty();
      var res= reg(arena, "RegSetKeyValueW", key, wide(arena, name), none ? 0 : 1, none ? MemorySegment.NULL : data, none ? 0 : (int)data.byteSize());
      assert res == 0;
    }
  }
  static void remove(String key, String name){ try (var arena= Arena.ofConfined()){ reg(arena, "RegDeleteKeyValueW", key, wide(arena, name)); } }
  static void removeTree(String key){
    try (var arena= Arena.ofConfined()){ reg(arena, "RegDeleteTreeW", key); }
    if (has(key)){ throw new Error("Windows does not allow to remove "+key); }
  }
  static boolean renamed(String key, String name){ try (var arena= Arena.ofConfined()){ return reg(arena, "RegRenameKey", key, wide(arena, name)) == 0; } }
  static boolean isWritable(String key){ return opened(key, 0x2001f, h -> {}); }
  private static void made(String key){
    try (var arena= Arena.ofConfined()){
      var made= arena.allocate(ValueLayout.ADDRESS);
      var res= reg(arena, "RegCreateKeyExW", key, 0, MemorySegment.NULL, 0, 0x2001F, MemorySegment.NULL, made, MemorySegment.NULL);
      assert res == 0;
      call("RegCloseKey", made.get(ValueLayout.ADDRESS, 0));
    }
  }
  private static String value(String key, String name){
    try (var arena= Arena.ofConfined()){
      var kind= arena.allocate(ValueLayout.JAVA_INT);
      var size= arena.allocate(ValueLayout.JAVA_INT);
      var res= new StringBuilder();
      opened(key, 0x20019, h -> {
        call("RegQueryValueExW", h, wide(arena, name), MemorySegment.NULL, kind, MemorySegment.NULL, size);
        var data= arena.allocate(size.get(ValueLayout.JAVA_INT, 0) + 1L);
        var status= call("RegQueryValueExW", h, wide(arena, name), MemorySegment.NULL, kind, data, size);
        assert status == 0;
        res.append(kind.get(ValueLayout.JAVA_INT, 0)+"|"+HexFormat.of().formatHex(data.asSlice(0, size.get(ValueLayout.JAVA_INT, 0)).toArray(ValueLayout.JAVA_BYTE)));
      });
      return res.toString();
    }
  }
  static void add(String from, String to){
    if (!has(to)){ made(to); }
    var there= names(to);
    names(from).stream().filter(n -> !there.contains(n) || !value(from, n).equals(value(to, n))).forEach(n -> add(from, to, n));
    keys(from).forEach(k -> add(from+"\\"+k, to+"\\"+k));
  }
  static void add(String from, String to, String name){
    try (var arena= Arena.ofConfined()){
      var value= value(from, name).split("[|]", 2);
      var bytes= HexFormat.of().parseHex(value[1]);
      var res= reg(arena, "RegSetKeyValueW", to, wide(arena, name), Integer.parseInt(value[0]), arena.allocateFrom(ValueLayout.JAVA_BYTE, bytes), bytes.length);
      assert res == 0;
    }
  }
  static void saved(String key){ opened(key, 0x20019, h -> call("RegFlushKey", h)); }
  static void clean(String from, String to){
    var there= names(from);
    names(to).stream().filter(n -> !there.contains(n)).forEach(n -> remove(to, n));
    for (var k : keys(to)){
      if (has(from+"\\"+k)){ clean(from+"\\"+k, to+"\\"+k); }
      else{ removeTree(to+"\\"+k); }
    }
  }
  static List<String> dump(String key){
    var values= names(key).stream().map(n -> n+"|"+value(key, n)).sorted();
    return Stream.concat(values, keys(key).stream().sorted().flatMap(k -> Stream.concat(Stream.of("\\"+k), dump(key+"\\"+k).stream().map(l -> "\\"+k+l)))).toList();
  }
  private static boolean opened(String key, int access, Consumer<MemorySegment> action){
    try (var arena= Arena.ofConfined()){
      var opened= arena.allocate(ValueLayout.ADDRESS);
      if (reg(arena, "RegOpenKeyExW", key, 0, access, opened) != 0){ return false; }
      action.accept(opened.get(ValueLayout.ADDRESS, 0));
      return call("RegCloseKey", opened.get(ValueLayout.ADDRESS, 0)) == 0;
    }
  }
  static List<MemorySegment> folderWindows(String title){
    try (var arena= Arena.ofConfined()){
      var res= new ArrayList<MemorySegment>();
      var name= arena.allocate(2L*nameMax);
      for (var w= nextWindow(arena, MemorySegment.NULL); w.address() != 0; w = nextWindow(arena, w)){
        call("GetWindowTextW", w, name, nameMax);
        if (name.getString(0, StandardCharsets.UTF_16LE).contains(title)){ res.add(w); }
      }
      return res;
    }
  }
  private static MemorySegment nextWindow(Arena arena, MemorySegment w){ return (MemorySegment)called(ValueLayout.ADDRESS, "FindWindowExW", MemorySegment.NULL, w, wide(arena, "CabinetWClass"), MemorySegment.NULL); }
  static void placed(MemorySegment window, Rectangle at){
    if (call("IsWindowVisible", window) == 0){ return; }
    if (call("IsZoomed", window) != 0 || call("IsIconic", window) != 0){ call("ShowWindow", window, 9); }
    call("SetWindowPos", window, MemorySegment.NULL, at.x, at.y, at.width, at.height, 0x14);
  }
  static void closed(MemorySegment window){ call("PostMessageW", window, 0x10, 0L, 0L); }
  static boolean isAnimated(){
    try (var arena= Arena.ofConfined()){
      var res= arena.allocate(ValueLayout.JAVA_INT);
      call("SystemParametersInfoW", 0x1042, 0, res, 0);
      return res.get(ValueLayout.JAVA_INT, 0) != 0;
    }
  }
  static void typesChanged(){ call("SHChangeNotify", 0x08000000, 0, MemorySegment.NULL, MemorySegment.NULL); }
  static Optional<String> text(String key, String name){ return data(key, name, 0x10000006).map(b -> MemorySegment.ofArray(b).getString(0, StandardCharsets.UTF_16LE)); }
  static Optional<byte[]> bytes(String key, String name){ return data(key, name, 0x8); }
  static Optional<Integer> number(String key, String name){ return data(key, name, 0x10).map(b -> MemorySegment.ofArray(b).get(ValueLayout.JAVA_INT_UNALIGNED, 0)); }
  private static Optional<byte[]> data(String key, String name, int kinds){
    try (var arena= Arena.ofConfined()){
      var size= arena.allocate(ValueLayout.JAVA_INT);
      if (reg(arena, "RegGetValueW", key, wide(arena, name), kinds, MemorySegment.NULL, MemorySegment.NULL, size) != 0){ return Optional.empty(); }
      var data= arena.allocate(size.get(ValueLayout.JAVA_INT, 0) + 2L);
      size.set(ValueLayout.JAVA_INT, 0, (int)data.byteSize());
      if (reg(arena, "RegGetValueW", key, wide(arena, name), kinds, MemorySegment.NULL, data, size) != 0){ return Optional.empty(); }
      return Optional.of(data.toArray(ValueLayout.JAVA_BYTE));
    }
  }
  static Optional<String> about(String file, String what){
    try (var arena= Arena.ofConfined()){
      var size= call("GetFileVersionInfoSizeW", wide(arena, file), MemorySegment.NULL);
      if (size == 0){ return Optional.empty(); }
      var info= arena.allocate(size);
      if (call("GetFileVersionInfoW", wide(arena, file), 0, size, info) == 0){ return Optional.empty(); }
      return queried(arena, info, "\\VarFileInfo\\Translation").flatMap(t -> {
        var language= "%04x%04x".formatted(t.get(ValueLayout.JAVA_SHORT_UNALIGNED, 0), t.get(ValueLayout.JAVA_SHORT_UNALIGNED, 2));
        return queried(arena, info, "\\StringFileInfo\\"+language+"\\"+what).map(d -> d.getString(0, StandardCharsets.UTF_16LE).strip());
      }).filter(d -> !d.isEmpty());
    }
  }
  @SuppressWarnings("restricted") private static Optional<MemorySegment> queried(Arena arena, MemorySegment info, String place){
    var found= arena.allocate(ValueLayout.ADDRESS);
    var length= arena.allocate(ValueLayout.JAVA_INT);
    var ok= call("VerQueryValueW", info, wide(arena, place), found, length) != 0 && length.get(ValueLayout.JAVA_INT, 0) > 0;
    return ok ? Optional.of(found.get(ValueLayout.ADDRESS, 0).reinterpret(Long.MAX_VALUE)) : Optional.empty();
  }
  static Optional<String> resource(String indirect){
    try (var arena= Arena.ofConfined()){
      var res= arena.allocate(2048);
      return call("SHLoadIndirectString", wide(arena, indirect), res, 1024, MemorySegment.NULL) == 0 ? Optional.of(res.getString(0, StandardCharsets.UTF_16LE)).filter(t -> !t.isBlank()) : Optional.empty();
    }
  }
  static String expanded(String text){
    try (var arena= Arena.ofConfined()){
      var res= arena.allocate(2L*nameMax);
      var length= call("ExpandEnvironmentStringsW", wide(arena, text), res, nameMax);
      assert length > 0 && length <= nameMax;
      return res.getString(0, StandardCharsets.UTF_16LE);
    }
  }
  @SuppressWarnings("restricted") static Optional<Path> folder(String id){
    try (var arena= Arena.ofConfined()){
      var found= arena.allocate(ValueLayout.ADDRESS);
      var u= UUID.fromString(id);
      var m= u.getMostSignificantBits();
      var guid= arena.allocate(16, 8);
      guid.set(ValueLayout.JAVA_INT, 0, (int)(m >>> 32));
      guid.set(ValueLayout.JAVA_SHORT, 4, (short)(m >>> 16));
      guid.set(ValueLayout.JAVA_SHORT, 6, (short)m);
      guid.set(ValueLayout.JAVA_LONG.withOrder(ByteOrder.BIG_ENDIAN), 8, u.getLeastSignificantBits());
      var ok= call("SHGetKnownFolderPath", guid, 0, MemorySegment.NULL, found) == 0;
      var text= found.get(ValueLayout.ADDRESS, 0).reinterpret(Long.MAX_VALUE);
      var res= ok ? Optional.of(Path.of(text.getString(0, StandardCharsets.UTF_16LE))) : Optional.<Path>empty();
      call("CoTaskMemFree", text);
      return res;
    }
  }
  static Optional<Path> aliased(Path alias){
    try (var arena= Arena.ofConfined()){
      var file= call("CreateFileW", wide(arena, alias.toString()), 0, 7, MemorySegment.NULL, 3, 0x02200000, MemorySegment.NULL);
      if (file == -1){ return Optional.empty(); }
      var data= arena.allocate(nameMax);
      var size= arena.allocate(ValueLayout.JAVA_INT);
      var ok= call("DeviceIoControl", MemorySegment.ofAddress(file), 0x900A8, MemorySegment.NULL, 0, data, nameMax, size, MemorySegment.NULL) != 0;
      call("CloseHandle", MemorySegment.ofAddress(file));
      if (!ok || data.get(ValueLayout.JAVA_INT, 0) != 0x8000001B){ return Optional.empty(); }
      var words= new String(data.asSlice(12, size.get(ValueLayout.JAVA_INT, 0) - 12L).toArray(ValueLayout.JAVA_BYTE), StandardCharsets.UTF_16LE).split("\0");
      return Optional.of(Path.of(words[2]));
    }
  }
  static boolean isFixed(String drive){
    try (var arena= Arena.ofConfined()){ return call("GetDriveTypeW", wide(arena, drive)) == 3; }
  }
  static void title(String window, int attribute, int value){
    try (var arena= Arena.ofConfined()){
      var found= call("FindWindowW", MemorySegment.NULL, wide(arena, window));
      call("DwmSetWindowAttribute", MemorySegment.ofAddress(found), attribute, arena.allocateFrom(ValueLayout.JAVA_INT, value), 4);
    }
  }
}
