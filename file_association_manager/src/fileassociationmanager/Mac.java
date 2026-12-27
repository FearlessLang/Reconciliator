package fileassociationmanager;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.LongStream;
import java.util.stream.Stream;

import javax.imageio.ImageIO;

final class Mac{
  private static final class Native{
    @SuppressWarnings("restricted") static final SymbolLookup lib= Stream.of("AppKit", "CoreServices").map(l -> SymbolLookup.libraryLookup("/System/Library/Frameworks/"+l+".framework/"+l, Arena.global())).reduce(SymbolLookup::or).orElseThrow();
  }
  private static final Map<List<Object>,MethodHandle> handles= new ConcurrentHashMap<>();
  private static MemoryLayout layout(Object value){ return value instanceof Integer ? ValueLayout.JAVA_INT : value instanceof Long ? ValueLayout.JAVA_LONG : ValueLayout.ADDRESS; }
  @SuppressWarnings("restricted") private static Object called(MemoryLayout result, String function, Object... args){
    var layouts= Stream.of(args).map(Mac::layout).toArray(MemoryLayout[]::new);
    var handle= handles.computeIfAbsent(List.of(function, result, List.of(layouts)), _ -> Linker.nativeLinker().downcallHandle(Native.lib.find(function).orElseThrow(), FunctionDescriptor.of(result, layouts)));
    try{ return handle.invokeWithArguments(args); }
    catch (Throwable e){ throw new AssertionError(e); }
  }
  private record Pool(Arena arena){
    MemorySegment type(String name){ return (MemorySegment)called(ValueLayout.ADDRESS, "objc_getClass", arena.allocateFrom(name)); }
    Object sent(MemoryLayout result, MemorySegment to, String selector, Object... args){
      var name= called(ValueLayout.ADDRESS, "sel_registerName", arena.allocateFrom(selector));
      return called(result, "objc_msgSend", Stream.concat(Stream.of(to, name), Stream.of(args)).toArray());
    }
    MemorySegment sent(MemorySegment to, String selector, Object... args){ return (MemorySegment)sent(ValueLayout.ADDRESS, to, selector, args); }
    long number(MemorySegment to, String selector, Object... args){ return (long)sent(ValueLayout.JAVA_LONG, to, selector, args); }
    boolean is(MemorySegment to, String selector, Object... args){ return (number(to, selector, args) & 0xFF) != 0; }
    MemorySegment words(String text){ return sent(type("NSString"), "stringWithUTF8String:", arena.allocateFrom(text)); }
    @SuppressWarnings("restricted") Optional<String> text(MemorySegment words){ return Optional.of(sent(words, "UTF8String")).filter(t -> !isNone(t)).map(t -> t.reinterpret(Long.MAX_VALUE).getString(0)); }
    MemorySegment desk(){ return sent(type("NSWorkspace"), "sharedWorkspace"); }
    MemorySegment url(Path file){ return sent(type("NSURL"), "fileURLWithPath:", words(file.toString())); }
    Stream<Path> path(MemorySegment url){ return text(sent(url, "path")).map(Path::of).stream(); }
    Stream<MemorySegment> all(MemorySegment array){ return LongStream.range(0, number(array, "count")).mapToObj(i -> sent(array, "objectAtIndex:", i)); }
    MemorySegment type(String name, String how){ return sent(type("UTType"), how, words(name)); }
    MemorySegment typeOf(String extension){ return Optional.of(type(extension, "typeWithFilenameExtension:")).filter(t -> !isNone(t)).orElseGet(() -> type("public.data", "typeWithIdentifier:")); }
    MemorySegment bundle(Path app){ return sent(type("NSBundle"), "bundleWithPath:", words(app.toString())); }
    MemorySegment about(Path app, String key){ return sent(bundle(app), "objectForInfoDictionaryKey:", words(key)); }
    @SuppressWarnings("restricted") Optional<BufferedImage> drawn(MemorySegment image, int size){
      var room= arena.allocateFrom(ValueLayout.JAVA_DOUBLE, 0, 0, size, size);
      var pixels= sent(image, "CGImageForProposedRect:context:hints:", room, MemorySegment.NULL, MemorySegment.NULL);
      var bitmap= sent(sent(sent(type("NSBitmapImageRep"), "alloc"), "initWithCGImage:", pixels), "autorelease");
      var png= sent(bitmap, "representationUsingType:properties:", 4L, sent(type("NSDictionary"), "dictionary"));
      var bytes= sent(png, "bytes").reinterpret(number(png, "length")).toArray(ValueLayout.JAVA_BYTE);
      try{ return Optional.ofNullable(ImageIO.read(new ByteArrayInputStream(bytes))).map(i -> Picture.scaled(i, size)); }
      catch (IOException e){ throw new UncheckedIOException(e); }
    }
  }
  private static boolean isNone(MemorySegment object){ return object.equals(MemorySegment.NULL); }
  private static <T> T pooled(Function<Pool,T> work){
    try (var arena= Arena.ofConfined()){
      var pool= called(ValueLayout.ADDRESS, "objc_autoreleasePoolPush");
      try{ return work.apply(new Pool(arena)); }
      finally{ called(ValueLayout.JAVA_LONG, "objc_autoreleasePoolPop", pool); }
    }
  }
  static BufferedImage icon(Path file, int size){ return pooled(p -> p.drawn(p.sent(p.desk(), "iconForFile:", p.words(file.toString())), size)).orElseThrow(); }
  static Optional<BufferedImage> picture(Path file, int size){ return pooled(p -> p.drawn(p.sent(p.sent(p.sent(p.type("NSImage"), "alloc"), "initWithContentsOfFile:", p.words(file.toString())), "autorelease"), size)); }
  static BufferedImage typeIcon(String extension, int size){ return pooled(p -> p.drawn(p.sent(p.desk(), "iconForContentType:", p.typeOf(extension)), size)).orElseThrow(); }
  static Optional<String> typeName(String extension){ return pooled(p -> p.text(p.sent(p.typeOf(extension), "localizedDescription"))); }
  static Optional<Path> executable(Path app){ return pooled(p -> p.text(p.sent(p.bundle(app), "executablePath")).map(Path::of)); }
  static Optional<String> identifier(Path app){ return pooled(p -> p.text(p.sent(p.bundle(app), "bundleIdentifier"))); }
  static List<Path> apps(String identifier){ return pooled(p -> p.all(p.sent(p.desk(), "URLsForApplicationsWithBundleIdentifier:", p.words(identifier))).flatMap(p::path).toList()); }
  static List<Path> declaring(String extension){
    return pooled(p -> {
      var types= p.all(p.sent(p.type("UTType"), "typesWithTag:tagClass:conformingToType:", p.words(extension), p.words("public.filename-extension"), MemorySegment.NULL));
      return types.map(t -> (MemorySegment)called(ValueLayout.ADDRESS, "UTTypeCopyDeclaringBundleURL", p.sent(t, "identifier"))).filter(u -> !isNone(u)).map(u -> p.sent(u, "autorelease")).flatMap(p::path).distinct().toList();
    });
  }
  static String name(Path file){ return pooled(p -> p.text(p.sent(p.sent(p.type("NSFileManager"), "defaultManager"), "displayNameAtPath:", p.words(file.toString()))).orElseThrow()); }
  static boolean declares(Path app, String key){ return pooled(p -> !isNone(p.about(app, key))); }
  static int uses(Path app){
    return pooled(p -> {
      var item= p.sent(p.sent(p.sent(p.type("NSMetadataItem"), "alloc"), "initWithURL:", p.url(app)), "autorelease");
      return (int)p.number(p.sent(item, "valueForAttribute:", p.words("kMDItemUseCount")), "longLongValue");
    });
  }
  static Optional<Path> opener(Path file){ return pooled(p -> p.text(p.sent(p.sent(p.desk(), "URLForApplicationToOpenURL:", p.url(file)), "path")).map(Path::of)); }
  static boolean isInstalled(String identifier){ return pooled(p -> !isNone(p.sent(p.desk(), "URLForApplicationWithBundleIdentifier:", p.words(identifier)))); }
  static void openAlways(String extension, String identifier){ pooled(p -> called(ValueLayout.JAVA_INT, "LSSetDefaultRoleHandlerForContentType", p.sent(p.typeOf(extension), "identifier"), -1, p.words(identifier))); }
  static boolean isStill(){ return pooled(p -> p.is(p.desk(), "accessibilityDisplayShouldReduceMotion")); }
  static boolean isDark(){ return pooled(p -> p.text(p.sent(p.sent(p.type("NSUserDefaults"), "standardUserDefaults"), "stringForKey:", p.words("AppleInterfaceStyle"))).equals(Optional.of("Dark"))); }
}
