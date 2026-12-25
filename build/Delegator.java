import java.nio.file.Path;
import java.util.List;

final class Delegator{
  public static void main(String[] args){
    var exe= Path.of("fileassociations", "src", "fileassociations", "delegator.exe");
    var code= new ProcessBuilder(List.of("rustc", "--target", "x86_64-pc-windows-gnu", "--edition", "2024", "-C", "opt-level=z", "-C", "panic=abort", "-C", "strip=symbols", "-C", "codegen-units=1", "-C", "lto=fat",
      "-o", exe.toString(), Path.of("delegator", "delegator.rs").toString())).inheritIO();
    try{ if (code.start().waitFor() != 0){ throw new Error(); } }
    catch (Exception e){ throw new Error(e); }
  }
}
