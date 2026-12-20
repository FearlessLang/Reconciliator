import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import csvexample.Icons;

final class IconFiles{
  public static void main(String[] args) throws IOException{
    var svg= Path.of(args[0]);
    var out= Files.createDirectories(Path.of(args[1]));
    var drawn= Icons.svg(svg).orElseThrow().png();
    var png= drawn.apply(256);
    Files.write(out.resolve("icon.png"), png);
    var sizes= List.of(16, 32, 48, 256);
    var frames= sizes.stream().map(drawn::apply).toList();
    var ico= new ByteArrayOutputStream();
    var header= ByteBuffer.allocate(6 + 16*sizes.size()).order(ByteOrder.LITTLE_ENDIAN).putShort((short)0).putShort((short)1).putShort((short)sizes.size());
    var offset= header.capacity();
    for (var i= 0; i < sizes.size(); i += 1){
      header.put((byte)sizes.get(i).intValue()).put((byte)sizes.get(i).intValue()).put((byte)0).put((byte)0).putShort((short)1).putShort((short)32).putInt(frames.get(i).length).putInt(offset);
      offset += frames.get(i).length;
    }
    ico.writeBytes(header.array());
    frames.forEach(ico::writeBytes);
    Files.write(out.resolve("icon.ico"), ico.toByteArray());
    Files.write(out.resolve("icon.icns"), ByteBuffer.allocate(16 + png.length).put("icns".getBytes(StandardCharsets.US_ASCII)).putInt(16 + png.length).put("ic08".getBytes(StandardCharsets.US_ASCII)).putInt(8 + png.length).put(png).array());
  }
}
