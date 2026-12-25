package fileassociations;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.condition.OS.MAC;

import java.lang.foreign.MemorySegment;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.io.TempDir;

import fileassociations.MacAssociations.Bundle;

@EnabledOnOs(MAC)
class MacGetterTest{
  @Test void onMacOsTheFamilyIdThatDeclaresAnExtensionIsInTheResultOfAssociationsForThatExtension(){
    var all= new MacAssociations().associations();
    var given= new HashSet<>(all.stream().map(a -> List.of(a.familyId(), a.extension())).toList());
    assertEquals(all.size(), new HashSet<>(all).size());
    assertTrue(all.stream().noneMatch(a -> a.extension().name().isEmpty()));
    assertEquals(List.of(), all.stream().filter(a -> !given.contains(List.of(a.owner(), a.extension()))).toList());
    assertTrue(all.stream().anyMatch(a -> a.program().equals(Optional.empty()) && a.familyId().equals(a.owner())));
    assertTrue(all.stream().filter(a -> a.extension().name().equals("txt") && a.program().isPresent()).count() > 0);
  }
  @Test void onMacOsTheOnlyProgramThatAssociationsGivesForAnExtensionOpensThatExtension(){
    var programs= new MacAssociations().associations().stream().filter(a -> a.program().isPresent()).collect(Collectors.groupingBy(a -> a.extension().name(), Collectors.mapping(a -> a.program().get(), Collectors.toSet())));
    var alone= programs.entrySet().stream().filter(e -> e.getValue().size() == 1 && Files.exists(e.getValue().iterator().next().javaPath())).toList();
    assertFalse(alone.isEmpty());
    var read= new HashMap<Path,Optional<FilePath>>();
    assertEquals(List.of(), alone.stream().filter(e -> MacAssociations.holder.apply(e.getKey()).stream().flatMap(h -> read.computeIfAbsent(h, p -> new Bundle(p).program()).stream()).noneMatch(e.getValue()::contains)).map(e -> e.getKey()).toList());
  }
  @Test void onMacOsTheProgramThatOpensAFileIsInTheResultOfAssociationsForItsExtension(@TempDir Path tmp){
    var programs= new MacAssociations().associations().stream().filter(a -> a.program().isPresent()).collect(Collectors.groupingBy(a -> a.extension().name(), Collectors.mapping(a -> a.program().get(), Collectors.toList())));
    var read= new HashMap<Path,Optional<FilePath>>();
    var wrong= programs.keySet().stream().filter(e -> FileAssociations.reservedExtensions.stream().noneMatch(r -> r.name().equals(e))).filter(e -> {
      var file= tmp.resolve("f."+e);
      Util.write(file, "x");
      var opener= MacAssociations.ptr("LSCopyDefaultApplicationURLForURL", MacAssociations.url(file), 14, MemorySegment.NULL);
      return !opener.equals(MemorySegment.NULL) && !read.computeIfAbsent(MacAssociations.path(opener), p -> new Bundle(p).program()).equals(Optional.of(programs.get(e).getFirst()));
    }).toList();
    assertEquals(List.of(), wrong);
  }
  @Test void onMacOsAnExtensionThatOnlyAChoiceOfThePersonNamesIsInTheResultOfAssociations(){
    var stored= new String(Util.req(List.of("/usr/bin/defaults", "export", MacAssociations.launchServices, "-")), StandardCharsets.UTF_8);
    var chosen= Pattern.compile("<key>LSHandlerContentTag</key>\\s*<string>([^<]*)</string>\\s*<key>LSHandlerContentTagClass</key>\\s*<string>public.filename-extension</string>").matcher(stored).results().map(m -> Util.lower(m.group(1))).toList();
    var given= new MacAssociations().associations().stream().map(a -> a.extension().name()).toList();
    assertEquals(List.of(), chosen.stream().filter(e -> !MacAssociations.holder.apply(e).isEmpty() && !given.contains(e)).toList());
  }
  @Test void onMacOsACallGivesTheProgramOfABundleAsItIsNow(@TempDir Path tmp){
    var macOs= tmp.resolve("a.app/Contents/MacOS");
    for (var name : List.of("first", "second")){
      Util.write(macOs.resolve(name), "x");
      Util.write(macOs.resolveSibling("Info.plist"), "<plist version=\"1.0\"><dict><key>CFBundleIdentifier</key><string>"+name+"</string><key>CFBundleExecutable</key><string>"+name+"</string></dict></plist>");
      assertEquals(Optional.of(FileAssociations.path(macOs.resolve(name))), new Bundle(tmp.resolve("a.app")).program());
      assertEquals(Optional.of(new FamilyId(name)), new Bundle(tmp.resolve("a.app")).family());
    }
  }
  @Test void onMacOsTheProgramOfABundleOfAnotherAppleDeviceIsInItsWrappedBundle(@TempDir Path tmp){
    var app= tmp.resolve("a.app");
    Util.write(app.resolve("Wrapper/b.app/Info.plist"), "<plist version=\"1.0\"><dict><key>CFBundleIdentifier</key><string>id</string><key>CFBundleExecutable</key><string>exe</string></dict></plist>");
    Util.write(app.resolve("Wrapper/b.app/exe"), "x");
    Util.ofV(() -> Files.createSymbolicLink(app.resolve("WrappedBundle"), Path.of("Wrapper/b.app")));
    assertEquals(Optional.of(FileAssociations.path(app.resolve("WrappedBundle/exe"))), new Bundle(app).program());
    assertEquals(Optional.of(new FamilyId("id")), new Bundle(app).family());
  }
}
