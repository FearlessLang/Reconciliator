package fileassociations;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.foreign.MemorySegment;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MacGetterTest{
  @Test void onMacOsTheFamilyIdThatDeclaresAnExtensionIsInTheResultOfAssociationsForThatExtension(){
    if (!Rig.isMac()){ return; }
    var all= new MacAssociations().associations();
    var given= new HashSet<>(all.stream().map(a -> List.of(a.familyId(), a.extension())).toList());
    assertEquals(all.size(), new HashSet<>(all).size());
    assertTrue(all.stream().noneMatch(a -> a.extension().name().isEmpty()));
    assertEquals(List.of(), all.stream().filter(a -> !given.contains(List.of(a.owner(), a.extension()))).toList());
    assertTrue(all.stream().anyMatch(a -> a.program().equals(Optional.empty()) && a.familyId().equals(a.owner())));
    assertTrue(all.stream().filter(a -> a.extension().name().equals("txt") && a.program().isPresent()).count() > 0);
  }
  @Test void onMacOsTheOnlyProgramThatAssociationsGivesForAnExtensionOpensThatExtension(){
    if (!Rig.isMac()){ return; }
    var programs= new MacAssociations().associations().stream().filter(a -> a.program().isPresent()).collect(Collectors.groupingBy(a -> a.extension().name(), Collectors.mapping(a -> a.program().get(), Collectors.toSet())));
    var alone= programs.entrySet().stream().filter(e -> e.getValue().size() == 1 && Files.exists(e.getValue().iterator().next().javaPath())).toList();
    assertFalse(alone.isEmpty());
    assertEquals(List.of(), alone.stream().filter(e -> MacAssociations.holder.apply(e.getKey()).stream().flatMap(h -> MacAssociations.program(h).or(() -> MacAssociations.executable.apply(h)).stream()).noneMatch(e.getValue()::contains)).map(e -> e.getKey()).toList());
  }
  @Test void onMacOsTheProgramThatOpensAFileIsInTheResultOfAssociationsForItsExtension(@TempDir Path tmp){
    if (!Rig.isMac()){ return; }
    var programs= new MacAssociations().associations().stream().filter(a -> a.program().isPresent()).collect(Collectors.groupingBy(a -> a.extension().name(), Collectors.mapping(a -> a.program().get(), Collectors.toList())));
    var wrong= programs.keySet().stream().filter(e -> FileAssociations.reservedExtensions.stream().noneMatch(r -> r.name().equals(e))).filter(e -> {
      var file= tmp.resolve("f."+e);
      Util.write(file, "x");
      var opener= MacAssociations.ptr("LSCopyDefaultApplicationURLForURL", MacAssociations.url(file), 14, MemorySegment.NULL);
      return !opener.equals(MemorySegment.NULL) && MacAssociations.program(MacAssociations.path(opener)).or(() -> MacAssociations.executable.apply(MacAssociations.path(opener))).filter(programs.get(e).getFirst()::equals).isEmpty();
    }).toList();
    assertEquals(List.of(), wrong);
  }
  @Test void onMacOsAnExtensionThatOnlyAChoiceOfThePersonNamesIsInTheResultOfAssociations(){
    if (!Rig.isMac()){ return; }
    var stored= new String(Util.req(List.of("/usr/bin/defaults", "export", MacAssociations.launchServices, "-")), StandardCharsets.UTF_8);
    var chosen= Pattern.compile("<key>LSHandlerContentTag</key>\\s*<string>([^<]*)</string>\\s*<key>LSHandlerContentTagClass</key>\\s*<string>public.filename-extension</string>").matcher(stored).results().map(m -> Util.lower(m.group(1))).toList();
    var given= new MacAssociations().associations().stream().map(a -> a.extension().name()).toList();
    assertEquals(List.of(), chosen.stream().filter(e -> !MacAssociations.holder.apply(e).isEmpty() && !given.contains(e)).toList());
  }
}
