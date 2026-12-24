package fileassociations;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

class MacGetterTest{
  @Test void onMacOsTheFamilyIdThatDeclaresAnExtensionIsInTheResultOfAssociationsForThatExtension(){
    if (!Rig.isMac()){ return; }
    var all= new MacAssociations().associations();
    var given= new HashSet<>(all.stream().map(a -> List.of(a.familyId(), a.extension())).toList());
    assertEquals(all.size(), new HashSet<>(all).size());
    assertEquals(List.of(), all.stream().filter(a -> !given.contains(List.of(a.owner(), a.extension()))).toList());
    assertTrue(all.stream().anyMatch(a -> a.program().equals(Optional.empty()) && a.familyId().equals(a.owner())));
    assertTrue(all.stream().filter(a -> a.extension().equals("txt") && a.program().isPresent()).count() > 0);
  }
}
