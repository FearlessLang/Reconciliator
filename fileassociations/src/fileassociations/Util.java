package fileassociations;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.SymbolLookup;
import java.net.URI;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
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
  static void ofV(RunVoid f){
    try{ f.run(); }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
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
    if (isWindows()){ return Optional.of(windowsString(bytes)).filter(t -> t.indexOf(0) < 0).flatMap(Util::path); }
    var nul= IntStream.range(0, bytes.length).anyMatch(i -> bytes[i] == 0);
    if (nul || bytes.length == 0){ return Optional.empty(); }
    if (bytes[0] != '/'){ return Optional.empty(); }
    var raw= IntStream.range(0, bytes.length).mapToObj(i -> bytes[i] == '/' ? "/" : "%%%02X".formatted(bytes[i] & 0xff));
    return Optional.of(Path.of(URI.create("file://"+join(raw, "", ""))));
  }
  static byte[] windowsBytes(String s){
    var res= new byte[2*s.length()];
    for (var i= 0; i < s.length(); i += 1){ res[2*i] = (byte)s.charAt(i); res[2*i+1] = (byte)(s.charAt(i) >> 8); }
    return res;
  }
  static String windowsString(byte[] b){
    var res= new StringBuilder();
    for (var i= 0; i + 1 < b.length; i += 2){ res.append((char)((b[i] & 0xff) | (b[i+1] & 0xff) << 8)); }
    return res.toString();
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
    if (!Files.exists(root)){ return List.of(); }
    return of(() -> { try (var s= Files.walk(root)){ return s.toList(); } });
  }
  static void rmTree(Path root){ tree(root).stream().sorted(Comparator.reverseOrder()).forEach(f -> ofV(() -> Files.delete(f))); }
  static byte[] content(Path file){ return Files.isRegularFile(file) && Files.isReadable(file) ? of(() -> Files.readAllBytes(file)) : new byte[0]; }
  static List<String> lines(Path file){ return new String(content(file), StandardCharsets.ISO_8859_1).lines().toList(); }
  static void write(Path file, String content){ write(file, utf8(content)); }
  static void write(Path file, byte[] content){
    var target= Files.exists(file) ? of(file::toRealPath) : file;
    ofV(() -> Files.createDirectories(target.getParent()));
    var next= of(() -> Files.createTempFile(target.getParent(), target.getFileName().toString(), ".fileassociations"));
    ofV(() -> Files.write(next, content));
    if (Files.exists(target) && !isWindows()){ ofV(() -> Files.setPosixFilePermissions(next, Files.getPosixFilePermissions(target))); }
    if (!Files.exists(target)){ ofV(() -> Files.move(next, target, StandardCopyOption.ATOMIC_MOVE)); return; }
    try (var ch= FileChannel.open(target, StandardOpenOption.WRITE); var _= ch.lock()){ Files.move(next, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
    catch (IOException e){ throw new UncheckedIOException(e); }
  }
  static boolean changeable(Path p){
    if (Files.isRegularFile(p)){ return Files.isWritable(p) && Files.isWritable(of(p::toRealPath).getParent()); }
    return Stream.iterate(p, Objects::nonNull, Path::getParent).filter(Files::exists).findFirst().filter(Files::isWritable).isPresent();
  }
  @SuppressWarnings("restricted")
  static Object call(SymbolLookup lib, String function, MemoryLayout res, MemoryLayout[] layouts, Object... args){
    var type= res == null ? FunctionDescriptor.ofVoid(layouts) : FunctionDescriptor.of(res, layouts);
    var handle= Linker.nativeLinker().downcallHandle(lib.find(function).orElseThrow(), type);
    try{ return handle.invokeWithArguments(args); }
    catch (Throwable e){ throw new AssertionError(e); }
  }
  @SuppressWarnings("restricted")
  static SymbolLookup library(String name){ return SymbolLookup.libraryLookup(name, Arena.global()); }
  private static final class OwnScope{
    static final List<String> prefix= isLinux() && Files.isDirectory(Path.of("/run/systemd/system")) ? command() : List.of();
    private static List<String> command(){
      var version= new String(Util.of(() -> new ProcessBuilder("systemd-run", "--version").start().getInputStream().readAllBytes()), StandardCharsets.UTF_8);
      var literal= Integer.parseInt(version.split("[^0-9]+")[1]) < 254 ? List.of("--") : List.of("--expand-environment=no", "--");
      return Util.push(List.of("systemd-run", "--user", "--scope", "--quiet", "--collect"), literal);
    }
  }
  static Stream<ProcessHandle> mine(Predicate<ProcessHandle.Info> opens){
    var me= ProcessHandle.current().info().user();
    return ProcessHandle.allProcesses().filter(p -> p.info().user().equals(me) && opens.test(p.info()));
  }
  static boolean named(ProcessHandle.Info i, Set<String> names){ return i.command().map(c -> lower(Path.of(c).getFileName().toString())).filter(names::contains).isPresent(); }
  static ProcessBuilder processBuilder(List<String> cmd){
    return new ProcessBuilder(Util.push(OwnScope.prefix, cmd));
  }
  static byte[] req(List<String> cmd){ return req(processBuilder(cmd)); }
  static byte[] req(ProcessBuilder pb){
    Process p;
    try{ p= pb.redirectErrorStream(true).start(); }
    catch (IOException _){ throw new Error("Broken Environment"); }
    var out= of(() -> p.getInputStream().readAllBytes());
    if (p.onExit().join().exitValue() != 0){ throw new Error("Broken Environment"); }
    return out;
  }
}
