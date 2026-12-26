package fileassociations;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.io.UncheckedIOException;
import java.lang.foreign.Arena;
import java.lang.invoke.MethodHandle;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.SymbolLookup;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

final class Util{
  interface Run<T>{ T run() throws IOException; }
  interface RunVoid{ void run() throws IOException; }
  static <T> T of(Run<T> f){
    try{ return f.run(); }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  static void ofV(RunVoid f){ of(() -> { f.run(); return null; }); }
  private static final String os= lower(System.getProperty("os.name"));
  static boolean isWindows(){ return os.contains("win"); }
  static boolean isLinux(){ return os.contains("linux"); }
  static String lower(String s){ return s.toLowerCase(Locale.ROOT); }
  static String hash(byte[] bytes){
    var h= 0xcbf29ce484222325L;
    for (var b : bytes){ h = (h ^ (b & 0xff)) * 0x100000001b3L; }
    return "%016x".formatted(h);
  }
  static byte[] bytes(Path p){
    if (isWindows()){ return windowsBytes(p.toAbsolutePath().toString()); }
    var raw= p.toUri().getRawPath().replaceFirst("(.)/$", "$1");
    var out= new ByteArrayOutputStream();
    for (var i= 0; i < raw.length(); i += raw.charAt(i) == '%' ? 3 : 1){ out.write(raw.charAt(i) == '%' ? Integer.parseInt(raw.substring(i + 1, i + 3), 16) : raw.charAt(i)); }
    return out.toByteArray();
  }
  static Optional<Path> path(byte[] bytes){
    if (isWindows()){ return path(windowsString(bytes)); }
    var nul= IntStream.range(0, bytes.length).anyMatch(i -> bytes[i] == 0);
    if (nul || bytes.length == 0 || bytes[0] != '/'){ return Optional.empty(); }
    var raw= IntStream.range(0, bytes.length).mapToObj(i -> bytes[i] == '/' ? "/" : "%%%02X".formatted(bytes[i] & 0xff));
    return Optional.of(Path.of(URI.create("file://"+join(raw, "", ""))));
  }
  static byte[] windowsBytes(String s){
    var res= ByteBuffer.allocate(2*s.length()).order(ByteOrder.LITTLE_ENDIAN);
    res.asCharBuffer().put(s);
    return res.array();
  }
  static String windowsString(byte[] b){
    assert b.length % 2 == 0;
    return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asCharBuffer().toString();
  }
  static byte[] joined(List<byte[]> parts){
    var out= new ByteArrayOutputStream();
    parts.forEach(out::writeBytes);
    return out.toByteArray();
  }
  static Optional<Path> path(String text){
    try{ return Optional.of(Path.of(text)).filter(Path::isAbsolute); }
    catch (InvalidPathException _){ return Optional.empty(); }
  }
  static Optional<FilePath> filePath(byte[] bytes){ return path(bytes).map(_ -> new FilePath(bytes)); }
  static byte[] launcher(FilePath program, String arguments){
    var out= new ByteArrayOutputStream();
    out.writeBytes(utf8("#!/bin/sh\nexec '"));
    for (var b : program.bytes()){ out.writeBytes(b == '\'' ? utf8("'\\''") : new byte[]{b}); }
    out.writeBytes(utf8("' "+arguments+"\n"));
    return out.toByteArray();
  }
  static Optional<FilePath> launched(byte[] launcher, String arguments){
    var text= Pattern.compile("#!/bin/sh\nexec '(.*)' "+Pattern.quote(arguments)+"\n", Pattern.DOTALL).matcher(new String(launcher, StandardCharsets.ISO_8859_1));
    var program= Optional.of(text).filter(Matcher::matches).flatMap(m -> filePath(m.group(1).replace("'\\''", "'").getBytes(StandardCharsets.ISO_8859_1)));
    return program.filter(p -> Arrays.equals(launcher, launcher(p, arguments)));
  }
  static int lastIndexOf(byte[] bytes, byte b){ return IntStream.range(0, bytes.length).filter(i -> bytes[i] == b).max().orElse(-1); }
  static byte[] utf8(String text){ return text.getBytes(StandardCharsets.UTF_8); }
  static void check(boolean ok){ if (!ok){ throw new IllegalArgumentException(); } }
  static String join(Stream<?> parts, String sep, String end){ return parts.map(String::valueOf).collect(Collectors.joining(sep, "", end)); }
  static String join(List<?> parts, String sep, String end){ return join(parts.stream(), sep, end); }
  static <T> List<T> push(List<T> a, List<T> b){ return Stream.concat(a.stream(), b.stream()).toList(); }
  static List<Path> entries(Path dir){
    if (!Files.isDirectory(dir) || !Files.isReadable(dir)){ return List.of(); }
    return of(() -> { try (var s= Files.list(dir)){ return s.sorted().toList(); } });
  }
  static List<Path> tree(Path root){
    if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)){ return List.of(); }
    var below= Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS) ? entries(root) : List.<Path>of();
    return Stream.concat(Stream.of(root), below.stream().flatMap(p -> tree(p).stream())).toList();
  }
  static void rmTree(Path root){ tree(root).reversed().forEach(f -> ofV(() -> Files.delete(f))); }
  static byte[] content(Path file){ return Files.isRegularFile(file) && Files.isReadable(file) ? of(() -> Files.readAllBytes(file)) : new byte[0]; }
  static List<String> lines(Path file){ return new String(content(file), StandardCharsets.ISO_8859_1).lines().toList(); }
  static void write(Path file, String content){ write(file, utf8(content)); }
  static void write(Path file, byte[] content){ write(file, content, "rw-rw-rw-"); }
  static void write(Path file, byte[] content, String made){
    var target= Files.exists(file) ? of(file::toRealPath) : file;
    ofV(() -> Files.createDirectories(target.getParent()));
    if (isWindows()){
      ofV(() -> {
        try (var f= new RandomAccessFile(target.toFile(), "rw")){
          until(() -> triedLock(f.getChannel()));
          f.write(content);
          f.setLength(content.length);
        }
      });
      return;
    }
    var next= of(() -> Files.createTempFile(target.getParent(), null, null, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString(made))));
    ofV(() -> Files.write(next, content));
    if (!Files.exists(target)){ ofV(() -> Files.move(next, target, StandardCopyOption.ATOMIC_MOVE)); return; }
    ofV(() -> Files.setPosixFilePermissions(next, Files.getPosixFilePermissions(target)));
    alone(() -> { try (var ch= FileChannel.open(target, StandardOpenOption.WRITE); var _= locked(ch)){ Files.move(next, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); } });
  }
  private static void alone(RunVoid f){
    var running= CompletableFuture.runAsync(() -> ofV(f), Thread.ofPlatform()::start);
    until(running::isDone);
    running.join();
  }
  private static FileLock locked(FileChannel ch){
    try{ return ch.lock(); }
    catch (IOException _){ return null; }
  }
  private static boolean triedLock(FileChannel ch){
    try{ return ch.tryLock() != null; }
    catch (IOException _){ return true; }
  }
  static boolean changeable(Path p){
    if (Files.isRegularFile(p)){ return Files.isWritable(p) && Files.isWritable(of(p::toRealPath).getParent()); }
    return Stream.iterate(Files.exists(p) ? p : p.getParent(), Objects::nonNull, Path::getParent).filter(f -> Files.exists(f, LinkOption.NOFOLLOW_LINKS)).findFirst().filter(f -> Files.isDirectory(f) && Files.isWritable(f)).isPresent();
  }
  private static final Map<Map.Entry<String,FunctionDescriptor>,MethodHandle> handles= new ConcurrentHashMap<>();
  @SuppressWarnings("restricted")
  static Object call(SymbolLookup lib, String function, MemoryLayout res, MemoryLayout[] layouts, Object... args){
    var type= res == null ? FunctionDescriptor.ofVoid(layouts) : FunctionDescriptor.of(res, layouts);
    var handle= handles.computeIfAbsent(Map.entry(function, type), _ -> Linker.nativeLinker().downcallHandle(lib.find(function).orElseThrow(), type));
    try{ return handle.invokeWithArguments(args); }
    catch (Throwable e){ throw new AssertionError(e); }
  }
  @SuppressWarnings("restricted")
  static SymbolLookup library(String name){ return SymbolLookup.libraryLookup(name, Arena.global()); }
  static Stream<ProcessHandle> mine(Predicate<ProcessHandle.Info> opens){
    var me= ProcessHandle.current().info().user();
    return ProcessHandle.allProcesses().filter(p -> p.info().user().equals(me) && opens.test(p.info()));
  }
  static boolean named(ProcessHandle.Info i, Set<String> names){ return i.command().map(c -> lower(c.substring(Math.max(c.lastIndexOf('/'), c.lastIndexOf('\\')) + 1)).replaceFirst(" [(]deleted[)]$", "")).filter(names::contains).isPresent(); }
  static byte[] req(List<String> cmd){ return req(new ProcessBuilder(cmd)); }
  static byte[] req(ProcessBuilder pb){
    Process p;
    try{ p= pb.redirectErrorStream(true).start(); }
    catch (IOException _){ throw new Error("Broken Environment"); }
    var out= of(() -> p.getInputStream().readAllBytes());
    if (ended(p) != 0){ throw new Error("Broken Environment"); }
    return out;
  }
  static int ended(Process p){
    until(() -> !p.isAlive());
    return p.exitValue();
  }
  static void until(BooleanSupplier done){ while (!done.getAsBoolean()){ LockSupport.parkNanos(100_000L); } }
}
