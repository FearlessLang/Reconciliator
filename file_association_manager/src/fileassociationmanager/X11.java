package fileassociationmanager;

import java.awt.Rectangle;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.LongStream;
import java.util.stream.Stream;

final class X11{
  private static final class Native{
    @SuppressWarnings("restricted") static final SymbolLookup lib= SymbolLookup.libraryLookup("libX11.so.6", Arena.global());
  }
  private static final Map<String,MethodHandle> handles= new ConcurrentHashMap<>();
  @SuppressWarnings("restricted") private static Object called(MemoryLayout result, String function, Object... args){
    var layouts= Stream.of(args).map(a -> a instanceof Integer ? ValueLayout.JAVA_INT : a instanceof Long ? ValueLayout.JAVA_LONG : ValueLayout.ADDRESS).toArray(MemoryLayout[]::new);
    var handle= handles.computeIfAbsent(function, f -> Linker.nativeLinker().downcallHandle(Native.lib.find(f).orElseThrow(), FunctionDescriptor.of(result, layouts)));
    try{ return handle.invokeWithArguments(args); }
    catch (Throwable e){ throw new AssertionError(e); }
  }
  private record Screen(Arena arena, MemorySegment display, long root){
    long atom(String name){ return (long)called(ValueLayout.JAVA_LONG, "XInternAtom", display, arena.allocateFrom(name), 0); }
    @SuppressWarnings("restricted") byte[] property(long window, String name, int width){
      var out= arena.allocate(40, 8);
      called(ValueLayout.JAVA_INT, "XGetWindowProperty", display, window, atom(name), 0L, 65536L, 0, 0L, out, out.asSlice(8), out.asSlice(16), out.asSlice(24), out.asSlice(32));
      var found= out.get(ValueLayout.ADDRESS, 32);
      if (found.address() == 0){ return new byte[0]; }
      var res= found.reinterpret(width*out.get(ValueLayout.JAVA_LONG, 16)).toArray(ValueLayout.JAVA_BYTE);
      called(ValueLayout.JAVA_INT, "XFree", found);
      return res;
    }
    LongStream numbers(long window, String name){ return LongStream.of(MemorySegment.ofArray(property(window, name, 8)).toArray(ValueLayout.JAVA_LONG_UNALIGNED)); }
    void sent(long window, String message, long... values){
      var event= arena.allocate(192, 8);
      event.set(ValueLayout.JAVA_INT, 0, 33);
      event.set(ValueLayout.JAVA_LONG, 32, window);
      event.set(ValueLayout.JAVA_LONG, 40, atom(message));
      event.set(ValueLayout.JAVA_INT, 48, 32);
      for (int i= 0; i < values.length; i += 1){ event.set(ValueLayout.JAVA_LONG, 56 + 8L*i, values[i]); }
      called(ValueLayout.JAVA_INT, "XSendEvent", display, root, 0, 0x180000L, event);
    }
  }
  private static <T> T with(Function<Screen,T> body){
    try (var arena= Arena.ofConfined()){
      var display= (MemorySegment)called(ValueLayout.ADDRESS, "XOpenDisplay", MemorySegment.NULL);
      try{ return body.apply(new Screen(arena, display, (long)called(ValueLayout.JAVA_LONG, "XDefaultRootWindow", display))); }
      finally{ called(ValueLayout.JAVA_INT, "XCloseDisplay", display); }
    }
  }
  static List<Long> windows(String title){ return with(s -> s.numbers(s.root, "_NET_CLIENT_LIST").filter(w -> new String(s.property(w, "_NET_WM_NAME", 1), StandardCharsets.UTF_8).startsWith(title)).boxed().toList()); }
  static List<Long> identity(long window){ return with(s -> LongStream.concat(LongStream.of(window), s.numbers(window, "_NET_WM_PID")).boxed().toList()); }
  static void placed(long window, Rectangle at){
    with(s -> {
      var frame= s.numbers(window, "_NET_FRAME_EXTENTS").toArray();
      var wide= frame.length < 4 ? 0 : frame[0] + frame[1];
      var high= frame.length < 4 ? 0 : frame[2] + frame[3];
      s.sent(window, "_NET_WM_STATE", 0, s.atom("_NET_WM_STATE_MAXIMIZED_VERT"), s.atom("_NET_WM_STATE_MAXIMIZED_HORZ"), 2);
      s.sent(window, "_NET_MOVERESIZE_WINDOW", 0x2F01, at.x, at.y, at.width - wide, at.height - high);
      return 0;
    });
  }
  static void closed(long window){
    with(s -> {
      s.sent(window, "_NET_CLOSE_WINDOW", 0, 2);
      return 0;
    });
  }
}
