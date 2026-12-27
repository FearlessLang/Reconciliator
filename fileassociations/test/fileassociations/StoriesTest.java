package fileassociations;

import static fileassociations.Rig.familyId;
import static fileassociations.Rig.one;
import static fileassociations.Rig.otherFamilyId;
import static fileassociations.Rig.thirdFamilyId;
import static fileassociations.Rig.three;
import static fileassociations.Rig.two;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.condition.OS.LINUX;
import static org.junit.jupiter.api.condition.OS.MAC;
import static org.junit.jupiter.api.condition.OS.WINDOWS;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;

import com.sun.nio.file.ExtendedOpenOption;

import fileassociations.MacAssociations.Bundle;
import fileassociations.MacAssociations.SystemType;

final class StoriesTest{
  @TempDir Path tmp;
  Rig rig;
  @BeforeEach void desk(){ rig = new Rig(tmp); }
  @AfterEach void restored(){ rig.close(); }
  private String refused(FileAssociations fa, List<Objective> silent, List<Objective> asked){
    return assertThrows(IllegalStateException.class, () -> fa.setExtensions(familyId, silent, asked)).getMessage();
  }
  @Test void aRefusedQuestionChangesNothing(){
    var o1= rig.objective(one, "editor", 0x112233);
    var o2= rig.objective(two, "editor", 0x445566);
    var before= rig.snapshot();
    assertEquals("Refused fassoctest [fassoctwo]", refused(rig.fa(false), List.of(o1), List.of(o2)));
    assertEquals(List.of(List.of(o2)), rig.asked);
    assertEquals(before, rig.snapshot());
    assertEquals(List.of(), rig.stored(familyId));
  }
  @Test void aGivenPermissionAppliesBothLists(){
    var o1= rig.objective(one, "editor", 0x112233);
    var o2= rig.objective(two, "editor", 0x445566);
    rig.fa(true).setExtensions(familyId, List.of(o1), List.of(o2));
    assertEquals(List.of(List.of(o2)), rig.asked);
    assertEquals(List.of(Kept.of(o1), Kept.of(o2)), rig.given(familyId));
    List.of(o1, o2).forEach(o -> assertTrue(rig.associated(familyId, o)));
  }
  @Test void oneQuestionHoldsEachObjectiveOfTheSecondListThatDoesNotHold(){
    var o1= rig.objective(one, "editor", 0x112233);
    var o2= rig.objective(two, "viewer", 0x445566);
    var o3= rig.objective(three, "editor", 0x778899);
    rig.fa(true).setExtensions(familyId, List.of(o2), List.of());
    rig.fa(true).setExtensions(familyId, List.of(), List.of(o1, o2, o3));
    assertEquals(List.of(List.of(o1, o3)), rig.asked);
    List.of(o1, o2, o3).forEach(o -> assertTrue(rig.associated(familyId, o)));
  }
  @Test void aSetOfNothingAndAReleaseOfNothingChangeNothingAndRefreshNothing(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    var before= rig.snapshot();
    var refreshes= refreshes();
    rig.fa(true).setExtensions(familyId, List.of(), List.of());
    rig.fa(true).releaseExtensions(familyId, List.of());
    assertEquals(before, rig.snapshot());
    assertEquals(refreshes, refreshes());
    assertEquals(List.of(), rig.asked);
  }
  @Test void aSetChangesNoAssociationOfAnotherExtension(){
    var o1= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o1), List.of());
    assertNotEquals(Optional.of(o1.program().javaPath()), rig.opener(two));
    var o2= rig.objective(two, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o2), List.of());
    List.of(o1, o2).forEach(o -> assertTrue(rig.associated(familyId, o)));
    var o3= rig.objective(three, "editor", 1);
    rig.fa(true).setExtensions(otherFamilyId, List.of(o3), List.of());
    List.of(o1, o2).forEach(o -> assertTrue(rig.associated(familyId, o)));
    assertTrue(rig.associated(otherFamilyId, o3));
  }
  @Test void aFamilyIdOfManyLettersSetsAndEradicates(){
    var many= FileAssociations.familyId("abcdefghijklmnopqrstuvwxyzabcdefghij");
    var o1= rig.objective(one, "editor", 0x112233);
    var before= rig.snapshot();
    rig.fa(false).setExtensions(many, List.of(o1), List.of());
    assertEquals(List.of(Kept.of(o1)), rig.given(many));
    rig.fa(false).eradicateAll(many);
    assertEquals(before, rig.snapshot());
  }
  @Test void anObjectiveThatHoldsIsNotAsked(){
    var o1= rig.objective(one, "editor", 0x112233);
    var o2= rig.objective(two, "editor", 0x445566);
    rig.fa(true).setExtensions(familyId, List.of(o2), List.of());
    rig.fa(false).setExtensions(familyId, List.of(o1), List.of(o2));
    assertEquals(List.of(), rig.asked);
    assertEquals(List.of(Kept.of(o1), Kept.of(o2)), rig.given(familyId));
  }
  @Test void aSecondEqualCallChangesNothingAndRefreshesNothing(){
    var o1= rig.objective(one, "editor", 0x112233);
    rig.fa(true).setExtensions(familyId, List.of(), List.of(o1));
    var before= rig.snapshot();
    var refreshes= refreshes();
    rig.fa(false).setExtensions(familyId, List.of(), List.of(o1));
    assertEquals(before, rig.snapshot());
    assertEquals(refreshes, refreshes());
    assertEquals(List.of(List.of(o1)), rig.asked);
  }
  private int refreshes(){ return rig.started.size() + rig.refreshed.size(); }
  @Test void aSecondEqualCallOfAFamilyIdThatAssociationsGivesChangesNothingAndRefreshesNothing(){
    var f= rig.installed("otherprogram", two);
    var o1= rig.objective(one, "otherprogram", 0x112233);
    rig.fa(true).setExtensions(f, List.of(), List.of(o1));
    var before= rig.snapshot();
    var refreshes= refreshes();
    rig.fa(false).setExtensions(f, List.of(), List.of(o1));
    assertEquals(before, rig.snapshot());
    assertEquals(refreshes, refreshes());
    assertEquals(List.of(List.of(o1)), rig.asked);
  }
  @Test void anAssociationWithNoProgramAtItsPathIsStored(){
    var o= Rig.objective(one, tmp.resolve("missing"), rig.picture(0x112233));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(Rig.kept(o), rig.stored(familyId));
  }
  @Test void aReservedExtensionIsReportedBeforeAnyQuestion(){
    var before= rig.snapshot();
    assertEquals("ReservedExtension fassoctest pdf", refused(rig.fa(true), List.of(rig.objective(one, "editor", 1)), List.of(rig.objective(new Extension("pdf"), "editor", 2))));
    assertEquals("ReservedExtension fassoctest flatpakref", refused(rig.fa(true), List.of(rig.objective(new Extension("flatpakref"), "editor", 1)), List.of()));
    assertEquals("ReservedExtension fassoctest cmd", refused(rig.fa(true), List.of(rig.objective(new Extension("cmd"), "editor", 1)), List.of()));
    assertEquals("ReservedExtension fassoctest webloc", refused(rig.fa(true), List.of(rig.objective(new Extension("webloc"), "editor", 1)), List.of()));
    assertEquals(List.of(), rig.asked);
    assertEquals(before, rig.snapshot());
  }
  @Test void withNoProgramThatOpensAFileEachCallEndsWithNoOpener(){
    var o1= rig.objective(one, "editor", 1);
    var o2= Rig.objective(new Extension("pdf"), rig.program("editor"), tmp.resolve("missing.png"));
    rig.fa(true).setExtensions(familyId, List.of(o1), List.of());
    var before= rig.snapshot();
    var opener= FileAssociations.opener;
    FileAssociations.opener = Optional::empty;
    try{
      var fa= rig.fa(true);
      List<Runnable> calls= List.of(() -> fa.setExtensions(familyId, List.of(), List.of(o2)), () -> fa.releaseExtensions(familyId, List.of(one)), () -> fa.eradicateAll(familyId), fa::associations, fa::knownExtensions);
      assertEquals(List.of("NoOpener", "NoOpener", "NoOpener", "NoOpener", "NoOpener"), calls.stream().map(c -> assertThrows(IllegalStateException.class, c::run).getMessage()).toList());
    }
    finally{ FileAssociations.opener = opener; }
    assertEquals(List.of(), rig.asked);
    assertEquals(before, rig.snapshot());
  }
  @Test void noPictureIsReportedBeforeAnyQuestion(){
    var text= tmp.resolve("picture.txt");
    Util.write(text, "x");
    var unreadable= tmp.resolve("unreadable.png");
    var before= rig.snapshot();
    assertEquals("NoPicture fassoctest picture.txt neitherSvgNorPng", refused(rig.fa(true), List.of(), List.of(Rig.objective(one, rig.program("editor"), text))));
    assertEquals("NoPicture fassoctest missing.png missing", refused(rig.fa(true), List.of(), List.of(Rig.objective(one, rig.program("editor"), tmp.resolve("missing.png")))));
    assertEquals("NoPicture fassoctest missing.svg missing", refused(rig.fa(true), List.of(), List.of(Rig.objective(one, rig.program("editor"), tmp.resolve("missing.svg")))));
    Util.write(unreadable, Arrays.copyOf(Rig.png(1, 64), 60));
    assertEquals("NoPicture fassoctest unreadable.png undecodable", refused(rig.fa(true), List.of(), List.of(Rig.objective(one, rig.program("editor"), unreadable))));
    assertEquals(List.of(), rig.asked);
    assertEquals(before, rig.snapshot());
  }
  @Test void aFamilyIdTooLongForTheDeskIsNotAbleOnlyAfterEachExtensionAndEachPictureIsChecked(){
    var over= FileAssociations.familyId("f".repeat(300));
    var before= rig.snapshot();
    Function<Objective,String> error= o -> assertThrows(IllegalStateException.class, () -> rig.fa(true).setExtensions(over, List.of(rig.objective(two, "editor", 1)), List.of(o))).getMessage().split(" ")[0];
    assertEquals("NotAble", error.apply(rig.objective(one, "editor", 1)));
    assertEquals("ReservedExtension", error.apply(rig.objective(new Extension("pdf"), "editor", 1)));
    assertEquals("NoPicture", error.apply(Rig.objective(one, rig.program("editor"), tmp.resolve("missing.png"))));
    assertEquals(List.of(), rig.asked);
    assertEquals(before, rig.snapshot());
  }
  @Test void anExtensionTwiceInOneCallIsABugOfTheCaller(){
    var o1= rig.objective(one, "editor", 1);
    assertThrows(IllegalArgumentException.class, () -> rig.fa(true).setExtensions(familyId, List.of(o1), List.of(rig.objective(one, "viewer", 2))));
    assertThrows(IllegalArgumentException.class, () -> rig.fa(true).releaseExtensions(familyId, List.of(one, one)));
  }
  @EnabledOnOs(MAC) @Test void onMacOsASetForTheFamilyIdOfABundleTakesAConnectedExtensionOutOfThatBundle(){
    var f= rig.installed("otherprogram", one, two);
    var bundle= rig.apps.get(f);
    var info= bundle.resolve("Contents/Info.plist");
    Util.write(info, Util.of(() -> Files.readString(info)).replaceFirst("(<array><string>fassocone</string>)", "$1<string>fassoctwo</string>"));
    Util.req(List.of("/usr/bin/codesign", "-f", "-s", "-", bundle.toString()));
    rig.systemTypes.put(one.name(), new SystemType("com.example.fassocone", bundle));
    rig.systemTypes.put(two.name(), new SystemType("com.example.fassocone", bundle));
    rig.tags.put("com.example.fassocone", List.of(one.name(), two.name()));
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(f, List.of(o), List.of());
    assertEquals(List.of(two.name()), new Bundle(bundle).extensions().toList());
    assertEquals(List.of(one.name()+" editor", two.name()+" otherprogram"), rig.given(f).stream().map(k -> k.extension()+" "+k.program().javaPath().getFileName()).sorted().toList());
    assertEquals(List.of(Optional.of(o.program().javaPath()), Optional.of(rig.program("otherprogram"))), List.of(rig.opener(one), rig.opener(two)));
    Util.req(List.of("/usr/bin/codesign", "--verify", "--strict", bundle.toString()));
  }
  @EnabledOnOs(MAC) @Test void onMacOsASetTakesOutOfABundleOnlyTheExtensionsThatAreConnected(){
    var other= rig.installed("otherprogram", one, two, three);
    var bundle= rig.apps.get(other);
    var info= bundle.resolve("Contents/Info.plist");
    Util.write(info, Util.of(() -> Files.readString(info)).replaceFirst("(<array><string>fassocone</string>)", "$1<string>fassoctwo</string>"));
    Util.req(List.of("/usr/bin/codesign", "-f", "-s", "-", bundle.toString()));
    rig.systemTypes.put(one.name(), new SystemType("com.example.fassocone", bundle));
    rig.systemTypes.put(three.name(), new SystemType("com.example.fassocthree", bundle));
    rig.tags.put("com.example.fassocone", List.of(one.name(), two.name()));
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1), rig.objective(three, "editor", 1)), List.of());
    assertEquals(List.of(two.name(), three.name()), new Bundle(bundle).extensions().toList());
    assertEquals(List.of(two.name(), three.name()), rig.given(other).stream().map(Kept::extension).sorted(java.util.Comparator.reverseOrder()).toList());
    rig.fa(true).eradicateAll(familyId);
    assertEquals(Optional.of(rig.program("otherprogram")), rig.opener(three));
  }
  @Test void oneSettingOfTheDeskForTwoExtensionsIsNotAbleOnMacOsAndLinuxAndHoldsOnWindows(){
    if (Util.isLinux()){ Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-pair:*.fassocone\n50:text/x-pair:*.fassoctwo\n"); }
    if (Util.isWindows()){
      var o= rig.objective(one, "editor", 1);
      var other= rig.opener(two);
      rig.fa(true).setExtensions(familyId, List.of(), List.of(o));
      assertEquals(Rig.kept(o), rig.stored(familyId));
      assertEquals(Optional.of(o.program().javaPath()), rig.opener(one));
      assertEquals(other, rig.opener(two));
      return;
    }
    if (Rig.isMac()){
      rig.systemTypes.put(one.name(), new SystemType("com.example.both", Path.of("/Applications/Other.app")));
      rig.systemTypes.put(two.name(), new SystemType("com.example.both", Path.of("/Applications/Other.app")));
      rig.tags.put("com.example.both", List.of(one.name(), two.name()));
    }
    var before= rig.snapshot();
    assertEquals("NotAble fassoctest [] [fassocone]", refused(rig.fa(true), List.of(), List.of(rig.objective(one, "editor", 1))));
    assertEquals(List.of(), rig.asked);
    assertEquals(before, rig.snapshot());
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 1);
    for (var other : List.of(rig.objective(two, "viewer", 1), rig.objective(two, "editor", 2))){ assertEquals("NotAble fassoctest [] [fassocone, fassoctwo]", refused(rig.fa(true), List.of(o1), List.of(other))); }
    assertEquals(List.of(), rig.asked);
    assertEquals(before, rig.snapshot());
    rig.fa(true).setExtensions(familyId, List.of(), List.of(o1, o2));
    assertEquals(List.of(List.of(o1, o2)), rig.asked);
    List.of(o1, o2).forEach(o -> assertTrue(rig.associated(familyId, o)));
    var set= rig.snapshot();
    assertEquals("NotAble fassoctest [] [fassocone]", assertThrows(IllegalStateException.class, () -> rig.fa(true).releaseExtensions(familyId, List.of(one))).getMessage());
    assertEquals(set, rig.snapshot());
    rig.fa(true).releaseExtensions(familyId, List.of(one, two));
    assertEquals(before, rig.snapshot());
  }
  @EnabledOnOs(MAC) @Test void onMacOsConnectedExtensionsOfABundleNotSignedWithADeveloperIdentityAreTakenOutOfThatBundle(){
    var other= rig.installed("otherprogram", one, two);
    var bundle= rig.apps.get(other);
    var info= bundle.resolve("Contents/Info.plist");
    Util.write(info, Util.of(() -> Files.readString(info)).replaceFirst("<key>UTExportedTypeDeclarations</key><array>.*?</array></dict></dict></array>", "<key>UTExportedTypeDeclarations</key><array><dict><key>UTTypeIdentifier</key><string>com.example.both</string><key>UTTypeTagSpecification</key><dict><key>public.filename-extension</key><array><string>fassocone</string><string>fassoctwo</string></array></dict></dict></array>"));
    Util.req(List.of("/usr/bin/codesign", "-f", "-s", "-", bundle.toString()));
    rig.systemTypes.put(one.name(), new SystemType("com.example.both", bundle));
    rig.systemTypes.put(two.name(), new SystemType("com.example.both", bundle));
    rig.tags.put("com.example.both", List.of(one.name(), two.name()));
    rig.holders.clear();
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    assertEquals(List.of(Kept.of(o1), Kept.of(o2)), rig.given(familyId));
    assertEquals(List.of(), new Bundle(bundle).extensions().toList());
    assertEquals(Optional.of(o1.program().javaPath()), rig.opener(one));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(List.of(Kept.of(o2)), rig.given(familyId));
    assertEquals(Optional.empty(), rig.opener(one));
    assertEquals(Optional.of(o2.program().javaPath()), rig.opener(two));
    Util.req(List.of("/usr/bin/codesign", "--verify", "--strict", bundle.toString()));
  }
  @Test void aClickStartsTheProgramWithTheFile(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    if (Util.isWindows()){ Err.strCmp("[###]\""+o.program().javaPath()+"\" \"%1\"[###]", Rig.reg("query", Rig.hkcu+"Classes\\fassoctest.fassocone\\shell\\open\\command", "/ve")); return; }
    if (Rig.isMac()){
      for (var clicked : List.of("/tmp/x y.fassocone", "/tmp/x y.fassocone/")){ assertEquals(List.of("[/tmp/x y.fassocone]"), started(o, clicked)); }
      return;
    }
    assertEquals(List.of("[/tmp/x y.fassocone]"), rig.launched(rig.entry(familyId, o), "/tmp/x y.fassocone"));
  }
  @Test void aProgramWhosePathHoldsTheSignsOfTheArgumentsOfTheDesk(){
    var o= Rig.objective(one, rig.executable(rig.root.resolve(Util.isWindows() ? "programs/a%1b%Lc%2d%TEMP%e.exe" : "programs/a%1b%Lc%*d")), rig.picture(1));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(Rig.kept(o), rig.stored(familyId));
    if (Util.isLinux()){ assertEquals(List.of("[/tmp/a.fassocone]"), rig.launched(rig.entry(familyId, o), "/tmp/a.fassocone")); }
    if (!Util.isWindows()){ return; }
    var copy= Rig.windowsIcons(familyId).resolve("delegator.exe");
    assertEquals(Optional.of(copy), Rig.windowsOpener(".fassocone"));
    assertEquals(Optional.of("\""+copy+"\" \""+o.program().base16()+"\" \"%1\""), WindowsAssociations.value(Rig.hkcu+"Classes\\fassoctest.fassocone\\shell\\open\\command", ""));
    assertEquals(List.of(Kept.of(o)), Rig.inEffect(familyId));
  }
  private List<String> started(Objective o, String clicked){
    var log= rig.root.resolve("launched.log");
    Util.req(List.of(macBundle(o).resolve("Contents/Resources/start").toString(), clicked));
    var res= Util.lines(log);
    Util.ofV(() -> Files.delete(log));
    return res;
  }
  private static boolean made(Runnable file){
    try{ file.run(); return true; }
    catch (UncheckedIOException _){ return false; }
  }
  @Test void aProgramWhoseNameHoldsTheSignsOfTheTextsOfTheDesk(){
    var names= Util.isWindows() ? List.of("it's", "a b", "a&b", "a^b", "a;b", "a,0", "#a", "-a", "\u00e9") : List.of("it's", "a b", "a&b", "a\"b", "a\nb", "a\tb", "a$b", "a`b", "a\\b", "a;b", " a", "#a", "-a", "\u00e9");
    var before= rig.snapshot();
    for (var name : names){
      var o= rig.objective(one, name, 1);
      rig.fa(true).setExtensions(familyId, List.of(o), List.of());
      assertEquals(Rig.kept(o), rig.given(familyId), name);
      assertEquals(Rig.kept(o), Rig.inEffect(familyId), name);
      assertEquals(Optional.of(o.program().javaPath()), rig.opener(one), name);
      if (Util.isLinux()){ assertEquals(List.of("[/tmp/a.fassocone]"), rig.launched(rig.entry(familyId, o), "/tmp/a.fassocone"), name); }
      if (Rig.isMac()){ assertEquals(List.of("[/tmp/a.fassocone]"), started(o, "/tmp/a.fassocone"), name); }
      rig.fa(true).releaseExtensions(familyId, List.of(one));
      assertEquals(before, rig.snapshot(), name);
    }
  }
  @Test void aProgramAndAPictureWhosePathsAreNotUnicode(){
    var before= rig.snapshot();
    var program= Util.isWindows() ? rig.root.resolve("programs/ed\uD800itor.exe") : rig.raw("programs/ed%FFitor");
    made(() -> rig.executable(program));
    var named= Util.isWindows() ? rig.root.resolve("pictures/p\uDC00.png") : rig.raw("pictures/p%FE.png");
    var picture= made(() -> Util.write(named, Rig.png(0x445566, 64))) ? named : rig.picture(0x445566);
    var o= Rig.objective(one, program, picture);
    var o2= Rig.objective(two, o.program().javaPath(), picture);
    rig.fa(true).setExtensions(familyId, List.of(o, o2), List.of());
    assertEquals(Rig.kept(o, o2), rig.stored(familyId));
    if (Util.isLinux()){ assertEquals(List.of("[/tmp/a.fassocone]"), rig.launched(rig.entry(familyId, o), "/tmp/a.fassocone")); }
    if (!Util.isLinux()){ assertEquals(Optional.of(program), rig.opener(one)); }
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(Rig.kept(o2), rig.stored(familyId));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(before, rig.snapshot());
  }
  @Test void storedDataOfTheFamilyIdThatCanNotBeReadLeavesWithEradicateAll(){
    var before= rig.snapshot();
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    List.of(o1, o2).forEach(this::unreadable);
    assertEquals(List.of(), rig.stored(familyId));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(before, rig.snapshot());
  }
  private void unreadable(Objective o){
    if (Util.isWindows()){ rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\"+familyId.name()+"."+o.extension().name()+"\\shell\\open\\command", "", " ")); return; }
    var e= Rig.isMac() ? macBundle(o).resolve("Contents/Resources/start") : rig.entry(familyId, o);
    var program= Rig.isMac() ? "exec .*" : "Exec=.*";
    Util.write(e, Util.of(() -> Files.readString(e)).replaceFirst(program, Rig.isMac() ? "exec 41" : "Exec=41"));
  }
  @Test void storedDataOfTheFamilyIdThatCanNotBeReadLeavesWithTheReleaseOfItsExtension(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    rig.fa(true).setExtensions(familyId, List.of(o2), List.of());
    var expected= rig.snapshot();
    rig.fa(true).eradicateAll(familyId);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    unreadable(o1);
    assertEquals(Rig.kept(o2), rig.stored(familyId));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(expected, rig.snapshot());
  }
  @Test void storedDataEditedByHandEndsNoCallWithAnError(){
    var before= rig.snapshot();
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1), List.of());
    if (Util.isWindows()){ rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\fassoctest.fassocone\\shell\\open\\command", "", "\""+o2.program().javaPath()+"\" \"%1\" \"%1\"")+Rig.regKey(Rig.hkcu+"Classes\\.fassocone\\OpenWithProgids", "fassoctest.fassoctwo", "")); }
    else{ editedByHand(o1, o2); }
    rig.stored(familyId);
    rig.fa(true).setExtensions(familyId, List.of(o1), List.of());
    rig.fa(true).eradicateAll(familyId);
    assertEquals(before, rig.snapshot());
  }
  private void editedByHand(Objective o1, Objective o2){
    var stored= Rig.isMac() ? macBundle(o1).resolve("Contents/Resources/start") : rig.entry(familyId, o1);
    Function<Objective,String> named= o -> Rig.isMac() ? o.program().javaPath().toString() : java.util.HexFormat.of().formatHex(o.program().bytes());
    var text= Util.of(() -> Files.readString(stored)).replace(named.apply(o1), named.apply(o2));
    var last= text.strip().lines().reduce((a, b) -> b).orElseThrow();
    Util.write(stored, text+last+"\n");
  }
  @Test void setThenReleaseGivesBackTheDesk(){
    var before= rig.snapshot();
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(before, rig.snapshot());
  }
  @Test void setThenEradicateAllGivesBackTheDesk(){
    var before= rig.snapshot();
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    assertEquals(Rig.kept(o1, o2), rig.stored(familyId));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(before, rig.snapshot());
    assertEquals(List.of(), rig.stored(familyId));
  }
  private List<Runnable> releases(){ return List.of(() -> rig.fa(true).releaseExtensions(familyId, List.of(one)), () -> rig.fa(true).eradicateAll(familyId)); }
  @EnabledOnOs(MAC) @Test void onMacOsAChoiceOfThePersonForATypeOfTheFamilyIdLeavesWithThatFamilyId(){
    var before= rig.snapshot();
    for (var release : releases()){
      rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
      Rig.pick(MacAssociations.own(familyId, one.name()), "com.apple.textedit");
      assertEquals(Optional.of(Path.of("/Applications/com.apple.textedit.app")), rig.opener(one));
      release.run();
      assertEquals(Optional.empty(), rig.opener(one));
      assertEquals(before, rig.snapshot());
    }
  }
  @EnabledOnOs(MAC) @Test void onMacOsEradicateAllKeepsAChoiceOfThePersonForATypeOfAnotherExtension(){
    rig.tags.put("public.fassoctwo", List.of(two.name()));
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    Rig.pick("public.fassoctwo", "com.apple.textedit");
    rig.fa(true).eradicateAll(familyId);
    assertEquals("({LSHandlerContentType=\"public.fassoctwo\";LSHandlerRoleAll=\"com.apple.textedit\";})", Rig.defaults("read", Rig.domain(), "LSHandlers").replaceAll("\\s", ""));
  }
  @EnabledOnOs(MAC) @Test void onMacOsEradicateAllOfAFamilyIdNamedAsTheStartOfATypeKeepsAChoiceOfThePersonForThatType(){
    var com= FileAssociations.familyId("com");
    rig.tags.put("com.example.fassoctwo", List.of(two.name()));
    Rig.pick("com.example.fassoctwo", "com.apple.textedit");
    var before= rig.snapshot();
    rig.fa(true).eradicateAll(com);
    assertEquals(before, rig.snapshot());
    assertEquals(List.of(), rig.refreshed);
  }
  private void sealedOnMacOs(){
    if (!Rig.isMac()){ return; }
    var sealed= rig.apps.get(rig.installed("sealedprogram", one));
    rig.developer.add(sealed);
    rig.systemTypes.put(one.name(), new SystemType("com.example."+one.name(), sealed));
  }
  @Test void aChoiceOfThePersonComesBackOnLinuxAndMacOsAndIsGoneOnWindows(){
    sealedOnMacOs();
    rig.chosen(one, "otherProgram");
    var before= rig.snapshot();
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(Rig.kept(o), rig.stored(familyId));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    if (Util.isWindows()){ assertEquals(Optional.empty(), rig.opener(one)); assertEquals(List.of("", ""), Stream.of("UserChoice", "UserChoiceLatest").map(k -> Rig.reg("query", Rig.fileExts+".fassocone\\"+k)).toList()); return; }
    assertEquals(before, rig.snapshot());
  }
  @Test void aChoiceOfThePersonComesBackOnLinuxAndMacOsAndIsGoneOnWindowsAfterEradicateAll(){
    sealedOnMacOs();
    rig.chosen(one, "otherProgram");
    var before= rig.snapshot();
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    rig.fa(true).eradicateAll(familyId);
    if (Util.isWindows()){ assertEquals(Optional.empty(), rig.opener(one)); assertEquals(List.of("", ""), Stream.of("UserChoice", "UserChoiceLatest").map(k -> Rig.reg("query", Rig.fileExts+".fassocone\\"+k)).toList()); return; }
    assertEquals(before, rig.snapshot());
  }
  @EnabledOnOs(MAC) @Test void onMacOsAChoiceOfThePersonIsGoneWhenMacOsSavedItsSettingsBeforeTheRelease(){
    sealedOnMacOs();
    for (var release : releases()){
      rig.chosen(one, "otherProgram");
      rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
      Rig.unpick("otherProgram");
      release.run();
      assertEquals(Optional.of(rig.program("sealedprogram")), rig.opener(one));
      assertFalse(Rig.defaults("read", Rig.domain(), "LSHandlers").contains("fassoc"));
    }
  }
  @Test void anAssociationThatTheDeskMetadataGainsByOtherMeansIsInTheResultOfAssociations(){
    rig.opened(one, "otherProgram");
    var program= FileAssociations.path(rig.program("otherProgram"));
    assertTrue(rig.fa(_ -> fail()).associations().stream().anyMatch(a -> a.extension().equals(one) && a.program().equals(Optional.of(program))));
    assertTrue(rig.fa(_ -> fail()).knownExtensions().contains(one));
  }
  @Test void knownExtensionsHoldsEachExtensionOfAssociationsOnce(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1), rig.objective(two, "editor", 2)), List.of());
    var fa= rig.fa(_ -> fail());
    assertEquals(fa.associations().stream().map(IconAssociation::extension).distinct().toList(), fa.knownExtensions());
    assertTrue(fa.knownExtensions().containsAll(List.of(one, two)));
  }
  @Test void anotherProgramThatOpensTheExtensionOpensItAgainAfterTheRelease(){
    rig.opened(one, "otherProgram");
    var before= rig.snapshot();
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    if (Util.isWindows()){ assertEquals(Optional.empty(), rig.opener(one)); return; }
    assertEquals(before, rig.snapshot());
  }
  @Test void aReleaseOfTheSecondFamilyIdForTheSameExtensionGivesTheExtensionBackToTheFirst(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(Optional.of(o.program().javaPath()), rig.opener(one));
    var other= rig.objective(one, "viewer", 2);
    rig.fa(true).setExtensions(otherFamilyId, List.of(), List.of(other));
    assertEquals(List.of(List.of(other)), rig.asked);
    assertEquals(Optional.of(other.program().javaPath()), rig.opener(one));
    rig.fa(true).releaseExtensions(otherFamilyId, List.of(one));
    if (Util.isWindows()){ assertEquals(List.of(), rig.given(familyId)); assertEquals(Optional.empty(), rig.opener(one)); return; }
    assertEquals(List.of(Kept.of(o)), rig.given(familyId));
    assertEquals(Optional.of(o.program().javaPath()), rig.opener(one));
  }
  @Test void aReleaseGivesBackTheAssociationThatAnotherNameKeepsForTheSameProgram(){
    var kept= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(otherFamilyId, List.of(kept), List.of());
    var before= rig.snapshot();
    var o= rig.objective(one, "editor", 2);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertTrue(rig.associated(familyId, o));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    if (Util.isWindows()){ assertEquals(List.of(), rig.given(otherFamilyId)); assertEquals(Optional.empty(), rig.opener(one)); return; }
    assertTrue(rig.associated(otherFamilyId, kept));
    assertEquals(before, rig.snapshot());
  }
  @Test void settingAgainWhileAnotherFamilyIdHoldsTheExtensionKeepsTheEarlierSetting(){
    if (Rig.isMac()){
      rig.systemTypes.put(one.name(), new SystemType("com.example.one", Path.of("/Applications/otherProgram.app")));
      rig.tags.put("com.example.one", List.of(one.name()));
      Rig.pick("com.example.one", "otherProgram");
    }
    else{ rig.opened(one, "otherProgram"); }
    var before= rig.snapshot();
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    rig.fa(true).setExtensions(otherFamilyId, List.of(rig.objective(one, "viewer", 2)), List.of());
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    rig.fa(true).releaseExtensions(otherFamilyId, List.of(one));
    assertEquals(List.of(), rig.given(familyId));
    assertEquals(List.of(), rig.given(otherFamilyId));
    if (Util.isLinux()){ assertEquals(before, rig.snapshot()); }
    if (Util.isWindows()){ Rig.reg("delete", Rig.hkcu+"Classes\\.fassocone", "/f"); }
    if (Rig.isMac()){ Rig.unpick("otherProgram"); }
  }
  @EnabledOnOs(MAC) @Test void onMacOsATypeOfTheDeskGoesBackToTheFamilyIdThatHadItWhateverTheOrderOfTheReleases(){
    rig.systemTypes.put(one.name(), new SystemType("com.example.one", Path.of("/Applications/otherProgram.app")));
    Rig.pick("com.example.one", "otherProgram");
    var none= rig.snapshot();
    var first= rig.objective(one, "editor", 1);
    var second= rig.objective(one, "viewer", 2);
    rig.fa(true).setExtensions(otherFamilyId, List.of(first), List.of());
    var before= rig.snapshot();
    rig.fa(true).setExtensions(familyId, List.of(second), List.of());
    assertEquals(List.of(Rig.kept(first), Rig.kept(second)), List.of(rig.given(otherFamilyId), rig.given(familyId)));
    assertEquals(List.of(List.of(), Rig.kept(second)), List.of(Rig.inEffect(otherFamilyId), Rig.inEffect(familyId)));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(before, rig.snapshot());
    assertEquals(Rig.kept(first), Rig.inEffect(otherFamilyId));
    rig.fa(true).setExtensions(familyId, List.of(second), List.of());
    rig.fa(true).eradicateAll(otherFamilyId);
    assertEquals(Rig.kept(second), Rig.inEffect(familyId));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(none, rig.snapshot());
  }
  @EnabledOnOs(MAC) @Test void onMacOsTheOrderOfTheAssociationsOfAnExtensionIsTheOrderInWhichTheyOpenThatExtension(){
    var app= rig.installed("otherprogram", one);
    rig.systemTypes.put(one.name(), new SystemType("com.example.fassocone", rig.apps.get(app)));
    java.util.function.Supplier<List<FamilyId>> order= () -> rig.fa(true).associations().stream().filter(a -> a.extension().equals(one)).map(IconAssociation::familyId).toList();
    assertEquals(List.of(app), order.get());
    rig.fa(true).setExtensions(otherFamilyId, List.of(rig.objective(one, "editor", 1)), List.of());
    assertEquals(List.of(otherFamilyId, app), order.get());
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "viewer", 2)), List.of());
    assertEquals(List.of(familyId, otherFamilyId, app), order.get());
    Rig.unpick(new Bundle(rig.macBundle(otherFamilyId, rig.objective(one, "editor", 1))).identifier());
    assertEquals(List.of(familyId, app, otherFamilyId), order.get());
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(List.of(app, otherFamilyId), order.get());
    assertEquals(Optional.of(rig.program("otherprogram")), rig.opener(one));
  }
  private List<FamilyId> order(Extension e){ return rig.fa(true).associations().stream().filter(a -> a.extension().equals(e)).map(IconAssociation::familyId).toList(); }
  private void setInOrder(Extension e, FamilyId... families){ Stream.of(families).forEach(f -> rig.fa(true).setExtensions(f, List.of(rig.objective(e, f.name(), 1)), List.of())); }
  private void eachReleaseGivesTheExtensionToTheNext(Extension e, FamilyId... expected){
    for (var left= List.of(expected); !left.isEmpty(); left = left.subList(1, left.size())){
      assertEquals(left, order(e));
      assertEquals(Optional.of(rig.program(left.getFirst().name().replace("com.example.", ""))), rig.opener(e));
      rig.fa(true).releaseExtensions(left.getFirst(), List.of(e));
    }
    assertEquals(List.of(), order(e));
  }
  @EnabledOnOs(MAC) @Test void onMacOsAfterEachReleaseTheNextAssociationOpensTheExtension(){
    var app= rig.installed("otherprogram", one);
    setInOrder(one, familyId, otherFamilyId, thirdFamilyId, otherFamilyId);
    eachReleaseGivesTheExtensionToTheNext(one, otherFamilyId, thirdFamilyId, familyId, app);
    setInOrder(two, familyId, otherFamilyId, thirdFamilyId);
    rig.fa(true).releaseExtensions(familyId, List.of(two));
    setInOrder(two, familyId);
    eachReleaseGivesTheExtensionToTheNext(two, familyId, thirdFamilyId, otherFamilyId);
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(two, familyId.name(), 1), rig.objective(three, familyId.name(), 1)), List.of());
    setInOrder(two, thirdFamilyId, otherFamilyId);
    setInOrder(three, otherFamilyId, thirdFamilyId);
    eachReleaseGivesTheExtensionToTheNext(two, otherFamilyId, thirdFamilyId, familyId);
    eachReleaseGivesTheExtensionToTheNext(three, thirdFamilyId, otherFamilyId, familyId);
  }
  @EnabledOnOs(MAC) @Test void onMacOsAfterEachReleaseTheNextAssociationOpensTheExtensionAlsoWhenMacOsKeepsOnlyTheLastChoiceOfEachType(){
    setInOrder(one, familyId, otherFamilyId, thirdFamilyId, otherFamilyId);
    assertEquals(List.of(otherFamilyId, thirdFamilyId, familyId), order(one));
    Rig.onlyTheLastChoiceOfEachType();
    eachReleaseGivesTheExtensionToTheNext(one, otherFamilyId, familyId, thirdFamilyId);
  }
  @EnabledOnOs(MAC) @Test void onMacOsAProgramThatThePersonChoseKeepsItsPlaceInTheResultOfAssociationsAfterASetAndARelease(){
    var f= rig.installed("otherprogram", one);
    Supplier<List<String>> ofTwo= () -> rig.fa(true).associations().stream().filter(a -> a.extension().equals(two)).map(a -> a.familyId().name()).toList();
    var tagged= "<dict><key>LSHandlerContentTag</key><string>fassoctwo</string><key>LSHandlerContentTagClass</key><string>public.filename-extension</string><key>LSHandlerRoleAll</key><string>"+f+"</string></dict>";
    for (var earlier : List.of(false, true)){
      if (earlier){ rig.fa(true).setExtensions(familyId, List.of(rig.objective(two, "editor", 1)), List.of()); }
      if (earlier){ Rig.pick(MacAssociations.own(familyId, two.name()), f.name()); } else{ Rig.write("-array-add", tagged); }
      var before= ofTwo.get();
      assertEquals(earlier ? List.of(f.name(), "fassoctest") : List.of(f.name()), before);
      rig.fa(true).setExtensions(otherFamilyId, List.of(rig.objective(two, "viewer", 2)), List.of());
      assertEquals(Util.push(List.of("fassocother"), before), ofTwo.get());
      rig.fa(true).releaseExtensions(otherFamilyId, List.of(two));
      assertEquals(before, ofTwo.get());
      assertEquals(Optional.of(rig.program("otherprogram")), rig.opener(two));
    }
  }
  @EnabledOnOs(MAC) @Test void onMacOsAReleaseLeavesNoChoiceForATypeThatIsGone(){
    rig.fa(true).setExtensions(otherFamilyId, List.of(rig.objective(one, "viewer", 2)), List.of());
    var o= rig.objective(one, "editor", 1);
    var kept= rig.objective(two, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o, kept), List.of());
    assertEquals(rig.macBundle(familyId, o), rig.macBundle(familyId, kept));
    rig.fa(true).releaseExtensions(otherFamilyId, List.of(one));
    assertEquals(Rig.sorted(Rig.kept(o, kept)), Rig.sorted(Rig.inEffect(familyId)));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(Rig.kept(kept), Rig.inEffect(familyId));
    var left= Rig.defaults("read", Rig.domain(), "LSHandlers");
    assertFalse(left.contains("666173736f636f6e65"));
    assertEquals(1, left.split("LSHandlerContentType", -1).length - 1);
  }
  @EnabledOnOs(MAC) @Test void onMacOsACallWaitsUntilAChoiceOfThePersonIsSaved(){
    var at= java.time.Instant.now().getEpochSecond();
    MacAssociations.chosenAt = () -> List.of(978307200L, at);
    var saved= Thread.ofVirtual().start(() -> {
      java.util.concurrent.locks.LockSupport.parkNanos(1_500_000_000L);
      Rig.write("-array-add", "<dict><key>LSHandlerContentType</key><string>com.example.fassoctwo</string><key>LSHandlerRoleAll</key><string>otherProgram</string><key>LSHandlerModificationDate</key><integer>"+(at - 978307200L)+"</integer></dict>");
    });
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    assertFalse(saved.isAlive());
    var stored= Rig.defaults("read", Rig.domain(), "LSHandlers");
    assertTrue(stored.indexOf("otherProgram") < stored.indexOf("bundlesfor") && stored.contains("otherProgram"));
    MacAssociations.chosenAt = () -> List.of(at - 60);
    rig.fa(true).eradicateAll(familyId);
    assertFalse(Rig.defaults("read", Rig.domain(), "LSHandlers").contains("bundlesfor"));
  }
  @EnabledOnOs(MAC) @Test void onMacOsAReleaseReachesAChoiceOfThePersonThatIsNotSavedYet(){
    var f= rig.installed("otherprogram", two);
    for (var release : List.<Runnable>of(() -> rig.fa(true).releaseExtensions(f, List.of(one)), () -> rig.fa(true).eradicateAll(f))){
      var at= Instant.now().getEpochSecond();
      MacAssociations.chosenAt = () -> List.of(at);
      var saved= Thread.ofVirtual().start(() -> {
        java.util.concurrent.locks.LockSupport.parkNanos(1_500_000_000L);
        Rig.write("-array-add", "<dict><key>LSHandlerContentTag</key><string>fassocone</string><key>LSHandlerContentTagClass</key><string>public.filename-extension</string><key>LSHandlerRoleAll</key><string>"+f+"</string><key>LSHandlerModificationDate</key><integer>"+(at - 978307200L)+"</integer></dict>");
      });
      release.run();
      Util.ofV(() -> { try{ saved.join(); } catch (InterruptedException e){ throw new Error(e); } });
      MacAssociations.chosenAt = List::of;
      assertFalse(Rig.defaults("read", Rig.domain(), "LSHandlers").contains(f.toString()));
    }
  }
  @EnabledOnOs(MAC) @Test void onMacOsAProgramWhoseIdentifierIsTheFamilyIdAndThatDeclaresNoExtensionStoresNothingUnderThatName(){
    var bundle= rig.root.resolve("apps/caller.app");
    Util.write(bundle.resolve("Contents/Info.plist"), "<plist version=\"1.0\"><dict><key>CFBundleIdentifier</key><string>fassoctest</string></dict></plist>");
    rig.apps.put(familyId, bundle);
    rig.developer.add(bundle);
    var before= rig.snapshot();
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(Rig.kept(o), Rig.inEffect(familyId));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(before, rig.snapshot());
  }
  @EnabledOnOs(MAC) @Test void onMacOsAFileThatIsOnlyReadInABundleOfAFamilyIdThatAssociationsGivesStopsNoRelease(){
    var f= rig.installed("otherprogram", one);
    var licence= rig.apps.get(f).resolve("Contents/Resources/licence.txt");
    Util.write(licence, "x");
    Util.req(List.of("/usr/bin/codesign", "-f", "-s", "-", rig.apps.get(f).toString()));
    Util.ofV(() -> Files.setPosixFilePermissions(licence, PosixFilePermissions.fromString("r--r--r--")));
    rig.fa(true).releaseExtensions(f, List.of(one));
    assertEquals(List.of(), rig.given(f));
    Util.req(List.of("/usr/bin/codesign", "--verify", "--strict", rig.apps.get(f).toString()));
  }
  @EnabledOnOs(MAC) @Test void onMacOsAReleaseIsBlockedOnlyByATypeThatTheFamilyIdKeeps(){
    var both= new SystemType("com.example.both", Path.of("/Applications/Other.app"));
    rig.systemTypes.put(one.name(), both);
    rig.systemTypes.put(two.name(), both);
    rig.tags.put("com.example.both", List.of(one.name(), two.name()));
    rig.fa(true).setExtensions(otherFamilyId, List.of(rig.objective(one, "editor", 1), rig.objective(two, "editor", 1)), List.of());
    var kept= rig.snapshot();
    assertEquals("NotAble fassoctest [] [fassocone]", assertThrows(IllegalStateException.class, () -> rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of())).getMessage());
    assertEquals(kept, rig.snapshot());
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1), rig.objective(two, "editor", 1)), List.of());
    assertEquals(rig.stored(familyId), rig.stored(otherFamilyId));
    var before= rig.snapshot();
    assertEquals("NotAble fassoctest [] [fassocone]", assertThrows(IllegalStateException.class, () -> rig.fa(true).releaseExtensions(familyId, List.of(one))).getMessage());
    assertEquals(before, rig.snapshot());
  }
  @EnabledOnOs(MAC) @Test void onMacOsABundleWithADamagedLauncherLosesOnlyTheReleasedExtension(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    unreadable(o1);
    var bundle= macBundle(o1);
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(List.of(two.name()), new Bundle(bundle).claimed().toList());
    var plist= plist(bundle);
    assertEquals(List.of(false, true), List.of(plist.contains("fassocone"), plist.contains("fassoctwo")));
    assertTrue(Files.exists(bundle.resolve("Contents/Resources/start")));
    Util.req(List.of("/usr/bin/codesign", "--verify", "--strict", bundle.toString()));
  }
  @EnabledOnOs(MAC) @Test void onMacOsAHandlerWithAValueThatIsNoStringOrAVeryLongStringBreaksNoCall(){
    Rig.write("-array-add", "<dict><key>LSHandlerContentTag</key><integer>3</integer><key>LSHandlerContentTagClass</key><string>public.filename-extension</string><key>LSHandlerRoleAll</key><string>bundlesfor.666173736f6374657374.0123456789abcdef</string></dict>");
    Rig.write("-array-add", "<dict><key>LSHandlerContentType</key><string>"+"a".repeat(5000)+"</string><key>LSHandlerRoleAll</key><string>Other</string></dict>");
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(Rig.kept(o), rig.stored(familyId));
    rig.fa(true).eradicateAll(familyId);
    assertFalse(Rig.defaults("read", Rig.domain(), "LSHandlers").contains("bundlesfor.666173736f6374657374."));
    Rig.unpick("Other");
  }
  @EnabledOnOs(MAC) @Test void onMacOsARoleViewerOfTheFamilyIdLeavesWithEradicateAll(){
    Rig.write("-array-add", "<dict><key>LSHandlerContentType</key><string>bundlesfor.666173736f6374657374.666173736f636f6e65</string><key>LSHandlerRoleViewer</key><string>bundlesfor.666173736f6374657374.0123456789abcdef</string></dict>");
    rig.fa(true).eradicateAll(familyId);
    assertFalse(Rig.defaults("read", Rig.domain(), "LSHandlers").contains("bundlesfor.666173736f6374657374."));
  }
  @EnabledOnOs(WINDOWS) @Test void aProgIdOfTheFamilyIdForTheMachineWithAnExtensionThatIsNotAnExtensionIsNamedByNotAbleAndLeavesWithTheRights(){
    var place= Rig.machine+"fassoctest.tar.gz";
    rig.importReg(Rig.regKey(place+"\\shell\\open\\command", "", "x"));
    var before= Rig.reg("query", place, "/s");
    Rig.withDeniedDelete(place, () -> assertEquals("NotAble fassoctest [] [tar.gz]", assertThrows(IllegalStateException.class, () -> rig.fa(true).eradicateAll(familyId)).getMessage()));
    assertEquals(before, Rig.reg("query", place, "/s"));
    rig.fa(true).eradicateAll(familyId);
    assertEquals("", Rig.reg("query", place));
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsAProgIdOfTheFamilyIdWithAnExtensionThatHoldsADotLeavesWithEradicateAll(){
    rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\fassoctest.tar.gz\\shell\\open\\command", "", "x"));
    rig.fa(true).eradicateAll(familyId);
    assertEquals("", Rig.reg("query", Rig.hkcu+"Classes\\fassoctest.tar.gz"));
  }
  @DisabledOnOs(LINUX) @Test void onWindowsOrMacOsAnAssociationWithoutItsIconFileIsNotInEffect(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var icons= Util.isWindows() ? Rig.windowsIcons(familyId) : MacAssociations.own(familyId);
    Util.tree(icons).stream().filter(p -> p.getFileName().toString().matches("(fassoctest_)?[0-9a-f]{16}[.](ico|icns)")).forEach(p -> Util.ofV(() -> Files.delete(p)));
    assertEquals(List.of(), Rig.inEffect(familyId));
  }
  @DisabledOnOs(LINUX) @Test void onWindowsOrMacOsAnOrphanOfTheFamilyIdLeavesOnlyWithEradicateAll(){
    var orphan= Util.isWindows() ? Rig.windowsIcons(familyId).resolve("0000000000000000.ico") : MacAssociations.own(familyId).resolve("0000000000000000/a.app/Contents/Resources/start");
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    Util.write(orphan, "x");
    rig.fa(true).releaseExtensions(familyId, List.of(two));
    assertTrue(Files.exists(orphan));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertTrue(Files.exists(orphan));
    rig.fa(true).eradicateAll(familyId);
    assertFalse(Files.exists(orphan));
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsAUserChoiceWithNoHashIsNoChoice(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\.fassocone", "", "otherProgram.fassocone")+Rig.regKey(Rig.fileExts+".fassocone\\UserChoiceLatest\\ProgId", "ProgId", "fassoctest.fassocone"));
    assertEquals(List.of(), Rig.inEffect(familyId));
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsAUserChoiceOfTheFamilyIdStaysWithTheNextSet(){
    var choice= Rig.fileExts+".fassocone\\UserChoice";
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    rig.importReg(Rig.regKey(choice, "ProgId", "fassoctest.fassocone")+Rig.regKey(choice, "Hash", "x"));
    var o= rig.objective(one, "editor", 2);
    var before= Rig.reg("query", choice);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertNotEquals("", before);
    assertEquals(before, Rig.reg("query", choice));
    assertEquals(List.of(Kept.of(o)), Rig.inEffect(familyId));
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsADefaultOfTheExtensionThatIsNotTextIsReplaced(){
    Rig.reg("add", Rig.hkcu+"Classes\\.fassocone", "/ve", "/t", "REG_DWORD", "/d", "1", "/f");
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(List.of(Kept.of(o)), Rig.inEffect(familyId));
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsAKeyOfTheFamilyIdWhoseSubkeysCanNotBeListedIsNotAble(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    var before= rig.snapshot();
    Rig.withDenied(Rig.hkcu+"Classes\\fassoctest.fassocone\\shell", "EnumerateSubKeys", () -> assertEquals("NotAble fassoctest [] [fassocone]", assertThrows(IllegalStateException.class, () -> rig.fa(true).releaseExtensions(familyId, List.of(one))).getMessage()));
    assertEquals(before, rig.snapshot());
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsAnExtensionKeyThatCanNotBeDeletedStaysEmpty(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    Rig.withDeniedDelete(Rig.hkcu+"Classes\\.fassocone", () -> rig.fa(true).releaseExtensions(familyId, List.of(one)));
    assertEquals(List.of(), rig.stored(familyId));
    Err.strCmp("[###]Classes\\.fassocone\r\n[###]", Rig.reg("query", Rig.hkcu+"Classes", "/f", ".fassocone", "/k", "/e"));
    assertEquals("", Rig.reg("query", Rig.hkcu+"Classes\\.fassocone", "/s").strip());
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsAClassesKeyWhereNoKeyCanBeMadeIsNotAble(){
    var before= rig.snapshot();
    Rig.withDenied(Rig.hkcu+"Classes", "CreateSubKey", () -> assertEquals("NotAble fassoctest [] [fassocone]", refused(rig.fa(true), List.of(rig.objective(one, "editor", 1)), List.of())));
    assertEquals(before, rig.snapshot());
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsTheChoiceOfThePersonIsTheFirstAssociationOfItsExtension(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\otherProgram.fassocone\\shell\\open\\command", "", "\""+rig.program("viewer")+"\" \"%1\""));
    rig.chosen(one, "otherProgram");
    assertEquals(Optional.of(rig.program("viewer")), programOf());
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsDefaultsThatNameTheFamilyIdLeaveWithIt(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o, rig.objective(two, "viewer", 2)), List.of());
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(Optional.empty(), WindowsAssociations.choice(".fassocone"));
    Rig.reg("add", Rig.hkcu+"Classes\\.fassocthree", "/ve", "/t", "REG_EXPAND_SZ", "/d", "fassoctest.fassocthree", "/f");
    rig.fa(true).eradicateAll(familyId);
    assertEquals(Optional.empty(), WindowsAssociations.choice(".fassocone"));
    assertEquals("", Rig.reg("query", Rig.hkcu+"Classes\\.fassocthree"));
  }
  private void claimedByHand(Path bundle, String extension){
    var file= bundle.resolve("Contents/Info.plist");
    var type= "<string>"+MacAssociations.own(familyId, extension.replace("&amp;", "&"))+"</string>";
    var document= "<dict><key>CFBundleTypeIconFile</key><string>0123456789abcdef.icns</string><key>LSItemContentTypes</key><array>"+type+"</array></dict>\n";
    var exported= "<dict><key>UTTypeIdentifier</key>"+type+"<key>UTTypeTagSpecification</key><dict><key>public.filename-extension</key><array><string>"+extension+"</string></array></dict></dict>\n";
    var text= plist(bundle);
    Util.write(file, text.replaceFirst("(CFBundleDocumentTypes</key>\\s*<array>)", "$1"+document).replaceFirst("(UTExportedTypeDeclarations</key>\\s*<array>)", "$1"+exported));
    assertNotEquals(text, Util.of(() -> Files.readString(file)));
  }
  @EnabledOnOs(MAC) @Test void onMacOsAClaimOfAnExtensionThatIsNotAnExtensionStaysWithAReleaseAndLeavesWithEradicateAll(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var bundle= macBundle(o);
    claimedByHand(bundle, "tar.gz");
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(List.of("tar.gz"), new Bundle(bundle).claimed().toList());
    rig.fa(true).eradicateAll(familyId);
    assertFalse(Files.exists(bundle));
  }
  @EnabledOnOs(MAC) @Test void onMacOsAListOfHandlersThatIsNoArrayIsAFileThatCanNotBeWritten(){
    Rig.write("-string", "x");
    try{ assertEquals("NotAble fassoctest ["+Rig.choicesFile()+"] []", refused(rig.fa(true), List.of(rig.objective(one, "editor", 1)), List.of())); }
    finally{ Rig.defaults("delete", Rig.domain(), "LSHandlers"); }
  }
  @EnabledOnOs(MAC) @Test void onMacOsAnElementThatIsNoDictionaryIsSkipped(){
    Rig.write("-array-add", "x");
    Rig.write("-array-add", "<dict><key>LSHandlerContentType</key><string>bundlesfor.666173736f6374657374.666173736f636f6e65</string><key>LSHandlerRoleAll</key><string>bundlesfor.666173736f6374657374.0123456789abcdef</string></dict>");
    rig.fa(true).eradicateAll(familyId);
    var left= Rig.defaults("read", Rig.domain(), "LSHandlers");
    assertFalse(left.contains("bundlesfor.666173736f6374657374."));
    assertTrue(left.contains("x"));
    Rig.defaults("delete", Rig.domain(), "LSHandlers");
  }
  @EnabledOnOs(MAC) @Test void onMacOsSetExtensionsOnABundleWithADamagedLauncherKeepsTheOtherExtensions(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    unreadable(o1);
    assertEquals(List.of(), rig.stored(familyId));
    rig.fa(true).setExtensions(familyId, List.of(o1), List.of());
    assertEquals(Rig.kept(o1, o2), rig.stored(familyId));
  }
  @Test void anObjectiveSetAgainWithAReplacedPictureHoldsForTheFamilyIdWhoseIconTheScreenShows(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(otherFamilyId, List.of(o), List.of());
    Util.write(o.picture().javaPath(), Rig.png(2, 64));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(List.of(Kept.of(o)), rig.given(familyId));
    assertTrue(rig.shows(familyId, o));
    assertEquals(List.of(), Rig.inEffect(otherFamilyId));
  }
  private Path macBundle(Objective o){ return rig.macBundle(familyId, o); }
  @EnabledOnOs(MAC) @Test void onMacOsALauncherThatIsNotExecutableIsNotInEffect(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertTrue(macBundle(o).resolve("Contents/Resources/start").toFile().setExecutable(false));
    assertEquals(List.of(), Rig.inEffect(familyId));
  }
  @EnabledOnOs(MAC) @Test void onMacOsADropletThatIsChangedIsNotInEffect(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Util.write(macBundle(o).resolve("Contents/Resources/Scripts/main.scpt"), "x");
    assertEquals(List.of(), Rig.inEffect(familyId));
  }
  @EnabledOnOs(MAC) @Test void onMacOsAFileOfTheBundleThatCanNotBeReadIsNotAble(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var before= rig.snapshot();
    var plist= macBundle(o).resolve("Contents/Info.plist");
    rig.asked.clear();
    Rig.withUnreadable(plist, () -> assertEquals("NotAble fassoctest ["+plist+"] []", refused(rig.fa(true), List.of(), List.of(rig.objective(two, "editor", 1)))));
    assertEquals(List.of(), rig.asked);
    assertEquals(before, rig.snapshot());
  }
  @EnabledOnOs(MAC) @Test void onMacOsAFileOfTheBundleThatCanNotBeReadIsNotAbleForAReleaseThatKeepsTheBundleAndLeavesWithEradicateAll(){
    var before= rig.snapshot();
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o, rig.objective(two, "editor", 1)), List.of());
    var plist= macBundle(o).resolve("Contents/Info.plist");
    Rig.withUnreadable(plist, () -> {
      assertEquals("NotAble fassoctest ["+plist+"] []", assertThrows(IllegalStateException.class, () -> rig.fa(true).releaseExtensions(familyId, List.of(one))).getMessage());
      rig.fa(true).eradicateAll(familyId);
    });
    assertEquals(before, rig.snapshot());
  }
  @EnabledOnOs(MAC) @Test void onMacOsAFolderOfTheBundleThatCanNotBeReadIsNotAble(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o, rig.objective(two, "editor", 1)), List.of());
    var before= rig.snapshot();
    var folder= macBundle(o).resolve("Contents/Resources");
    rig.asked.clear();
    Rig.withUnreadable(folder, () -> {
      assertEquals("NotAble fassoctest ["+folder+"] []", refused(rig.fa(true), List.of(), List.of(rig.objective(three, "editor", 1))));
      assertEquals("NotAble fassoctest ["+macBundle(o).resolve("Contents/Info.plist")+"] []", assertThrows(IllegalStateException.class, () -> rig.fa(true).releaseExtensions(familyId, List.of(one))).getMessage());
      assertEquals("NotAble fassoctest ["+folder+"] []", assertThrows(IllegalStateException.class, () -> rig.fa(true).eradicateAll(familyId)).getMessage());
    });
    assertEquals(List.of(), rig.asked);
    assertEquals(before, rig.snapshot());
  }
  @EnabledOnOs(MAC) @Test void onMacOsAnInfoPlistThatIsMissingDoesNotParseOrNamesAnotherExecutableIsNotInEffect(){
    var o= rig.objective(one, "editor", 1);
    var plist= macBundle(o).resolve("Contents/Info.plist");
    for (var damage : List.<Runnable>of(() -> Util.ofV(() -> Files.delete(plist)), () -> Util.write(plist, plist(macBundle(o)).replace("</plist>", "")), () -> Util.write(plist, plist(macBundle(o)).replaceFirst("(CFBundleExecutable</key>\\s*<string>)droplet", "$1other")))){
      rig.fa(true).setExtensions(familyId, List.of(o), List.of());
      assertEquals(List.of(Kept.of(o)), Rig.inEffect(familyId));
      damage.run();
      assertEquals(List.of(), Rig.inEffect(familyId));
    }
  }
  @EnabledOnOs(MAC) @Test void onMacOsAClaimEditedByHandStaysInAnInfoPlistThatMacOsReads(){
    var o1= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o1, rig.objective(two, "editor", 1)), List.of());
    claimedByHand(macBundle(o1), "a&amp;\u00e9");
    assertEquals(List.of(), Rig.inEffect(familyId));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(List.of("a&\u00e9", two.name()), new Bundle(macBundle(o1)).claimed().sorted().toList());
    var plist= macBundle(o1).resolve("Contents/Info.plist");
    Err.strCmp("[###]<string>a&amp;\u00e9</string>[###]", plist(macBundle(o1)));
    assertEquals(0, Util.of(new ProcessBuilder("plutil", "-lint", plist.toString())::start).onExit().join().exitValue());
  }
  private void declaredOnlyByInfoPlist(String plist){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var file= macBundle(o).resolve("Contents/Info.plist");
    if (plist.isEmpty()){ assertEquals(0, Util.of(new ProcessBuilder("plutil", "-convert", "xml1", file.toString())::start).onExit().join().exitValue()); }
    else{ Util.write(file, "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<plist version=\"1.0\"><dict>"+plist+"</dict></plist>\n"); }
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertFalse(Files.exists(macBundle(o)));
  }
  @EnabledOnOs(MAC) @Test void onMacOsAnInfoPlistOfTextDeclaresItsExtensions(){ declaredOnlyByInfoPlist(""); }
  @EnabledOnOs(MAC) @Test void onMacOsAnExtensionGivenAsAStringInInfoPlistIsDeclared(){ declaredOnlyByInfoPlist("<key>UTExportedTypeDeclarations</key><array><dict><key>UTTypeTagSpecification</key><dict><key>public.filename-extension</key><string>fassocone</string></dict></dict></array>"); }
  @EnabledOnOs(MAC) @Test void onMacOsAnImportedTypeInInfoPlistIsDeclared(){ declaredOnlyByInfoPlist("<key>UTImportedTypeDeclarations</key><array><dict><key>UTTypeTagSpecification</key><dict><key>public.filename-extension</key><array><string>fassocone</string></array></dict></dict></array>"); }
  @EnabledOnOs(MAC) @Test void onMacOsTheExtensionsOfTheDocumentTypesInInfoPlistAreDeclared(){ declaredOnlyByInfoPlist("<key>CFBundleDocumentTypes</key><array><dict><key>CFBundleTypeExtensions</key><array><string>fassocone</string></array></dict></array>"); }
  @EnabledOnOs(MAC) @Test void onMacOsAnExtensionThatNoDocumentClaimsStaysDeclaredWithAReleaseOrASetOfAnotherExtension(){
    var o1= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o1), List.of());
    var bundle= macBundle(o1);
    var file= bundle.resolve("Contents/Info.plist");
    var declared= "<dict><key>UTTypeIdentifier</key><string>bundlesfor.666173736f6374657374.666173736f6374776f</string><key>UTTypeTagSpecification</key><dict><key>public.filename-extension</key><array><string>fassoctwo</string></array></dict></dict>";
    Util.write(file, plist(bundle).replaceFirst("(UTExportedTypeDeclarations</key>\\s*<array>)", "$1"+declared));
    assertEquals(List.of(Kept.of(o1)), rig.fa(true).associations().stream().filter(a -> a.familyId().equals(familyId) && a.program().isPresent()).map(Rig::kept).toList());
    rig.fa(true).setExtensions(familyId, List.of(o1, rig.objective(three, "editor", 1)), List.of());
    assertEquals(List.of(one.name(), three.name(), two.name()), new Bundle(bundle).extensions().sorted().toList());
    rig.fa(true).releaseExtensions(familyId, List.of(one, three));
    assertEquals(List.of(two.name()), new Bundle(bundle).extensions().toList());
    rig.fa(true).releaseExtensions(familyId, List.of(two));
    assertFalse(Files.exists(bundle));
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsTheToastOfALongerProgIdStaysWhenAShorterOneLeaves(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    Rig.reg("add", Rig.toasts, "/v", "fassoctest.fassocone_b_.fassocone_b", "/t", "REG_DWORD", "/d", "0", "/f");
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    Err.strCmp("[###]fassoctest.fassocone_b_.fassocone_b[###]", Rig.reg("query", Rig.toasts, "/v", "fassoctest.fassocone_b_.fassocone_b"));
    Rig.reg("delete", Rig.toasts, "/v", "fassoctest.fassocone_b_.fassocone_b", "/f");
  }
  @Test void theAssociationsOfOneExtensionAreInTheOrderOfTheDeskTheFirstInEffect(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    rig.fa(true).setExtensions(otherFamilyId, List.of(rig.objective(one, "viewer", 2)), List.of());
    assertEquals(Util.isWindows() ? List.of("fassocother fassocone fassocother") : List.of("fassocother fassocone fassocother", "fassoctest fassocone fassoctest"), owners());
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 3)), List.of());
    assertEquals(Util.isWindows() ? List.of("fassoctest fassocone fassoctest") : List.of("fassoctest fassocone "+(Rig.isMac() ? "fassocother" : "fassoctest"), "fassocother fassocone fassocother"), owners());
  }
  @Test void theAssociationInEffectIsTheFirstAlsoWhenAnotherFamilyIdKeepsTheSameProgram(){
    rig.fa(true).setExtensions(otherFamilyId, List.of(rig.objective(two, "editor", 1)), List.of());
    var o= rig.objective(two, "editor", 2);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertTrue(rig.associated(familyId, o));
    assertEquals(List.of(), Rig.inEffect(otherFamilyId));
    assertEquals(familyId, rig.fa(true).associations().stream().filter(a -> a.extension().equals(two)).findFirst().orElseThrow().familyId());
  }
  private List<String> owners(){ return rig.fa(true).associations().stream().filter(a -> List.of(familyId, otherFamilyId).contains(a.familyId())).map(a -> a.familyId()+" "+a.extension()+" "+a.owner()).toList(); }
  @Test void theLastSetExtensionsOwnsTheExtension(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1), rig.objective(two, "editor", 2)), List.of());
    assertEquals(List.of("fassoctest fassocone fassoctest", "fassoctest fassoctwo fassoctest"), owners());
    rig.fa(true).setExtensions(otherFamilyId, List.of(), List.of(rig.objective(one, "viewer", 3)));
    assertEquals(Util.isWindows() ? List.of("fassocother fassocone fassocother", "fassoctest fassoctwo fassoctest") : List.of("fassocother fassocone fassocother", "fassoctest fassocone fassoctest", "fassoctest fassoctwo fassoctest"), owners());
  }
  @Test void afterAReleaseOrEradicateAllTheFamilyIdOwnsNoExtensionItLeft(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1), rig.objective(two, "editor", 2)), List.of());
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(List.of("fassoctest fassoctwo fassoctest"), owners());
    rig.fa(true).eradicateAll(familyId);
    assertEquals(List.of(), rig.fa(true).associations().stream().filter(a -> a.owner().equals(familyId)).toList());
  }
  @DisabledOnOs(LINUX) @Test void onWindowsOrMacOsAWinnerWhoseCommandDoesNotStartTheProgramWithTheFileIsNoEffectOfTheFamilyId(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    if (Util.isWindows()){
      var key= Rig.hkcu+"Classes\\fassocother.fassocone";
      var own= Rig.hkcu+"Classes\\fassoctest.fassocone";
      rig.importReg(Rig.regKey(key+"\\DefaultIcon", "", WindowsAssociations.value(own+"\\DefaultIcon", "").orElseThrow())+Rig.regKey(key+"\\shell\\open\\command", "", "\""+o.program().javaPath()+"\"")+Rig.regKey(Rig.hkcu+"Classes\\.fassocone", "", "fassocother.fassocone"));
    }
    else{
      var copy= rig.macBundle(new FamilyId("fassocother"), o);
      Util.tree(macBundle(o)).stream().filter(Files::isRegularFile).forEach(p -> Util.write(copy.resolve(macBundle(o).relativize(p)), Util.content(p)));
      Util.write(copy.resolve("Contents/Info.plist"), plist(copy).replace(MacAssociations.id(familyId), MacAssociations.id(otherFamilyId)));
      Util.write(copy.resolve("Contents/Resources/start"), Util.launcher(o.program(), ""));
      assertTrue(copy.resolve("Contents/Resources/start").toFile().setExecutable(true));
      assertTrue(copy.resolve("Contents/MacOS/droplet").toFile().setExecutable(true));
      Util.req(List.of("/usr/bin/codesign", "-f", "-s", "-", copy.toString()));
      rig.registered.add(copy);
      Rig.pick(rig.typeOf(one), MacAssociations.id(otherFamilyId)+"."+copy.getParent().getFileName());
    }
    assertEquals(List.of(), Rig.inEffect(familyId));
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsAReleaseKeepsTheKeysOfOtherExtensionsAndRemovesEveryChoiceOfTheFamilyIdForItsExtensions(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1), rig.objective(two, "viewer", 2)), List.of());
    rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\.fassocthree", "", "fassoctest.fassocone")+"\r\n["+Rig.hkcu+"Classes\\.fassocthree\\OpenWithProgids]\r\n"+"\r\n["+Rig.hkcu+"Classes\\.fassocthree\\OpenWithProgids\\sub]\r\n"+Rig.regKey(Rig.hkcu+"Classes\\.fassocfour", "", "fassoctest.fassocone")+"\r\n["+Rig.hkcu+"Classes\\.fassocfour\\OpenWithProgids]\r\n");
    rig.importReg(Rig.regKey(Rig.fileExts+".fassocone\\UserChoice", "ProgId", "fassoctest.fassoctwo"));
    rig.fa(true).releaseExtensions(familyId, List.of(two));
    var notified= rig.refreshed.size();
    rig.fa(true).releaseExtensions(familyId, List.of(two));
    assertEquals(notified, rig.refreshed.size());
    assertEquals("", Rig.reg("query", Rig.fileExts+".fassocone\\UserChoice"));
    assertEquals(List.of("fassocfour", "fassocone", "fassocthree"), Rig.inEffect(familyId).stream().map(Kept::extension).toList());
    rig.importReg(Rig.regKey(Rig.fileExts+".fassocone\\UserChoice", "ProgId", "fassoctest.fassoctwo"));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(List.of(), Rig.inEffect(familyId));
    assertEquals(List.of("", ""), Stream.of("UserChoice", "UserChoiceLatest").map(k -> Rig.reg("query", Rig.fileExts+".fassocone\\"+k)).toList());
    Err.strCmp("[###]OpenWithProgids[###]", Rig.reg("query", Rig.hkcu+"Classes\\.fassocthree", "/s"));
    Err.strCmp("[###]OpenWithProgids[###]", Rig.reg("query", Rig.hkcu+"Classes\\.fassocfour", "/s"));
  }
  @DisabledOnOs(LINUX) @Test void onWindowsOrMacOsAPlaceThatCanNotBeWrittenIsNotAble(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var place= Util.isWindows() ? Util.entries(Rig.windowsIcons(familyId)).getFirst() : MacAssociations.own(familyId);
    var before= rig.snapshot();
    rig.asked.clear();
    Rig.withReadOnly(place, () -> {
      Err.strCmp("NotAble fassoctest [[###]"+place+"[###]] []", refused(rig.fa(true), List.of(), List.of(rig.objective(one, "editor", 2))));
      Err.strCmp("NotAble fassoctest [[###]"+place+"[###]] []", assertThrows(IllegalStateException.class, () -> rig.fa(true).releaseExtensions(familyId, List.of(one))).getMessage());
      Err.strCmp("NotAble fassoctest [[###]"+place+"[###]] []", assertThrows(IllegalStateException.class, () -> rig.fa(true).eradicateAll(familyId)).getMessage());
    });
    assertEquals(List.of(), rig.asked);
    assertEquals(before, rig.snapshot());
  }
  @EnabledOnOs(WINDOWS) @Test void aUserChoiceThatAloneNamesAProgIdOfTheFamilyIdLeavesWithEradicateAllOnWindows(){
    rig.chosen(one, familyId.name());
    rig.fa(true).eradicateAll(familyId);
    assertEquals(List.of("", ""), Stream.of("UserChoice", "UserChoiceLatest").map(k -> Rig.reg("query", Rig.fileExts+".fassocone\\"+k)).toList());
  }
  @Test void twoFamilyIdsSetInTurnHoldOneAssociationAtATime(){
    var before= rig.snapshot();
    var o= rig.objective(one, "editor", 1);
    var other= rig.objective(one, "viewer", 2);
    for (var i= 0; i < 6; i += 1){
      rig.fa(true).setExtensions(familyId, List.of(o), List.of());
      assertEquals(List.of(Kept.of(o)), Rig.inEffect(familyId));
      assertEquals(List.of(), Rig.inEffect(otherFamilyId));
      rig.fa(true).setExtensions(otherFamilyId, List.of(other), List.of());
      assertEquals(List.of(Kept.of(other)), Rig.inEffect(otherFamilyId));
      assertEquals(List.of(), Rig.inEffect(familyId));
    }
    assertEquals(Util.isWindows() ? List.of() : Rig.kept(o), rig.stored(familyId));
    rig.fa(true).eradicateAll(otherFamilyId);
    rig.fa(true).eradicateAll(familyId);
    assertEquals(before, rig.snapshot());
  }
  @Test void aReleaseKeepsTheAssociationsOfItsProgramsUnderAnotherFamilyId(){
    var mine= rig.objective(one, "editor", 1);
    var shared= rig.objective(two, "editor", 2);
    var kept= rig.objective(three, "viewer", 3);
    rig.fa(true).setExtensions(familyId, List.of(mine), List.of());
    rig.fa(true).setExtensions(otherFamilyId, List.of(shared, kept), List.of());
    var before= rig.snapshot();
    rig.fa(true).releaseExtensions(familyId, List.of(two));
    assertEquals(before, rig.snapshot());
    rig.fa(true).eradicateAll(familyId);
    assertEquals(List.of(), rig.stored(familyId));
    assertEquals(List.of(Kept.of(kept), Kept.of(shared)), rig.given(otherFamilyId));
  }
  @Test void releasingOneOfTwoExtensionsOfOneProgramKeepsTheOther(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    assertEquals(Optional.of(o1.program().javaPath()), rig.opener(one));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(List.of(Kept.of(o2)), rig.given(familyId));
    assertNotEquals(Optional.of(o1.program().javaPath()), rig.opener(one));
    assertTrue(rig.associated(familyId, o2));
  }
  private List<String> left(Objective o){
    if (!Rig.isMac()){ return List.of(rig.snapshot()); }
    return Util.push(Util.tree(rig.root.resolve("home/Library/Application Support")).stream().map(Path::toString).toList(), List.of(plist(macBundle(o)), Rig.defaults("read", Rig.domain(), "LSHandlers")));
  }
  @Test void releasingOneOfTwoExtensionsOfOneProgramLeavesWhatASetOfTheOtherLeaves(){
    var o2= rig.objective(two, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o2), List.of());
    var expected= left(o2);
    for (var picture : List.of(1, 2)){
      rig.fa(true).eradicateAll(familyId);
      rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", picture), o2), List.of());
      rig.fa(true).releaseExtensions(familyId, List.of(one));
      assertEquals(Rig.kept(o2), Rig.inEffect(familyId));
      assertEquals(expected, left(o2));
    }
  }
  @Test void aReplacedPictureMakesSetExtensionsAskAgainAndStoreTheNewIcon(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(), List.of(o));
    Util.write(o.picture().javaPath(), Rig.png(2, 64));
    assertEquals(Rig.kept(o), rig.stored(familyId));
    rig.fa(true).setExtensions(familyId, List.of(), List.of(o));
    assertEquals(List.of(List.of(o), List.of(o)), rig.asked);
    assertEquals(List.of(Kept.of(o)), rig.given(familyId));
    assertTrue(rig.shows(familyId, o));
  }
  @Test void aPictureThatCanNotBeReadIsNoPicture(){
    var picture= rig.picture(0x123456);
    Rig.withUnreadable(picture, () -> assertEquals("NoPicture fassoctest "+picture.getFileName()+" unreadable", refused(rig.fa(true), List.of(), List.of(Rig.objective(one, rig.program("editor"), picture)))));
  }
  @Test void anSvgPictureTheLambdaCanNotReadOrThatIsNotSquareIsNoPicture(){
    var broken= rig.root.resolve("pictures/broken.svg");
    Util.write(broken, "<svg/>");
    assertEquals("NoPicture fassoctest broken.svg undecodable", refused(rig.fa(true), List.of(), List.of(Rig.objective(one, rig.program("editor"), broken))));
    var wide= rig.root.resolve("pictures/wide.svg");
    Util.write(wide, "<svg viewBox=\"0 0 2 1\"><rect fill=\"#000000\"/></svg>");
    assertEquals("NoPicture fassoctest wide.svg notSquare", refused(rig.fa(true), List.of(), List.of(Rig.objective(one, rig.program("editor"), wide))));
    var empty= rig.root.resolve("pictures/empty.svg");
    Util.write(empty, "<svg viewBox=\"0 0 0 0\"></svg>");
    assertEquals("NoPicture fassoctest empty.svg undecodable", refused(rig.fa(true), List.of(), List.of(Rig.objective(one, rig.program("editor"), empty))));
    assertEquals(List.of(), rig.asked);
  }
  @Test void aPictureThatCanNotBeReadAnyMoreKeepsTheAssociationAndSetExtensionsEndsWithNoPicture(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Util.write(o.picture().javaPath(), Arrays.copyOf(Rig.png(1, 64), 60));
    assertEquals(Rig.kept(o), rig.stored(familyId));
    assertEquals("NoPicture fassoctest 1.png undecodable", refused(rig.fa(true), List.of(o), List.of()));
  }
  @Test void aSetReadsEachPictureOnce(){
    var o= Rig.objective(one, rig.program("editor"), rig.svg(0x123456));
    var read= new CopyOnWriteArrayList<Path>();
    withSvg(p -> { read.add(p); return Rig.svg(p); }).setExtensions(familyId, List.of(o), List.of(new Objective(two, o.program(), o.picture())));
    assertEquals(List.of(o.picture().javaPath()), read);
  }
  private FileAssociations withSvg(Function<Path,Optional<FileAssociations.Svg>> svg){
    var fa= rig.fa(true);
    return new FileAssociations(fa.refused(), fa.notAble(), fa.reservedExtension(), fa.noPicture(), fa.noScreen(), fa.noOpener(), svg, fa.ask());
  }
  @Test void anExceptionOfAFunctionOfTheCallerEndsTheCallAndChangesNothing(){
    var o= Rig.objective(one, rig.program("editor"), rig.svg(0x123456));
    var before= rig.snapshot();
    IntFunction<byte[]> png= _ -> { throw new ArithmeticException(); };
    for (var fa : List.of(rig.fa(_ -> { throw new ArithmeticException(); }), withSvg(_ -> { throw new ArithmeticException(); }), withSvg(_ -> Optional.of(new FileAssociations.Svg(1, 1, png))))){
      assertThrows(ArithmeticException.class, () -> fa.setExtensions(familyId, List.of(), List.of(o)));
    }
    assertEquals(before, rig.snapshot());
  }
  @Test void associationsReadsNoPicture(){
    var o= Rig.objective(one, rig.program("editor"), rig.svg(0x123456));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Rig.withUnreadable(o.picture().javaPath(), () -> assertEquals(List.of(Optional.of(o.program())), rig.fa(_ -> fail()).associations().stream().filter(a -> a.familyId().equals(familyId)).map(IconAssociation::program).toList()));
  }
  @Test void associationsGivesEachKeptAssociationAlsoWhenItIsNotInEffect(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    assertEquals(List.of(Kept.of(o1), Kept.of(o2)), rig.given(familyId));
    rig.fa(true).setExtensions(otherFamilyId, List.of(), List.of(rig.objective(two, "editor", 3)));
    assertEquals(Util.isWindows() ? List.of(Kept.of(o1)) : List.of(Kept.of(o1), Kept.of(o2)), rig.given(familyId));
    assertEquals(List.of(Kept.of(o1)), Rig.inEffect(familyId));
  }
  @Test void associationsGivesOnceAnAssociationThatAFamilyIdStoresTwice(){
    var program= rig.program("otherviewer");
    if (Util.isWindows()){
      rig.importReg(Util.join(Stream.of(one, two).map(e -> opens(Rig.hkcu+"Classes\\otherProgram."+e, "open", program)+Rig.regKey(Rig.hkcu+"Classes\\.fassocone\\OpenWithProgids", "otherProgram."+e, "")), "", ""));
    }
    if (Util.isLinux()){ Stream.of("0123456789abcdef", "fedcba9876543210").forEach(h -> Util.write(rig.root.resolve("home/applications/otherprogram_"+h+".desktop"), "[Desktop Entry]\nType=Application\nName=o\nExec=\""+program+"\" %f\nMimeType=text/x-fassocone;\n")); }
    if (Rig.isMac()){
      rig.folderTypes.put(one.name(), new SystemType("com.example.folder", Path.of("/Applications/Other.app")));
      rig.fa(true).setExtensions(familyId, List.of(Rig.objective(one, program, rig.picture(1))), List.of());
    }
    assertEquals(1, rig.fa(true).associations().stream().filter(a -> a.extension().equals(one) && a.program().equals(Optional.of(FileAssociations.path(program)))).count());
  }
  @Test void associationsGivesNoExtensionWithAnEmptyText(){
    if (Util.isWindows()){
      rig.importReg(Rig.regKey(Rig.machine+".", "", "otherProgram.fassocone")+opens(Rig.hkcu+"Classes\\otherProgram.fassocone", "open", rig.program("viewer")));
      assertTrue(rig.fa(true).knownExtensions().stream().noneMatch(e -> e.name().isEmpty()));
      return;
    }
    if (Rig.isMac()){ return; }
    Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-fassocone:*.\n50:text/x-fassocone:*.fassocone\n");
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    assertEquals(List.of(one), rig.fa(true).knownExtensions());
  }
  @Test void twoCallsOfAssociationsWithNoChangeInBetweenGiveTheSameFamilyIdsExtensionsAndProgramsInTheSameOrder(){
    rig.fa(true).setExtensions(otherFamilyId, List.of(rig.objective(two, "viewer", 2), rig.objective(one, "viewer", 3)), List.of());
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(three, "editor", 1)), List.of());
    var first= rig.fa(true).associations().stream().map(a -> a.familyId()+" "+a.extension()+" "+a.program()).toList();
    assertEquals(first, rig.fa(true).associations().stream().map(a -> a.familyId()+" "+a.extension()+" "+a.program()).toList());
    assertTrue(first.size() >= 3);
  }
  @Test void eradicateAllOfAFamilyIdThatAssociationsGivesLeavesNoAssociationOfThatFamilyId(){
    var f= rig.installed("otherprogram", one);
    rig.fa(true).eradicateAll(f);
    assertEquals(List.of(), rig.given(f));
  }
  @EnabledOnOs(MAC) @Test void onMacOsEradicateAllOfAFamilyIdThatAssociationsGivesKeepsItsChoiceForAUrlScheme(){
    var f= rig.installed("otherprogram", one);
    Rig.write("-array-add", "<dict><key>LSHandlerURLScheme</key><string>fassocscheme</string><key>LSHandlerRoleAll</key><string>"+f+"</string></dict>");
    rig.fa(true).eradicateAll(f);
    assertEquals(List.of(), rig.given(f));
    assertTrue(Rig.defaults("read", Rig.domain(), "LSHandlers").contains("fassocscheme"));
  }
  @EnabledOnOs(MAC) @Test void onMacOsEradicateAllOfAFamilyIdThatAssociationsGivesKeepsItsChoiceForATypeWithNoExtension(){
    var f= rig.installed("otherprogram", one);
    Rig.pick("public.folder", f.toString());
    rig.fa(true).eradicateAll(f);
    assertEquals(List.of(), rig.given(f));
    assertTrue(Rig.defaults("read", Rig.domain(), "LSHandlers").contains("public.folder"));
  }
  @EnabledOnOs(MAC) @Test void onMacOsEradicateAllOfAFamilyIdThatAssociationsGivesKeepsItsDocumentTypeForATypeWithNoExtension(){
    var f= rig.installed("otherprogram", one);
    var bundle= rig.apps.get(f);
    var info= bundle.resolve("Contents/Info.plist");
    var folder= "<dict><key>CFBundleTypeRole</key><string>Viewer</string><key>LSItemContentTypes</key><array><string>public.folder</string></array></dict>";
    Util.write(info, Util.of(() -> Files.readString(info)).replace("<key>CFBundleDocumentTypes</key><array>", "<key>CFBundleDocumentTypes</key><array>"+folder));
    Util.req(List.of("/usr/bin/codesign", "-f", "-s", "-", bundle.toString()));
    rig.fa(true).eradicateAll(f);
    assertEquals(List.of(), rig.given(f));
    Err.strCmp("[###]<key>CFBundleDocumentTypes</key>[###]<string>public.folder</string>[###]", plist(bundle));
  }
  @EnabledOnOs(MAC) @Test void onMacOsAFamilyIdThatAssociationsGivesForABundleSignedWithADeveloperIdentityIsNotAble(){
    var f= rig.installed("otherprogram", one, two);
    rig.developer.add(rig.apps.get(f));
    notAble(() -> rig.fa(true).eradicateAll(f), "fassocone, fassoctwo");
    notAble(() -> rig.fa(true).releaseExtensions(f, List.of(one)), "fassocone");
    notAble(() -> rig.fa(true).setExtensions(f, List.of(rig.objective(one, "otherprogram", 1)), List.of()), "fassocone");
  }
  @EnabledOnOs(MAC) @Test void onMacOsSetExtensionsOverABundleSignedWithADeveloperIdentityKeepsItsDeclaration(){
    var other= rig.installed("otherprogram", one);
    var bundle= rig.apps.get(other);
    rig.developer.add(bundle);
    rig.systemTypes.put(one.name(), new SystemType("com.example."+one.name(), bundle));
    var before= plist(bundle);
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var all= rig.fa(true).associations().stream().filter(a -> a.extension().equals(one)).map(a -> List.of(a.familyId(), a.program(), a.owner())).toList();
    assertEquals(List.of(List.of(familyId, Optional.of(o.program()), other), List.of(other, Optional.of(FileAssociations.path(rig.program("otherprogram"))), other)), all);
    assertEquals(Optional.of(o.program().javaPath()), rig.opener(one));
    assertEquals(before, plist(bundle));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(List.of(), rig.given(familyId));
    assertEquals(Optional.of(rig.program("otherprogram")), rig.opener(one));
  }
  @EnabledOnOs(MAC) @Test void onMacOsSetThenReleaseOfAFamilyIdThatAssociationsGivesLeavesItsBundleAsItWas(){
    var f= rig.installed("otherprogram", one);
    var bundle= rig.apps.get(f);
    var before= List.of(rig.given(f), Util.entries(bundle.resolve("Contents/Resources")), plist(bundle));
    rig.fa(true).setExtensions(f, List.of(rig.objective(two, "otherprogram", 1)), List.of());
    assertEquals(2, rig.given(f).size());
    rig.fa(true).releaseExtensions(f, List.of(two));
    assertEquals(before, List.of(rig.given(f), Util.entries(bundle.resolve("Contents/Resources")), plist(bundle)));
  }
  @EnabledOnOs(MAC) @Test void onMacOsSetThenReleaseOfATypeOfTheDeskForAFamilyIdThatAssociationsGivesLeavesItsBundleAsItWas(){
    var f= rig.installed("otherprogram", one);
    var bundle= rig.apps.get(f);
    var info= bundle.resolve("Contents/Info.plist");
    Util.write(info, Util.of(() -> Files.readString(info)).replace("UTExportedTypeDeclarations", "UTImportedTypeDeclarations"));
    Util.req(List.of("/usr/bin/codesign", "-f", "-s", "-", bundle.toString()));
    rig.systemTypes.put(two.name(), new SystemType("public.fassoctwo", Path.of("/")));
    rig.tags.put("public.fassoctwo", List.of(two.name()));
    var before= List.of(rig.given(f), Util.entries(bundle.resolve("Contents/Resources")), plist(bundle));
    rig.fa(true).setExtensions(f, List.of(rig.objective(two, "otherprogram", 1)), List.of());
    assertEquals(Optional.of(rig.program("otherprogram")), rig.opener(two));
    rig.fa(true).releaseExtensions(f, List.of(two));
    assertEquals(before, List.of(rig.given(f), Util.entries(bundle.resolve("Contents/Resources")), plist(bundle)));
  }
  @EnabledOnOs(MAC) @Test void onMacOsAnExtensionOfFoldersOpensTheFolderAndTheFile(){
    rig.folderTypes.put(one.name(), new SystemType("com.example.folder", Path.of("/Applications/Other.app")));
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var bundle= rig.registered.getLast();
    Err.strCmp("[###]<string>bundlesfor.666173736f6374657374.666173736f636f6e65</string>[###]<string>com.example.folder</string>[###]<key>UTExportedTypeDeclarations</key>[###]<string>public.data</string>[###]<string>bundlesfor.666173736f6374657374.666173736f636f6e65</string>[###]", plist(bundle));
    Err.strCmp("[###]\"com.example.folder\";[###]", Rig.defaults("read", Rig.domain(), "LSHandlers"));
    Err.strCmp("[###]\"bundlesfor.666173736f6374657374.666173736f636f6e65\";[###]", Rig.defaults("read", Rig.domain(), "LSHandlers"));
    assertEquals(Rig.kept(o), rig.given(familyId));
    rig.refreshed.clear();
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(List.of(), rig.refreshed);
    Rig.pick("com.example.folder", "Other");
    assertEquals(List.of(), Rig.inEffect(familyId));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(Rig.kept(o), Rig.inEffect(familyId));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertFalse(Files.exists(MacAssociations.own(familyId)));
    assertFalse(Rig.defaults("read", Rig.domain(), "LSHandlers").contains("fassoc"));
  }
  @EnabledOnOs(MAC) @Test void onMacOsAnExtensionWithATypeOfFilesAndATypeOfFoldersOpensTheFolderAndTheFile(){
    rig.systemTypes.put(one.name(), new SystemType("com.example.file", Path.of("/Applications/Other.app")));
    rig.folderTypes.put(one.name(), new SystemType("com.example.folder", Path.of("/Applications/Other.app")));
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Err.strCmp("[###]<string>com.example.file</string>[###]<string>com.example.folder</string>[###]<key>UTExportedTypeDeclarations</key>[###]", plist(rig.registered.getLast()));
    assertEquals(Rig.kept(o), Rig.inEffect(familyId));
  }
  @EnabledOnOs(MAC) @Test void onMacOsAnExtensionOfFoldersOfABundleNotSignedWithADeveloperIdentityOpensTheFolderAndTheFileAndLeavesThatBundleAsItWas(){
    var other= rig.installed("otherprogram", one);
    rig.folderTypes.put(one.name(), new SystemType("com.example."+one.name(), rig.apps.get(other)));
    var before= List.of(rig.given(other), plist(rig.apps.get(other)));
    var own= "bundlesfor.666173736f6374657374.666173736f636f6e65";
    for (var o : List.of(rig.objective(one, "editor", 1), rig.objective(one, "viewer", 2))){
      rig.fa(true).setExtensions(familyId, List.of(o), List.of());
      assertEquals(List.of(own, own+"-folder", "com.example.fassocone"), new Bundle(rig.macBundle(familyId, o)).types().toList());
      assertEquals(Rig.kept(o), Rig.inEffect(familyId));
      assertEquals(before, List.of(rig.given(other), plist(rig.apps.get(other))));
    }
    rig.fa(true).eradicateAll(familyId);
    assertFalse(Files.exists(MacAssociations.own(familyId)));
    assertFalse(Rig.defaults("read", Rig.domain(), "LSHandlers").contains("fassoc"));
  }
  private static String plist(Path bundle){ return new String(Util.req(List.of("/usr/bin/plutil", "-convert", "xml1", "-o", "-", bundle.resolve("Contents/Info.plist").toString())), StandardCharsets.UTF_8); }
  @EnabledOnOs(MAC) @Test void onMacOsAReleaseKeepsTheEntitlementsAndTheQuarantineOfABundleNotSignedWithADeveloperIdentity() throws Exception{
    var f= rig.installed("otherprogram", one, two);
    var bundle= rig.apps.get(f);
    var entitlements= rig.root.resolve("entitlements.plist");
    Util.write(entitlements, "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<plist version=\"1.0\"><dict><key>com.apple.security.cs.allow-jit</key><true/></dict></plist>\n");
    Util.req(List.of("/usr/bin/codesign", "-f", "-s", "-", "--entitlements", entitlements.toString(), bundle.toString()));
    Util.req(List.of("/usr/bin/xattr", "-w", "com.apple.quarantine", "00c1;6b28d730;Safari;", bundle.toString()));
    var before= new String(Util.req(List.of("/usr/bin/codesign", "-d", "--entitlements", "-", "--xml", bundle.toString())), StandardCharsets.UTF_8).replaceAll("(?s)^.*?<\\?xml", "<?xml");
    rig.fa(true).releaseExtensions(f, List.of(one));
    assertEquals(List.of(two.name()), rig.given(f).stream().map(Kept::extension).toList());
    assertEquals(before, new String(Util.req(List.of("/usr/bin/codesign", "-d", "--entitlements", "-", "--xml", bundle.toString())), StandardCharsets.UTF_8).replaceAll("(?s)^.*?<\\?xml", "<?xml"));
    assertEquals("00c1;6b28d730;Safari;\n", new String(Util.req(List.of("/usr/bin/xattr", "-p", "com.apple.quarantine", bundle.toString())), StandardCharsets.UTF_8));
    Util.req(List.of("/usr/bin/codesign", "--verify", "--strict", bundle.toString()));
  }
  @EnabledOnOs(MAC) @Test void onMacOsAReleaseKeepsTheFilesOfTheBundleOfAFamilyIdThatAssociationsGivesThatItsInfoPlistDoesNotName(){
    var f= rig.installed("otherprogram", one, two);
    var own= rig.apps.get(f).resolve("Contents/Resources/0123456789abcdef.icns");
    Util.write(own, "x");
    Util.req(List.of("/usr/bin/codesign", "-f", "-s", "-", rig.apps.get(f).toString()));
    rig.fa(true).releaseExtensions(f, List.of(one));
    assertTrue(Files.exists(own));
  }
  @EnabledOnOs(MAC) @Test void onMacOsAFileThatCanNotBeReadInABundleOfAFamilyIdThatAssociationsGivesIsNotAble(){
    var f= rig.installed("otherprogram", one, two);
    var resource= rig.apps.get(f).resolve("Contents/Resources/data.txt");
    Util.write(resource, "x");
    Util.req(List.of("/usr/bin/codesign", "-f", "-s", "-", rig.apps.get(f).toString()));
    var before= rig.snapshot();
    Rig.withUnreadable(resource, () -> {
      Err.strCmp("NotAble "+f+" ["+rig.apps.get(f).resolve("Contents/Info.plist")+"] []", assertThrows(IllegalStateException.class, () -> rig.fa(true).setExtensions(f, List.of(rig.objective(one, "otherprogram", 1)), List.of())).getMessage());
      Err.strCmp("NotAble "+f+" ["+rig.apps.get(f).resolve("Contents/Info.plist")+"] []", assertThrows(IllegalStateException.class, () -> rig.fa(true).releaseExtensions(f, List.of(one))).getMessage());
    });
    assertEquals(before, rig.snapshot());
  }
  @EnabledOnOs(MAC) @Test void onMacOsAFolderThatCanNotBeReadInABundleOfAFamilyIdThatAssociationsGivesIsNotAble(){
    var f= rig.installed("otherprogram", one, two);
    var folder= rig.apps.get(f).resolve("Contents/MacOS");
    var before= rig.snapshot();
    Rig.withUnreadable(folder, () -> {
      Err.strCmp("NotAble "+f+" ["+rig.apps.get(f).resolve("Contents/Info.plist")+"] []", assertThrows(IllegalStateException.class, () -> rig.fa(true).setExtensions(f, List.of(rig.objective(one, "otherprogram", 1)), List.of())).getMessage());
      Err.strCmp("NotAble "+f+" ["+rig.apps.get(f).resolve("Contents/Info.plist")+"] []", assertThrows(IllegalStateException.class, () -> rig.fa(true).releaseExtensions(f, List.of(one))).getMessage());
    });
    assertEquals(before, rig.snapshot());
  }
  @EnabledOnOs(MAC) @Test void onMacOsAFileThatCanNotBeReadInABundleWhoseTypeIsTakenIsNotAble(){
    var other= rig.installed("otherprogram", one);
    var resource= rig.apps.get(other).resolve("Contents/Resources/data.txt");
    Util.write(resource, "x");
    Util.req(List.of("/usr/bin/codesign", "-f", "-s", "-", rig.apps.get(other).toString()));
    rig.systemTypes.put(one.name(), new SystemType("com.example."+one.name(), rig.apps.get(other)));
    rig.tags.put("com.example."+one.name(), List.of(one.name(), two.name()));
    var before= rig.snapshot();
    Rig.withUnreadable(resource, () -> Err.strCmp("NotAble fassoctest ["+rig.apps.get(other).resolve("Contents/Info.plist")+"] []", refused(rig.fa(true), List.of(rig.objective(one, "editor", 1)), List.of())));
    assertEquals(before, rig.snapshot());
  }
  @Test void setExtensionsOfAFamilyIdThatAssociationsGivesKeepsItsOtherAssociations(){
    var f= rig.installed("otherprogram", two);
    var kept= rig.given(f);
    assertEquals(1, kept.size());
    var o1= rig.objective(one, "otherprogram", 1);
    assertNotEquals(Optional.of(o1.program().javaPath()), rig.opener(one));
    rig.fa(true).setExtensions(f, List.of(o1), List.of());
    assertEquals(List.of(Kept.of(o1), kept.getFirst()), Rig.sorted(rig.given(f)));
    assertEquals(Optional.of(o1.program().javaPath()), rig.opener(one));
  }
  @Test void aFamilyIdOfOddCharactersThatAssociationsGivesWorksLikeAnyFamilyId(){
    for (var name : List.of("it's r&d", "\u00e9diteur", "a%b=c")){
      var f= rig.installed(name, one);
      var kept= rig.given(f);
      var o= rig.objective(two, "editor", 1);
      rig.fa(true).setExtensions(f, List.of(o), List.of());
      assertTrue(Rig.inEffect(f).contains(Kept.of(o)), name);
      assertEquals(Optional.of(o.program().javaPath()), rig.opener(two), name);
      rig.fa(true).releaseExtensions(f, List.of(two));
      assertEquals(kept, rig.given(f), name);
      rig.fa(true).eradicateAll(f);
      assertEquals(List.of(), rig.given(f), name);
    }
  }
  @Test void aFamilyIdThatAssociationsGivesShowsAsTheTextOfTheDesk(){
    assertEquals(Util.isWindows() ? "\u00e9diteur" : Rig.isMac() ? "com.example.\u00e9diteur" : "\u00e9diteur.desktop", rig.installed("\u00e9diteur", one).name());
  }
  @Test void anExtensionThatAssociationsGivesWorksLikeAnyExtension(){
    var names= Util.isWindows() ? Rig.windowsNames : Stream.of("c++", "ht~", "key-tef", "json_crash", "a.b", "\u00e9 x", "a&<;\"'b", "\u00e9").filter(n -> !Rig.isMac() || !n.matches(".*[. ].*")).toList();
    for (var name : names){
      assertThrows(IllegalArgumentException.class, () -> FileAssociations.extension(name));
      if (name.chars().anyMatch(c -> c >= 128)){ rig.variables.put("KDE_SESSION_VERSION", "6"); }
      var f= rig.installed("otherprogram", new Extension(name), two);
      var bundle= Optional.ofNullable(rig.apps.get(f));
      var e= rig.fa(true).associations().stream().map(IconAssociation::extension).filter(x -> x.name().equals(name)).findFirst().orElseThrow();
      var o= rig.objective(e, "editor", 1);
      rig.fa(true).setExtensions(familyId, List.of(o), List.of());
      assertEquals(Rig.kept(o), rig.given(familyId));
      assertEquals(Rig.kept(o), Rig.inEffect(familyId));
      rig.fa(true).releaseExtensions(familyId, List.of(e));
      assertEquals(List.of(), rig.given(familyId));
      if (Rig.isMac()){
        assertFalse(Files.exists(MacAssociations.own(familyId)));
        assertFalse(Rig.defaults("read", Rig.domain(), "LSHandlers").contains("bundlesfor"));
      }
      assertTrue(bundle.stream().allMatch(Files::exists));
      rig.apps.clear();
      bundle.ifPresent(Util::rmTree);
    }
  }
  @EnabledOnOs(MAC) @Test void onMacOsAFamilyIdThatAssociationsGivesTakesAnyProgram(){
    var f= rig.installed("otherprogram", two);
    var before= List.of(rig.given(f), plist(rig.apps.get(f)), Rig.defaults("read", Rig.domain(), "LSHandlers").replaceAll("[()\\s]", ""));
    var kept= rig.given(f).getFirst();
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(f, List.of(o), List.of());
    assertEquals(List.of(Kept.of(o), kept), Rig.sorted(rig.given(f)));
    assertEquals(Optional.of(o.program().javaPath()), rig.opener(one));
    assertEquals(Optional.of(kept.program().javaPath()), rig.opener(two));
    rig.fa(true).releaseExtensions(f, List.of(one));
    assertEquals(before, List.of(rig.given(f), plist(rig.apps.get(f)), Rig.defaults("read", Rig.domain(), "LSHandlers").replaceAll("[()\\s]", "")));
    assertFalse(Files.exists(MacAssociations.own(f)));
    var o2= rig.objective(two, "editor", 1);
    rig.fa(true).setExtensions(f, List.of(o2), List.of());
    assertEquals(List.of(Kept.of(o2), kept), rig.given(f));
    assertEquals(before.get(1), plist(rig.apps.get(f)));
    assertEquals(Optional.of(o2.program().javaPath()), rig.opener(two));
    rig.fa(true).eradicateAll(f);
    assertEquals(List.of(), rig.given(f));
    assertFalse(Files.exists(MacAssociations.own(f)));
  }
  private List<String> ofTwo(){ return rig.fa(true).associations().stream().filter(a -> a.extension().equals(two)).map(a -> a.familyId()+" "+a.program().map(p -> p.javaPath().getFileName().toString().replace(".exe", "")).orElse("none")+" "+a.owner()).toList(); }
  @Test void aNameThatDeclaresAnExtensionAndStartsNoProgramDeclaresThatExtensionAgainAfterASetAndARelease(){
    var f= rig.declared("otherProgram", two);
    var none= f+" none "+f;
    assertEquals(List.of(none), ofTwo());
    assertEquals(Optional.empty(), rig.opener(two));
    var before= rig.snapshot();
    var o= rig.objective(two, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertTrue(rig.associated(familyId, o));
    if (!Util.isWindows()){ assertEquals(List.of("fassoctest editor "+f, none), ofTwo()); }
    rig.fa(true).releaseExtensions(familyId, List.of(two));
    assertEquals(Optional.empty(), rig.opener(two));
    if (Util.isWindows()){ return; }
    assertEquals(List.of(none), ofTwo());
    assertEquals(before, rig.snapshot());
  }
  @Test void aFamilyIdThatStoresAnIconAndNoMoreAProgramForAnExtensionIsInTheResultOfAssociationsWithNoProgram(){
    var o= rig.objective(two, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    if (Util.isWindows()){ Rig.reg("delete", Rig.hkcu+"Classes\\fassoctest.fassoctwo\\shell", "/f"); }
    if (Util.isLinux()){ Util.ofV(() -> Files.delete(rig.entry(familyId, o))); }
    if (Rig.isMac()){ Util.ofV(() -> Files.delete(macBundle(o).resolve("Contents/Resources/start"))); }
    assertNotEquals(Optional.of(o.program().javaPath()), rig.opener(two));
    assertEquals(List.of("fassoctest none fassoctest"), ofTwo());
    assertTrue(rig.fa(true).knownExtensions().contains(two));
  }
  @Test void aNameThatDeclaresAnExtensionAndStartsNoProgramWorksLikeAnyFamilyId(){
    var f= rig.declared("otherProgram", two);
    var none= ofTwo();
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(f, List.of(o), List.of());
    assertTrue(rig.associated(f, o));
    assertEquals(none, ofTwo());
    rig.fa(true).releaseExtensions(f, List.of(two));
    assertEquals(List.of(), ofTwo());
    assertTrue(rig.associated(f, o));
    rig.fa(true).releaseExtensions(f, List.of(one));
    assertEquals(f, rig.declared("otherProgram", two));
    rig.fa(true).setExtensions(f, List.of(o), List.of());
    rig.fa(true).eradicateAll(f);
    assertEquals(List.of(), rig.fa(true).associations().stream().filter(a -> List.of(a.familyId(), a.owner()).contains(f)).toList());
  }
  @Test void aReleaseOrEradicateAllKeepsEachAssociationOfAnotherExtensionAndOfAnotherFamilyId(){
    var before= rig.snapshot();
    for (var order : List.of(List.of(familyId, otherFamilyId), List.of(otherFamilyId, familyId))){
      var last= rig.objective(two, "viewer", 2);
      rig.fa(true).setExtensions(order.getFirst(), List.of(rig.objective(one, "editor", 1), rig.objective(two, "editor", 1)), List.of());
      rig.fa(true).setExtensions(order.getLast(), List.of(rig.objective(one, "viewer", 2), last), List.of());
      var kept= ofTwo();
      for (var f : order){
        rig.fa(true).releaseExtensions(f, List.of(one));
        assertEquals(kept, ofTwo());
        assertTrue(rig.associated(order.getLast(), last));
      }
      rig.fa(true).eradicateAll(order.getFirst());
      assertEquals(List.of(order.getLast()+" viewer "+order.getLast()), ofTwo());
      assertTrue(rig.associated(order.getLast(), last));
      rig.fa(true).eradicateAll(order.getLast());
      assertEquals(before, rig.snapshot());
    }
  }
  @EnabledOnOs(MAC) @Test void onMacOsAnExtensionThatABundleDeclaresInUppercaseLeavesWithTheFamilyIdOfThatBundle(){
    for (var eradicate : List.of(true, false)){
      var f= rig.installed("otherprogram", one, two);
      var bundle= rig.apps.get(f);
      var info= bundle.resolve("Contents/Info.plist");
      Util.write(info, Util.of(() -> Files.readString(info)).replace("<string>fassocone</string>", "<string>FASSOCONE</string>"));
      Util.req(List.of("/usr/bin/codesign", "-f", "-s", "-", bundle.toString()));
      assertEquals(List.of(one.name(), two.name()), rig.given(f).stream().map(Kept::extension).toList());
      if (eradicate){ rig.fa(true).eradicateAll(f); }
      else{ rig.fa(true).releaseExtensions(f, List.of(one)); }
      assertFalse(plist(bundle).contains("FASSOCONE"));
      assertEquals(eradicate ? List.of() : List.of(two.name()), rig.given(f).stream().map(Kept::extension).toList());
      Util.rmTree(bundle);
      rig.apps.clear();
      rig.holders.clear();
    }
  }
  @EnabledOnOs(MAC) @Test void onMacOsAFamilyIdThatAssociationsGivesForABundleThatThePersonCanNotChangeIsNotAble(){
    var f= rig.installed("otherprogram", one, two);
    var folder= rig.apps.get(f).resolve("Contents");
    var before= rig.snapshot();
    Rig.withReadOnly(folder, () -> {
      for (var call : List.<Executable>of(() -> rig.fa(true).eradicateAll(f), () -> rig.fa(true).releaseExtensions(f, List.of(one)), () -> rig.fa(true).setExtensions(f, List.of(rig.objective(three, "editor", 1)), List.of()))){
        Err.strCmp("NotAble com.example.otherprogram [[###]"+folder+"[###]] []", assertThrows(IllegalStateException.class, call).getMessage());
      }
    });
    assertEquals(before, rig.snapshot());
  }
  @EnabledOnOs(MAC) @Test void onMacOsAFolderOfTheProgramOfABundleThatThePersonCanNotChangeIsNotAble(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o, rig.objective(two, "editor", 1)), List.of());
    var before= rig.snapshot();
    var folder= macBundle(o).resolve("Contents/MacOS");
    Rig.withReadOnly(folder, () -> assertEquals("NotAble fassoctest ["+folder.resolve("droplet")+"] []", assertThrows(IllegalStateException.class, () -> rig.fa(true).releaseExtensions(familyId, List.of(one))).getMessage()));
    assertEquals(before, rig.snapshot());
  }
  @Test void aCallChangesOnlyTheDeskMetadata(){
    var o= rig.objective(one, "editor", 1);
    var svg= Rig.objective(two, rig.program("viewer"), rig.svg(2));
    if (Rig.isMac()){ rig.installed("otherprogram", three); }
    var desk= Stream.of("home", "config", "etc", "sys").map(rig.root::resolve).toList();
    Supplier<List<String>> files= () -> Util.tree(rig.root).stream().filter(p -> desk.stream().noneMatch(p::startsWith)).map(p -> Files.isDirectory(p) ? p.toString() : p+" "+Util.hash(Util.content(p))+" "+Util.of(() -> Files.getLastModifiedTime(p))).toList();
    var before= files.get();
    for (var call : List.<Runnable>of(() -> rig.fa(true).setExtensions(familyId, List.of(o), List.of(svg)), () -> rig.fa(true).releaseExtensions(familyId, List.of(one)), () -> rig.fa(true).eradicateAll(familyId))){
      call.run();
      assertEquals(before, files.get());
    }
  }
  @DisabledOnOs(WINDOWS) @Test void eachFileOfTheFamilyIdThatThePersonDeletesIsMadeAgain(){
    var before= rig.snapshot();
    var o= rig.objective(two, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var places= Rig.isMac() ? List.of(MacAssociations.own(familyId)) : List.of(rig.root.resolve("home"), rig.root.resolve("config"));
    Supplier<List<Path>> files= () -> places.stream().flatMap(p -> Util.tree(p).stream()).filter(p -> !Files.isDirectory(p)).toList();
    var all= files.get();
    assertTrue(all.size() > 5);
    for (var file : all){
      Util.ofV(() -> Files.delete(file));
      rig.fa(_ -> fail()).setExtensions(familyId, List.of(o), List.of());
      assertTrue(rig.associated(familyId, o), file.toString());
      if (Rig.isMac()){ assertEquals(all, files.get()); }
    }
    if (Rig.isMac()){
      Rig.defaults("delete", Rig.domain(), "LSHandlers");
      rig.fa(_ -> fail()).setExtensions(familyId, List.of(o), List.of());
      assertTrue(rig.associated(familyId, o));
    }
    rig.fa(true).eradicateAll(familyId);
    assertEquals(before, rig.snapshot());
  }
  @EnabledOnOs(MAC) @Test void onMacOsEradicateAllOfAForgedFamilyIdReachesABundleWithThatIdentifier(){
    var bundle= rig.apps.get(rig.installed("otherprogram", two));
    var info= bundle.resolve("Contents/Info.plist");
    Util.write(info, Util.of(() -> Files.readString(info)).replace("<string>com.example.otherprogram</string>", "<string>fassoctest</string>"));
    Util.req(List.of("/usr/bin/codesign", "-f", "-s", "-", bundle.toString()));
    rig.apps.clear();
    rig.apps.put(familyId, bundle);
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    assertEquals(2, rig.given(familyId).size());
    rig.fa(true).eradicateAll(familyId);
    assertEquals(List.of(), rig.given(familyId));
    assertTrue(Files.exists(bundle));
  }
  @Test void releaseExtensionsOfAFamilyIdThatAssociationsGivesKeepsItsOtherAssociations(){
    var f= rig.installed("otherprogram", one, two);
    var kept= rig.given(f).stream().filter(a -> a.extension().equals(two.name())).toList();
    assertEquals(2, rig.given(f).size());
    rig.fa(true).releaseExtensions(f, List.of(one));
    assertEquals(kept, rig.given(f));
  }
  private void notAble(Executable call, String extensions){
    var before= rig.snapshot();
    Err.strCmp("NotAble com.example.otherprogram [[###]otherprogram.app/Contents/Info.plist] ["+extensions+"]", assertThrows(IllegalStateException.class, call).getMessage());
    assertEquals(before, rig.snapshot());
  }
  @Test void twoThreadsOfOneProgramCallOneAfterTheOther() throws InterruptedException{
    var errors= new CopyOnWriteArrayList<Throwable>();
    var objectives= List.of(one, two).stream().map(e -> rig.objective(e, "editor", 1)).toList();
    var threads= objectives.stream().map(o -> new Thread(() -> rig.fa(true).setExtensions(familyId, List.of(o), List.of()))).toList();
    threads.forEach(t -> t.setUncaughtExceptionHandler((_, x) -> errors.add(x)));
    threads.forEach(Thread::start);
    for (var t : threads){ t.join(); }
    assertEquals(List.of(), errors);
    assertEquals(List.of(one.name(), two.name()), rig.stored(familyId).stream().map(Kept::extension).toList());
  }
  @Test void anSvgPictureIsMadeThroughTheLambdasOfTheCaller(){
    var o= Rig.objective(one, rig.program("editor"), rig.svg(0x123456));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(Rig.kept(o), rig.stored(familyId));
  }
  @Test void aMovedExtensionLeavesTheEntryOfItsFormerProgram(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(one, "viewer", 1);
    rig.fa(true).setExtensions(familyId, List.of(o1, rig.objective(two, "editor", 2)), List.of());
    rig.fa(true).setExtensions(familyId, List.of(o2), List.of());
    assertEquals(Rig.kept(o2, rig.objective(two, "editor", 2)), rig.stored(familyId));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(List.of(), rig.stored(familyId));
  }
  @Test void aSetThatMovesAnExtensionAndAddsAnotherToItsFormerProgramHolds(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(two, "editor", 1)), List.of());
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    List.of(o1, o2).forEach(o -> assertTrue(rig.associated(familyId, o)));
  }
  @Test void dataOfTheFamilyIdThatThePersonDeletesIsMadeAgainWithNoQuestion(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(_ -> fail()).setExtensions(familyId, List.of(o), List.of());
    var set= rig.snapshot();
    if (Util.isWindows()){ Rig.reg("delete", Rig.hkcu+"Classes\\fassoctest.fassocone", "/f"); }
    if (Rig.isMac()){ Util.rmTree(macBundle(o)); }
    if (Util.isLinux()){ Util.ofV(() -> Files.delete(rig.entry(familyId, o))); }
    assertEquals(List.of(), Rig.inEffect(familyId));
    rig.fa(_ -> fail()).setExtensions(familyId, List.of(o), List.of());
    assertEquals(List.of(Kept.of(o)), rig.given(familyId));
    assertEquals(List.of(Kept.of(o)), Rig.inEffect(familyId));
    if (Rig.isMac()){ Util.req(List.of("/usr/bin/codesign", "--verify", "--strict", macBundle(o).toString())); return; }
    assertEquals(set, rig.snapshot());
  }
  @Test void aSetAfterAnotherProgramListedItselfForTheExtensionOpensTheExtension(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    if (Util.isWindows()){
      rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\.fassocone\\OpenWithProgids", "otherProgram.fassocone", "")+opens(Rig.hkcu+"Classes\\otherProgram.fassocone", "open", rig.program("viewer")));
    }
    else{ rig.opened(one, "otherprogram"); }
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(Optional.of(o.program().javaPath()), rig.opener(one));
    assertEquals(List.of(Kept.of(o)), Rig.inEffect(familyId));
    if (Util.isWindows()){ assertFalse(Rig.reg("query", Rig.hkcu+"Classes\\.fassocone\\OpenWithProgids").contains("otherProgram")); }
  }
  @Test void aSetAfterThePersonChoseAnotherProgramOpensTheExtensionAgain(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    rig.chosen(one, "otherProgram");
    if (Util.isLinux()){ rig.opened(one, "otherProgram"); }
    assertNotEquals(Optional.of(o.program().javaPath()), rig.opener(one));
    assertEquals(List.of(), Rig.inEffect(familyId));
    rig.fa(true).setExtensions(familyId, List.of(), List.of(o));
    assertEquals(List.of(List.of(o)), rig.asked);
    assertEquals(Optional.of(o.program().javaPath()), rig.opener(one));
    assertEquals(List.of(Kept.of(o)), Rig.inEffect(familyId));
  }
  @EnabledOnOs(WINDOWS) @Test void theFirstOpeningOfAFileOnWindowsAsksNothing() throws Exception{
    var program= rig.root.resolve("programs/opener.exe");
    Util.write(program, Util.content(Path.of(System.getenv("SystemRoot"), "System32", "cmd.exe")));
    rig.fa(true).setExtensions(familyId, List.of(Rig.objective(one, program, rig.picture(1))), List.of());
    var file= rig.root.resolve("a.fassocone");
    Util.write(file, "x");
    assertEquals("", Rig.reg("query", Rig.toasts, "/v", "fassoctest.fassocone_.fassocone"));
    var start= java.time.Instant.now();
    java.awt.Desktop.getDesktop().open(file.toFile());
    var started= Rig.started(program);
    started.forEach(ProcessHandle::destroyForcibly);
    assertEquals(1, started.size());
    assertEquals(List.of(), Rig.openWith(start));
    Err.strCmp("[###]fassoctest.fassocone_.fassocone[###]", Rig.reg("query", Rig.toasts, "/v", "fassoctest.fassocone_.fassocone"));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals("", Rig.reg("query", Rig.toasts, "/v", "fassoctest.fassocone_.fassocone"));
  }
  @EnabledOnOs(WINDOWS) @Test void theOpeningOfAFileOnWindowsStartsAProgramWhosePathIsNotUnicode() throws Exception{
    var program= rig.root.resolve("programs/op\uD800ener.exe");
    Util.write(program, Util.content(Path.of(System.getenv("SystemRoot"), "System32", "cmd.exe")));
    rig.fa(true).setExtensions(familyId, List.of(Rig.objective(one, program, rig.picture(1))), List.of());
    var file= rig.root.resolve("a.fassocone");
    Util.write(file, "x");
    java.awt.Desktop.getDesktop().open(file.toFile());
    var started= Rig.started(program);
    started.forEach(ProcessHandle::destroyForcibly);
    assertEquals(1, started.size());
  }
  @EnabledOnOs(WINDOWS) @Test void aFamilyIdMadeOnlyOfDotsOnWindowsIsNotAble(){
    var dots= new FamilyId("...");
    var before= rig.snapshot();
    assertEquals("NotAble ... [] [fassocone]", assertThrows(IllegalStateException.class, () -> rig.fa(true).setExtensions(dots, List.of(rig.objective(one, "editor", 1)), List.of())).getMessage());
    assertEquals(before, rig.snapshot());
  }
  @EnabledOnOs(WINDOWS) @Test void theFirstOpeningAfterAnotherFamilyIdSetTheExtensionOnWindowsAsksNothing() throws Exception{
    var program= rig.root.resolve("programs/opener.exe");
    Util.write(program, Util.content(Path.of(System.getenv("SystemRoot"), "System32", "cmd.exe")));
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    rig.importReg(Rig.regKey(Rig.fileExts+".fassocone\\OpenWithProgids", "otherProgram.fassocone", "")+Rig.regKey(Rig.hkcu+"Classes\\otherProgram.fassocone\\shell\\open\\command", "", "\""+rig.program("editor")+"\" \"%1\""));
    rig.fa(true).setExtensions(otherFamilyId, List.of(), List.of(Rig.objective(one, program, rig.picture(2))));
    var file= rig.root.resolve("a.fassocone");
    Util.write(file, "x");
    var start= java.time.Instant.now();
    java.awt.Desktop.getDesktop().open(file.toFile());
    var started= Rig.started(program);
    started.forEach(ProcessHandle::destroyForcibly);
    assertEquals(1, started.size());
    assertEquals(List.of(), Rig.openWith(start));
  }
  private static final String shared= Rig.hkcu+"Classes\\otherProgram.doc";
  private static final String isHidden= "[###]NoOpenWith[###]";
  private void machineLists(Extension... es){
    rig.importReg(Rig.regKey(Rig.machine+"otherProgram.doc\\shell\\open\\command", "", "x")+Util.join(Stream.of(es).map(e -> Rig.regKey(Rig.machine+"."+e.name()+"\\OpenWithProgids", "otherProgram.doc", "")), "", ""));
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsAProgIdOfTheWholeMachineIsHiddenWhileAnExtensionNeedsIt(){
    machineLists(one, two, three);
    rig.importReg(Rig.regKey(Rig.machine+".fassocone\\OpenWithProgids", "goneProgram.doc", "")+Rig.regKey(Rig.hkcu+"Classes\\.fassocthree", "", ""));
    var before= rig.snapshot();
    var o= rig.objective(one, "editor", 1);
    for (var eradicate : List.of(true, false)){
      rig.fa(true).setExtensions(familyId, List.of(o), List.of());
      assertEquals(List.of(Kept.of(o)), Rig.inEffect(familyId));
      Err.strCmp(isHidden, Rig.reg("query", shared));
      rig.fa(true).setExtensions(otherFamilyId, List.of(rig.objective(two, "viewer", 2)), List.of());
      if (eradicate){ rig.fa(true).eradicateAll(familyId); }
      else{ rig.fa(true).releaseExtensions(familyId, List.of(one)); }
      Err.strCmp(isHidden, Rig.reg("query", shared));
      rig.fa(true).eradicateAll(otherFamilyId);
      assertEquals("", Rig.reg("query", shared));
      assertEquals(before, rig.snapshot());
    }
    assertEquals("", Rig.reg("query", Rig.hkcu+"Classes\\goneProgram.doc"));
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsAProgIdThatAnInstalledPackageDeclaresIsHiddenWhileAnExtensionNeedsIt(){
    rig.importReg(Rig.regKey(Rig.machine+"otherProgram.doc\\shell\\open\\command", "", "x")+Rig.regKey(Rig.machine+WindowsAssociations.packages+".fassocone\\otherProgram.doc", "package", "")+Rig.regKey(Rig.machine+WindowsAssociations.packages+".fassoctwo\\otherProgram.doc", "package", "")+Rig.regKey(Rig.hkcu+"Classes\\.fassoctwo", "", "otherProgram.fassoctwo")+Rig.regKey(Rig.hkcu+"Classes\\otherProgram.fassoctwo\\shell\\open\\command", "", "x"));
    var before= rig.snapshot();
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(List.of(Kept.of(o)), Rig.inEffect(familyId));
    Err.strCmp(isHidden, Rig.reg("query", shared));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals("", Rig.reg("query", shared));
    assertEquals(before, rig.snapshot());
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsAnIconFileThatCanNotBeWrittenChangesNothing() throws IOException{
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(two, "editor", 1)), List.of());
    var icon= Util.entries(Rig.windowsIcons(familyId)).stream().filter(p -> p.toString().endsWith(".ico")).findFirst().orElseThrow();
    Files.write(icon, new byte[]{1});
    rig.importReg(Rig.regKey(Rig.fileExts+".fassocone\\UserChoice", "ProgId", "otherProgram.doc")+Rig.regKey(Rig.fileExts+".fassocone\\UserChoice", "Hash", "x"));
    var before= rig.snapshot();
    try (var _= FileChannel.open(icon, StandardOpenOption.READ, ExtendedOpenOption.NOSHARE_WRITE)){
      assertThrows(UncheckedIOException.class, () -> rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of()));
    }
    assertEquals(before, rig.snapshot());
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsAReleaseKeepsAProgIdHiddenForTheFamilyIdThatTookTheExtension(){
    machineLists(one);
    rig.importReg(Rig.regKey(shared, "FriendlyTypeName", "kept"));
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    var o= rig.objective(one, "viewer", 2);
    rig.fa(true).setExtensions(otherFamilyId, List.of(o), List.of());
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    Err.strCmp(isHidden, Rig.reg("query", shared));
    assertEquals(List.of(Kept.of(o)), Rig.inEffect(otherFamilyId));
    rig.fa(true).releaseExtensions(otherFamilyId, List.of(one));
    Err.strCmp("[###]otherProgram.doc[###]FriendlyTypeName[###]kept[###]", Rig.reg("query", shared));
    assertFalse(Rig.reg("query", shared).contains("NoOpenWith"));
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsAProgIdThatTheWholeMachineListsAfterTheSetIsHiddenByTheNextSet(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    machineLists(one);
    assertEquals(List.of(), Rig.inEffect(familyId));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(List.of(Kept.of(o)), Rig.inEffect(familyId));
    Err.strCmp(isHidden, Rig.reg("query", shared));
    Rig.reg("delete", shared, "/f");
    assertEquals(List.of(), Rig.inEffect(familyId));
    rig.importReg(Rig.regKey(Rig.fileExts+".fassocone\\UserChoice", "ProgId", "fassoctest.fassocone")+Rig.regKey(Rig.fileExts+".fassocone\\UserChoice", "Hash", "x"));
    assertEquals(List.of(Kept.of(o)), Rig.inEffect(familyId));
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsAProgIdHiddenForAnExtensionThatASetReleasesIsShownAgain(){
    bothName("fassoctest.fassocone");
    machineLists(two);
    rig.importReg(Rig.regKey(shared, "NoOpenWith", ""));
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    assertEquals("", Rig.reg("query", shared));
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsTheFamilyIdOfAProgIdIsTheTextBeforeItsFirstDot(){
    var command= "\""+rig.program("editor")+"\" \"%1\"";
    var mine= List.of("fassoctest", "FassocTest.Document.12", "FASSOCTEST.x.y");
    rig.importReg(Util.join(Stream.concat(mine.stream(), Stream.of("fassoctestx.y")).map(k -> Rig.regKey(Rig.hkcu+"Classes\\"+k+"\\shell\\open\\command", "", command)), "", "")+Rig.regKey(Rig.hkcu+"Classes\\.fassocone", "", "FassocTest.Document.12"));
    assertEquals(List.of("fassoctest fassocone fassoctest"), owners());
    rig.fa(true).eradicateAll(familyId);
    mine.forEach(k -> assertEquals("", Rig.reg("query", Rig.hkcu+"Classes\\"+k)));
    assertEquals("", Rig.reg("query", Rig.hkcu+"Classes\\.fassocone"));
    Err.strCmp("[###]fassoctestx.y[###]", Rig.reg("query", Rig.hkcu+"Classes\\fassoctestx.y"));
    Rig.reg("delete", Rig.hkcu+"Classes\\fassoctestx.y", "/f");
  }
  @EnabledOnOs(WINDOWS) @Test void aProtectedChoiceOnWindowsIsNotAble(){
    rig.chosen(one, "otherProgram");
    var before= rig.snapshot();
    Rig.withDeniedDelete(Rig.fileExts+".fassocone\\UserChoice", () -> assertEquals("NotAble fassoctest [] [fassocone]", refused(rig.fa(true), List.of(), List.of(rig.objective(one, "editor", 1)))));
    assertEquals(List.of(), rig.asked);
    assertEquals(before, rig.snapshot());
  }
  @Test void aReleaseTheDeskDoesNotAllowEndsWithNotAbleAndChangesNothing(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    if (Util.isWindows()){
      var before= rig.snapshot();
      Rig.withDeniedDelete(Rig.hkcu+"Classes\\fassoctest.fassocone", () -> assertEquals("NotAble fassoctest [] [fassocone]", assertThrows(IllegalStateException.class, () -> rig.fa(true).releaseExtensions(familyId, List.of(one))).getMessage()));
      assertEquals(before, rig.snapshot());
      assertEquals(Rig.kept(o), rig.stored(familyId));
      return;
    }
    var locked= Rig.isMac() ? MacAssociations.own(familyId) : rig.root.resolve("etc/mimeapps.list");
    if (Util.isLinux()){ Util.write(locked, "[Added Associations]\ntext/x-fassocone="+rig.entry(familyId, o).getFileName()+";\n"); }
    var before= rig.snapshot();
    assertTrue(locked.toFile().setWritable(false));
    try{
      assertFalse(Files.isWritable(locked));
      var e= assertThrows(IllegalStateException.class, () -> rig.fa(true).releaseExtensions(familyId, List.of(one)));
      Err.strCmp("NotAble fassoctest [[###]"+locked+"[###]] []", e.getMessage());
    }
    finally{ locked.toFile().setWritable(true); }
    assertEquals(before, rig.snapshot());
    assertEquals(Rig.kept(o), rig.stored(familyId));
  }
  private void notAbleWhile(java.util.function.BiConsumer<Path,Runnable> protection, List<Path> places, List<Runnable> calls){
    var wrong= new java.util.ArrayList<String>();
    for (var place : places){
      for (var call : calls){
        rig.fa(true).eradicateAll(familyId);
        rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
        var before= rig.snapshot();
        protection.accept(place, () -> {
          try{ call.run(); wrong.add(rig.root.relativize(place)+" done"); }
          catch (Throwable t){ if (!t.toString().contains("NotAble fassoctest")){ wrong.add(rig.root.relativize(place)+" "+t.getClass().getSimpleName()); } }
        });
        if (!before.equals(rig.snapshot())){ wrong.add(rig.root.relativize(place)+" changed"); }
      }
    }
    assertEquals(List.of(), wrong);
  }
  private Runnable setAgain(){ return () -> rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "viewer", 2)), List.of()); }
  @DisabledOnOs(WINDOWS) @Test void onMacOsOrLinuxDataOfTheFamilyIdThatThePersonCanNotReadIsNotAble(){
    var mac= List.of(macBundle(rig.objective(one, "editor", 1)).getParent(), Rig.choicesFile());
    var linux= Stream.of("home/icons/hicolor/16x16/mimetypes", "home/mime/packages", "config/mimeapps.list").map(rig.root::resolve).toList();
    notAbleWhile(Rig::withClosed, Rig.isMac() ? mac : linux, releases());
  }
  @EnabledOnOs(MAC) @Test void onMacOsSettingsThatThePersonCanNotChangeAreNotAble(){
    notAbleWhile(Rig::withReadOnly, List.of(Rig.choicesFile().getParent()), Util.push(releases(), List.of(setAgain())));
  }
  @EnabledOnOs(MAC) @Test void onMacOsAFolderOfTheFamilyIdThatThePersonCanNotReadIsNotAbleForASet(){
    var slot= macBundle(rig.objective(one, "editor", 1)).getParent();
    notAbleWhile(Rig::withUnreadable, List.of(slot, slot.getParent()), List.of(setAgain()));
  }
  @EnabledOnOs(MAC) @Test void onMacOsAReleaseThatCanNotDeleteTheFolderOfTheFamilyIdIsNotAble(){
    notAbleWhile(Rig::withReadOnly, List.of(MacAssociations.own(familyId).getParent()), releases());
  }
  @EnabledOnOs(MAC) @Test void onMacOsAFileOfTheSignatureOfABundleThatThePersonCanNotChangeIsNotAble(){
    var f= rig.installed("otherprogram", one, two);
    var signature= rig.apps.get(f).resolve("Contents/_CodeSignature/CodeDirectory");
    var before= rig.snapshot();
    Rig.withReadOnly(signature, () -> Err.strCmp("[###]NotAble com.example.otherprogram [[###]"+signature+"[###]] []", assertThrows(Throwable.class, () -> rig.fa(true).releaseExtensions(f, List.of(one))).toString()));
    assertEquals(before, rig.snapshot());
  }
  @EnabledOnOs(MAC) @Test void onMacOsABundleOfAFamilyIdThatAssociationsGivesIsNotAbleWhileThePersonCanNotReadIt(){
    var f= rig.installed("otherprogram", one, two);
    var bundle= rig.apps.get(f);
    var before= rig.snapshot();
    MacAssociations.apps = i -> i.equals(f) ? List.of(bundle) : List.of();
    for (var place : List.of(bundle, bundle.resolve("Contents"), bundle.resolve("Contents/Info.plist"))){
      Rig.withUnreadable(place, () -> {
        for (var call : List.<Executable>of(() -> rig.fa(true).releaseExtensions(f, List.of(one)), () -> rig.fa(true).eradicateAll(f))){
          Err.strCmp("NotAble com.example.otherprogram [###]", assertThrows(IllegalStateException.class, call, place.toString()).getMessage());
        }
      });
      assertEquals(before, rig.snapshot());
    }
  }
  private Path readOnlyPlace(){
    if (Util.isWindows()){
      var p= Rig.windowsIcons(otherFamilyId).resolve("0000000000000000.ico");
      Util.write(p, "x");
      return p;
    }
    var p= Rig.isMac() ? MacAssociations.own(familyId) : rig.root.resolve("home/applications");
    Util.ofV(() -> Files.createDirectories(p));
    return p;
  }
  @DisabledOnOs(WINDOWS) @Test void onMacOsOrLinuxAFolderThatIsALinkToAFolderThatIsNotThereIsNotAble(){
    var folder= rig.root.resolve(Rig.isMac() ? "home/Library/Application Support" : "home/icons");
    Util.ofV(() -> Files.deleteIfExists(folder));
    Util.ofV(() -> Files.createSymbolicLink(folder, tmp.resolve("missing")));
    var before= rig.snapshot();
    assertEquals("NotAble fassoctest", refused(rig.fa(true), List.of(), List.of(rig.objective(one, "editor", 1))).split(" \\[")[0]);
    assertEquals(List.of(), rig.asked);
    assertEquals(before, rig.snapshot());
  }
  @Test void aCallFromAnInterruptedThreadDoesTheSame(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 1);
    var before= rig.snapshot();
    Thread.currentThread().interrupt();
    try{
      rig.fa(true).setExtensions(familyId, List.of(o1), List.of());
      rig.fa(true).setExtensions(familyId, List.of(o2), List.of());
      assertEquals(Rig.kept(o1, o2), rig.stored(familyId));
      rig.fa(true).releaseExtensions(familyId, List.of(one));
      assertEquals(Rig.kept(o2), rig.stored(familyId));
      rig.fa(true).eradicateAll(familyId);
    }
    finally{ assertTrue(Thread.interrupted()); }
    assertEquals(before, rig.snapshot());
  }
  @Test void eachCallWaitsForTheCallOfAnotherThread() throws Exception{
    var held= new java.util.concurrent.CountDownLatch(1);
    var release= new java.util.concurrent.CountDownLatch(1);
    var holder= new Thread(() -> rig.fa(true).locked(() -> { held.countDown(); try{ return release.await(30, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException e){ throw new Error(e); } }));
    holder.start();
    assertTrue(held.await(30, java.util.concurrent.TimeUnit.SECONDS));
    var fa= rig.fa(true);
    var o= rig.objective(one, "editor", 1);
    var calls= Stream.<Runnable>of(() -> fa.setExtensions(familyId, List.of(o), List.of()), () -> fa.releaseExtensions(familyId, List.of(one)), () -> fa.eradicateAll(familyId), fa::associations, fa::knownExtensions).map(Thread::new).toList();
    calls.forEach(Thread::start);
    LockTest.until(() -> calls.stream().allMatch(c -> c.getState() == Thread.State.BLOCKED));
    release.countDown();
    for (var c : calls){ c.join(); }
    holder.join();
  }
  @Test void aCallEndsWhileEachThreadOfTheCommonPoolWaitsForThatCall() throws Exception{
    var o= rig.objective(one, "editor", 1);
    var pool= ForkJoinPool.commonPool();
    var size= pool.getParallelism();
    var waiting= new CopyOnWriteArrayList<Thread>();
    var fa= rig.fa(_ -> {
      for (var i= 0; i < size; i += 1){ pool.execute(() -> { waiting.add(Thread.currentThread()); rig.fa(true).associations(); }); }
      LockTest.until(() -> waiting.size() == size && waiting.stream().allMatch(t -> t.getState() == Thread.State.BLOCKED));
      return true;
    });
    var call= new Thread(() -> fa.setExtensions(familyId, List.of(), List.of(o)));
    call.start();
    var ended= call.join(Duration.ofSeconds(60));
    pool.setParallelism(size + 1);
    call.join();
    pool.setParallelism(size);
    assertTrue(ended);
    assertTrue(rig.associated(familyId, o));
  }
  @Test void aCallNeverRunsInsideAnotherCallOfTheSameThread(){
    var o= rig.objective(one, "editor", 1);
    var free= new AtomicBoolean();
    for (var i= 1; i < ForkJoinPool.getCommonPoolParallelism(); i += 1){ CompletableFuture.runAsync(() -> LockTest.until(free::get)); }
    var other= CompletableFuture.supplyAsync(() -> {
      var thread= Thread.currentThread();
      var during= new AtomicBoolean(true);
      var res= CompletableFuture.supplyAsync(() -> { rig.fa(true).associations(); return during.get() && Thread.currentThread() == thread; });
      rig.fa(true).setExtensions(familyId, List.of(o), List.of());
      during.set(false);
      return res;
    }).join();
    free.set(true);
    assertFalse(other.join());
  }
  @Test void settingWhatHoldsEndsWithDoneAlsoWhereTheDeskCanNotBeWritten(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var refreshes= refreshes();
    var place= Util.isWindows() ? Util.entries(Rig.windowsIcons(familyId)).getFirst() : readOnlyPlace();
    Rig.withReadOnly(place, () -> rig.fa(true).setExtensions(familyId, List.of(o), List.of()));
    assertEquals(refreshes, refreshes());
  }
  private void released(){
    rig.fa(true).releaseExtensions(familyId, List.of(one, three));
    rig.fa(true).eradicateAll(familyId);
  }
  @DisabledOnOs(LINUX) @Test void onWindowsOrMacOsEradicateAllRemovesAnEmptyFolderOfTheFamilyId(){
    var before= rig.snapshot();
    var folder= Util.isWindows() ? Rig.windowsIcons(familyId) : MacAssociations.own(familyId);
    Util.ofV(() -> Files.createDirectories(folder));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertTrue(Files.exists(folder));
    assertEquals(0, refreshes());
    rig.fa(true).eradicateAll(familyId);
    assertEquals(before, rig.snapshot());
    assertEquals(1, refreshes());
  }
  private static Set<String> names(Path folder){ return Util.entries(folder).stream().map(p -> p.getFileName().toString()).collect(Collectors.toSet()); }
  private String icns(Objective o){ return Util.hash(rig.madeIcon(o).getFirst())+".icns"; }
  private void bundleHolds(Objective icon, Objective... icons){
    var bundle= macBundle(icon);
    assertEquals(Set.copyOf(Util.push(Stream.of(icons).map(this::icns).toList(), List.of("Scripts", "droplet.rsrc", "start"))), names(bundle.resolve("Contents/Resources")));
    Err.strCmp("[###]<key>CFBundleIconFile</key><string>"+icns(icon)+"</string>[###]<key>LSUIElement</key><true/>[###]", plist(bundle).replaceAll("\\s", ""));
    Util.req(List.of("/usr/bin/codesign", "--verify", "--strict", bundle.toString()));
  }
  @EnabledOnOs(MAC) @Test void onMacOsEachProgramHasOneBundleWithItsNameAndTheIconOfEachExtension(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 2);
    var o3= rig.objective(three, "viewer", 1);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2, o3), List.of());
    assertEquals(rig.root.resolve("home/Library/Application Support/BundlesFor_666173736F6374657374.noindex"), MacAssociations.own(familyId));
    assertEquals(Set.of(macBundle(o1).getParent(), macBundle(o3).getParent()), Set.copyOf(Util.entries(MacAssociations.own(familyId))));
    assertEquals(Set.of("editor.app"), names(macBundle(o1).getParent()));
    assertEquals(Set.of("viewer.app"), names(macBundle(o3).getParent()));
    for (var o : List.of(o1, o3)){ assertEquals(Set.of("Info.plist", "MacOS", "Resources", "_CodeSignature"), names(macBundle(o).resolve("Contents"))); }
    bundleHolds(o1, o1, o2);
    bundleHolds(o3, o3);
    assertEquals(Rig.sorted(Rig.kept(o1, o2, o3)), Rig.sorted(rig.stored(familyId)));
    assertEquals(Rig.sorted(Rig.kept(o1, o2, o3)), Rig.sorted(Rig.inEffect(familyId)));
  }
  @EnabledOnOs(MAC) @Test void onMacOsABundleHoldsOnlyTheIconsInUseAndKeepsItsOwnIconWhileThatIconIsInUse(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 2);
    var o3= rig.objective(three, "editor", 3);
    rig.fa(true).setExtensions(familyId, List.of(o1), List.of());
    bundleHolds(o1, o1);
    rig.fa(true).setExtensions(familyId, List.of(o2), List.of());
    bundleHolds(o1, o1, o2);
    rig.fa(true).setExtensions(familyId, List.of(o3), List.of());
    bundleHolds(o1, o1, o2, o3);
    assertEquals(Rig.sorted(Rig.kept(o1, o2, o3)), Rig.sorted(Rig.inEffect(familyId)));
    rig.fa(true).releaseExtensions(familyId, List.of(three));
    bundleHolds(o1, o1, o2);
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 2)), List.of());
    bundleHolds(o2, o2);
    assertEquals(Rig.sorted(Rig.kept(rig.objective(one, "editor", 2), o2)), Rig.sorted(Rig.inEffect(familyId)));
  }
  private static List<String> waited(Supplier<List<String>> found, int size) throws InterruptedException{
    for (var i= 0; i < 600 && found.get().size() != size; i += 1){ Thread.sleep(100); }
    var res= found.get();
    assertEquals(size, res.size());
    return res;
  }
  @EnabledOnOs(MAC) @Test void onMacOsTheOpeningOfAFileChangesNothingInItsBundle() throws InterruptedException{
    var log= rig.root.resolve("opened.log");
    var os= Rig.extensions.stream().map(e -> Rig.objective(e, rig.root.resolve("programs/lasting_"+e.name()), rig.picture(1))).toList();
    os.forEach(o -> {
      Util.write(o.program().javaPath(), "#!/bin/sh\necho $(/bin/ps -o pgid= -p $$) \"$1\" >> '"+log+"'\nexec /bin/sleep 3\n");
      assertTrue(o.program().javaPath().toFile().setExecutable(true));
    });
    rig.fa(true).setExtensions(familyId, os, List.of());
    var before= rig.snapshot();
    var refreshes= refreshes();
    var clicked= os.stream().map(o -> rig.root.resolve("clicked."+o.extension().name())).toList();
    clicked.forEach(f -> Util.write(f, "x"));
    try{
      for (var o : os){ Util.req(List.of("/usr/bin/open", "-a", macBundle(o).toString(), clicked.get(os.indexOf(o)).toString())); }
      var started= waited(() -> Util.lines(log), os.size()).stream().map(l -> l.split(" ", 2)).toList();
      assertEquals(Set.copyOf(clicked.stream().map(Path::toString).toList()), started.stream().map(l -> l[1]).collect(Collectors.toSet()));
      var groups= started.stream().map(l -> l[0]).collect(Collectors.toSet());
      waited(() -> new String(Util.req(List.of("/bin/ps", "-axo", "pgid=")), StandardCharsets.UTF_8).lines().map(String::strip).filter(groups::contains).toList(), 0);
    }
    finally{ os.forEach(o -> Util.req(List.of(MacAssociations.lsregister, "-u", macBundle(o).toString()))); }
    assertEquals(before, rig.snapshot());
    rig.fa(_ -> fail()).setExtensions(familyId, List.of(), os);
    assertEquals(before, rig.snapshot());
    assertEquals(refreshes, refreshes());
  }
  @EnabledOnOs(MAC) @Test void onMacOsAProgramWhoseNameCanNotNameAFolderGetsABundleNamedWith16HexDigits(){
    var o= Rig.objective(one, rig.root.resolve("programs").resolve("p".repeat(254)), rig.picture(1));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(List.of(Kept.of(o)), rig.given(familyId));
    var bundles= Util.entries(MacAssociations.own(familyId)).stream().flatMap(k -> Util.entries(k).stream()).map(p -> p.getFileName().toString()).toList();
    assertEquals(1, bundles.size());
    assertTrue(bundles.getFirst().matches("[0-9a-f]{16}[.]app"));
    assertTrue(rig.associated(familyId, o));
  }
  @Test void releasingWhatIsNotThereChangesNothingAndRefreshesNothing(){
    var place= Rig.isMac() ? Util.of(() -> Files.createDirectories(MacAssociations.own(otherFamilyId))) : readOnlyPlace();
    var before= rig.snapshot();
    Rig.withReadOnly(place, this::released);
    assertEquals(before, rig.snapshot());
    assertEquals(0, refreshes());
  }
  @Test void aReleaseOfExtensionsWithNoAssociationOfTheProgramsChangesNothingAndRefreshesNothing(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    var place= Util.isWindows() ? Util.entries(Rig.windowsIcons(familyId)).getFirst() : readOnlyPlace();
    var before= rig.snapshot();
    var refreshes= refreshes();
    Rig.withReadOnly(place, () -> rig.fa(true).releaseExtensions(familyId, List.of(two, three)));
    assertEquals(before, rig.snapshot());
    assertEquals(refreshes, refreshes());
  }
  @Test void aDeletedPictureThenEradicateAllRemovesTheAssociation(){
    var before= rig.snapshot();
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Util.ofV(() -> Files.delete(o.picture().javaPath()));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(List.of(), rig.stored(familyId));
    assertNotEquals(Optional.of(o.program().javaPath()), rig.opener(one));
    assertEquals(before, rig.snapshot());
  }
  @Test void aReplacedPictureThenReleaseExtensionsRemovesTheAssociation(){
    var o= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 2);
    rig.fa(true).setExtensions(familyId, List.of(o, o2), List.of());
    Util.write(o.picture().javaPath(), Rig.png(3, 64));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(Rig.kept(o2), rig.stored(familyId));
    assertNotEquals(Optional.of(o.program().javaPath()), rig.opener(one));
  }
  @Test void dataOfTheFamilyIdInAPlaceThatOnlyAnAdministratorCanChangeIsNotAbleWithoutTheRights(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    assertEquals(List.of(Kept.of(o1), Kept.of(o2)), rig.given(familyId));
    if (Rig.isMac()){
      var sealed= macBundle(o1).getParent();
      var before= rig.snapshot();
      Rig.withReadOnly(sealed, () -> {
        assertEquals("NotAble fassoctest ["+sealed+"] []", assertThrows(IllegalStateException.class, () -> rig.fa(true).eradicateAll(familyId)).getMessage());
        assertEquals("NotAble fassoctest ["+sealed+"] []", assertThrows(IllegalStateException.class, () -> rig.fa(true).releaseExtensions(familyId, List.of(one))).getMessage());
        assertEquals(before, rig.snapshot());
        rig.fa(true).releaseExtensions(familyId, List.of(two));
        assertEquals(Rig.kept(o1), rig.stored(familyId));
      });
      return;
    }
    if (Util.isWindows()){
      var place= Rig.machine+"fassoctest.fassocone";
      rig.importReg(Rig.regKey(place+"\\shell\\open\\command", "", "\""+o1.program().javaPath()+"\" \"%1\""));
      var before= rig.snapshot();
      Rig.withDeniedDelete(place, () -> {
        assertEquals("NotAble fassoctest [] [fassocone]", assertThrows(IllegalStateException.class, () -> rig.fa(true).eradicateAll(familyId)).getMessage());
        assertEquals("NotAble fassoctest [] [fassocone]", assertThrows(IllegalStateException.class, () -> rig.fa(true).releaseExtensions(familyId, List.of(one))).getMessage());
        assertEquals(before, rig.snapshot());
        rig.fa(true).releaseExtensions(familyId, List.of(two));
        assertEquals(Rig.kept(o1), rig.stored(familyId));
      });
      rig.fa(true).releaseExtensions(familyId, List.of(one));
      assertEquals("", Rig.reg("query", place));
      assertEquals(List.of(), rig.stored(familyId));
      return;
    }
    var system= rig.root.resolve("sys/mime/packages/fassoctest.xml");
    Util.write(system, Util.of(() -> Files.readString(rig.root.resolve("home/mime/packages/fassoctest.xml"))).replaceAll("  <mime-type type=\"application/x-fassoctest.fassoctwo\".*\n", ""));
    var before= rig.snapshot();
    Rig.withReadOnly(system, () -> {
      assertEquals("NotAble fassoctest ["+system+"] []", assertThrows(IllegalStateException.class, () -> rig.fa(true).eradicateAll(familyId)).getMessage());
      assertEquals("NotAble fassoctest ["+system+"] []", assertThrows(IllegalStateException.class, () -> rig.fa(true).releaseExtensions(familyId, List.of(one))).getMessage());
    });
    assertEquals(before, rig.snapshot());
    rig.fa(true).releaseExtensions(familyId, List.of(two));
    assertEquals(Rig.kept(o1), rig.stored(familyId));
    Util.ofV(() -> Files.delete(system));
  }
  @Test void aDeskThatChangesWhileThePersonIsAskedEndsWithNotAbleAndChangesNothing(){
    if (Util.isWindows()){
      rig.chosen(one, "otherProgram");
      var choice= Rig.fileExts+".fassocone\\UserChoice";
      var before= rig.snapshot();
      try{ assertEquals("NotAble fassoctest [] [fassocone]", refused(rig.fa(_ -> Rig.deniedDelete(choice)), List.of(), List.of(rig.objective(one, "editor", 1)))); }
      finally{ Rig.allowedDelete(choice); }
      assertEquals(before, rig.snapshot());
      return;
    }
    var place= readOnlyPlace();
    var o= rig.objective(one, "editor", 1);
    var before= rig.snapshot();
    try{
      var e= assertThrows(IllegalStateException.class, () -> rig.fa(_ -> place.toFile().setWritable(false)).setExtensions(familyId, List.of(), List.of(o)));
      Err.strCmp("NotAble fassoctest [[###]"+place+"[###]] []", e.getMessage());
    }
    finally{ place.toFile().setWritable(true); }
    assertEquals(before, rig.snapshot());
  }
  @Test void anotherCallWaitsWhileThePersonIsAsked() throws InterruptedException{
    var o= rig.objective(one, "editor", 1);
    var other= new Thread(() -> rig.fa(true).eradicateAll(otherFamilyId));
    rig.fa(_ -> waiting(other)).setExtensions(familyId, List.of(), List.of(o));
    other.join();
    assertEquals(Rig.kept(o), rig.stored(familyId));
  }
  private static boolean waiting(Thread t){
    t.start();
    try{ t.join(500); }
    catch (InterruptedException e){ throw new AssertionError(e); }
    assertEquals(Thread.State.BLOCKED, t.getState());
    return true;
  }
  @Test void aFileUnderTheFamilyIdWrittenByAnotherProgramLeavesWithEradicateAll(){
    var o= rig.objective(one, "editor", 1);
    if (Util.isLinux()){ Util.ofV(() -> Files.createDirectories(rig.root.resolve("home/mime/packages"))); }
    var before= rig.snapshot();
    if (Util.isWindows()){ rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\fassoctest.fassocone", "", "foreign")); }
    if (Rig.isMac()){ Util.write(macBundle(o).resolve("Contents/Info.plist"), "foreign"); }
    if (Util.isLinux()){ Util.write(rig.root.resolve("home/mime/packages/fassoctest.xml"), "<mime-info><mime-type type=\"text/x-foreign\"/></mime-info>\n"); }
    rig.fa(true).eradicateAll(familyId);
    assertEquals(before, rig.snapshot());
    if (Util.isWindows()){ rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\fassoctest.fassocone", "", "foreign")); }
    if (Rig.isMac()){ Util.write(macBundle(o).resolve("Contents/Info.plist"), "foreign"); }
    if (Util.isLinux()){ Util.write(rig.root.resolve("home/mime/packages/fassoctest.xml"), "<mime-info><mime-type type=\"text/x-foreign\"/></mime-info>\n"); }
    rig.fa(true).setExtensions(familyId, List.of(), List.of(o));
    assertEquals(Rig.kept(o), rig.stored(familyId));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(before, rig.snapshot());
  }
  @Test void eachChangeRefreshesTheDesk(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(two, "viewer", 2)), List.of());
    rig.fa(true).eradicateAll(familyId);
    if (Util.isWindows()){ assertEquals(List.of("SHChangeNotify", "SHChangeNotify", "SHChangeNotify", "SHChangeNotify"), rig.refreshed); return; }
    if (Rig.isMac()){ assertEquals(List.of("Finder", "Finder", "Finder", "Finder"), rig.refreshed); return; }
    var script= List.of("setsid", "sh", "-c", LinuxAssociations.refreshScript, "sh");
    var deleted= List.of("", rig.entry(familyId, rig.objective(one, "editor", 1)).getFileName().toString(), "", rig.entry(familyId, rig.objective(two, "viewer", 2)).getFileName().toString());
    assertEquals(deleted.stream().map(d -> Util.push(script, List.of(d))).toList(), rig.started);
  }
  @Test void aPictureOrAProgramThatChangesWhileThePersonIsAskedIsNotCheckedAgain(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(_ -> deleted(o.picture().javaPath())).setExtensions(familyId, List.of(), List.of(o));
    assertEquals(Rig.kept(o), rig.stored(familyId));
    rig.fa(true).eradicateAll(familyId);
    var o2= rig.objective(one, "editor", 2);
    rig.fa(_ -> deleted(o2.program().javaPath())).setExtensions(familyId, List.of(), List.of(o2));
    assertEquals(Rig.kept(o2), rig.stored(familyId));
    rig.fa(true).eradicateAll(familyId);
  }
  private static boolean deleted(Path file){
    Util.ofV(() -> Files.delete(file));
    return true;
  }
  @Test void whatOtherCallsSetWhileThePersonIsAskedStaysAndTheAskedSetWins(){
    var o= rig.objective(one, "editor", 1);
    var meanwhile= rig.objective(three, "editor", 1);
    var same= rig.objective(one, "viewer", 2);
    var other= rig.objective(two, "viewer", 2);
    rig.fa(_ -> {
      rig.fa(true).setExtensions(otherFamilyId, List.of(same, other), List.of());
      rig.fa(true).setExtensions(familyId, List.of(meanwhile), List.of());
      return true;
    }).setExtensions(familyId, List.of(), List.of(o));
    List.of(o, meanwhile).forEach(x -> assertTrue(rig.associated(familyId, x)));
    assertTrue(rig.associated(otherFamilyId, other));
    assertEquals(Util.isWindows() ? Rig.kept(other) : Rig.kept(same, other), rig.given(otherFamilyId));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertTrue(rig.associated(familyId, meanwhile));
    if (Util.isWindows()){ assertEquals(Optional.empty(), rig.opener(one)); return; }
    assertTrue(rig.associated(otherFamilyId, same));
  }
  @Test void afterThePermissionTheChangeIsCommittedAndRefreshedAlsoWhenAnotherCallSetItMeanwhile(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(_ -> set(o)).setExtensions(familyId, List.of(), List.of(o));
    assertEquals(2, refreshes());
    assertEquals(Rig.kept(o), rig.stored(familyId));
  }
  private boolean set(Objective o){
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    return true;
  }
  @Test void aSecondFamilyIdThatSetsTheSameObjectiveKeepsItForBothFamilyIds(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(otherFamilyId, List.of(o), List.of());
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    if (Util.isWindows()){ assertEquals(List.of(), rig.stored(otherFamilyId)); assertEquals(Rig.kept(o), rig.stored(familyId)); return; }
    assertEquals(Rig.kept(o), rig.stored(otherFamilyId));
    assertEquals(Rig.kept(o), rig.stored(familyId));
    assertEquals(List.of(Kept.of(o)), rig.given(otherFamilyId));
    assertEquals(List.of(Kept.of(o)), rig.given(familyId));
    var before= rig.snapshot();
    var refreshes= refreshes();
    rig.fa(true).setExtensions(otherFamilyId, List.of(o), List.of());
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(before, rig.snapshot());
    assertEquals(refreshes, refreshes());
  }
  @EnabledOnOs(WINDOWS) @Test void anExtensionInUppercaseOnWindows(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(Optional.of(o.program().javaPath()), rig.opener(one));
    assertEquals(Optional.of(o.program().javaPath()), Rig.windowsOpener(".FASSOCONE"));
    Err.strCmp("[###]"+Rig.assoc(".FASSOCONE", 15).orElseThrow()+"[###]", Rig.reg("query", Rig.hkcu+"Classes\\fassoctest.fassocone\\DefaultIcon", "/ve"));
  }
  @Test void aReplacedPictureThenEradicateAllRemovesTheAssociation(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Util.write(o.picture().javaPath(), Rig.png(3, 64));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(List.of(), rig.stored(familyId));
    assertNotEquals(Optional.of(o.program().javaPath()), rig.opener(one));
  }
  @Test void aDeletedPictureThenReleaseExtensionsRemovesTheAssociation(){
    var o= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 2);
    rig.fa(true).setExtensions(familyId, List.of(o, o2), List.of());
    Util.ofV(() -> Files.delete(o.picture().javaPath()));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(Rig.kept(o2), rig.stored(familyId));
    assertNotEquals(Optional.of(o.program().javaPath()), rig.opener(one));
  }
  @Test void aRefusedQuestionAfterThePictureWasReplacedChangesNothing(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(), List.of(o));
    Util.write(o.picture().javaPath(), Rig.png(3, 64));
    var before= rig.snapshot();
    assertEquals("Refused fassoctest [fassocone]", refused(rig.fa(false), List.of(), List.of(o)));
    assertEquals(before, rig.snapshot());
    assertEquals(Rig.kept(o), rig.stored(familyId));
  }
  @Test void aDeletedProgramThenEradicateAllRemovesTheAssociation(){
    var before= rig.snapshot();
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Util.ofV(() -> Files.delete(o.program().javaPath()));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(List.of(), rig.stored(familyId));
    assertEquals(before, rig.snapshot());
  }
  @EnabledOnOs(MAC) @Test void onMacOsAnAssociationThatMacOsIgnoresIsNotInTheResultOfAssociations(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    assertEquals(1, rig.given(familyId).size());
    MacAssociations.handlers = _ -> List.of();
    MacAssociations.holder = _ -> List.of();
    MacAssociations.fileTypes = _ -> List.of();
    assertEquals(List.of(), rig.given(familyId));
    assertFalse(rig.fa(true).knownExtensions().contains(one));
  }
  @Test void aDeletedProgramStaysInTheResultOfAssociations(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Util.ofV(() -> Files.delete(o.program().javaPath()));
    assertEquals(List.of(Kept.of(o)), rig.given(familyId));
    assertEquals(List.of("fassoctest fassocone fassoctest"), owners());
  }
  @Test void aProgramThatWinsTheExtensionThenEradicateAllAndItsUninstallLeaveNoStartOfTheProgram(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var winner= rig.root.resolve("sys/applications/winner.desktop");
    if (Util.isWindows()){ rig.opened(one, "otherProgram"); }
    if (Rig.isMac()){
      rig.systemTypes.put(one.name(), new SystemType("com.example.winner", Path.of("/Applications/Winner.app")));
      Rig.pick("com.example.winner", "Winner");
    }
    if (Util.isLinux()){
      Util.write(rig.root.resolve("sys/mime/globs2"), "90:text/x-winner:*.fassocone\n50:text/x-fassocone:*.fassocone\n");
      Util.write(winner, "[Desktop Entry]\nType=Application\nName=winner\nExec=winner %f\nMimeType=text/x-winner;\n");
    }
    var winning= rig.opener(one);
    assertNotEquals(Optional.of(o.program().javaPath()), winning);
    rig.fa(true).eradicateAll(familyId);
    assertEquals(winning, rig.opener(one));
    if (Util.isWindows()){ assertEquals(Optional.of("otherProgram.fassocone"), WindowsAssociations.choice(".fassocone")); }
    if (Util.isWindows()){ Rig.reg("delete", Rig.hkcu+"Classes\\.fassocone", "/f"); }
    if (Rig.isMac()){ Rig.unpick("Winner"); rig.systemTypes.remove(one.name()); }
    if (Util.isLinux()){
      Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-fassocone:*.fassocone\n50:text/plain:*.txt\n");
      Util.ofV(() -> Files.delete(winner));
    }
    assertEquals(List.of(), rig.stored(familyId));
    assertNotEquals(Optional.of(o.program().javaPath()), rig.opener(one));
  }
  @EnabledOnOs(MAC) @Test void onMacOsACallRegistersAgainABundleWhoseRecordIsLostInTheRestart(){
    var bundle= rig.apps.get(rig.installed("otherprogram", two));
    Util.ofV(() -> Files.setLastModifiedTime(bundle.resolve("Contents/Info.plist"), FileTime.from(Instant.now().minusSeconds(3600))));
    var gone= bundle.resolveSibling("gone.app");
    var restarted= rig.root.resolve("restarted");
    MacAssociations.reload = () -> Util.write(restarted, "");
    MacAssociations.recorded = () -> Files.exists(restarted) ? List.of() : List.of(bundle, gone);
    rig.registered.clear();
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    assertTrue(rig.registered.contains(bundle));
    assertFalse(rig.registered.contains(gone));
  }
  @EnabledOnOs(MAC) @Test void onMacOsAProgramOfThePersonThatIsNamedFinderIsNotTheFinderThatARefreshRestarts(){
    var link= Util.of(() -> Files.createSymbolicLink(rig.root.resolve("Finder"), Path.of("/bin/sleep")));
    var program= Util.of(new ProcessBuilder(link.toString(), "60")::start);
    try{ assertFalse(MacAssociations.running(MacAssociations.finder).anyMatch(program.toHandle()::equals)); }
    finally{ program.destroy(); }
  }
  @EnabledOnOs(MAC) @Test void onMacOsACallUnregistersABundleThatIsGoneWhoseRecordComesBackInTheRestart(){
    var gone= rig.root.resolve("apps/gone.app");
    var restarted= rig.root.resolve("restarted");
    MacAssociations.reload = () -> Util.write(restarted, "");
    MacAssociations.recorded = () -> Files.exists(restarted) ? List.of(gone) : List.of();
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    assertTrue(rig.registered.contains(gone));
  }
  @EnabledOnOs(MAC) @Test void onMacOsEradicateAllUnregistersABundleOfTheFamilyIdThatIsGoneAndWhoseRecordStayed(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var bundle= rig.macBundle(familyId, o);
    rig.fa(true).eradicateAll(familyId);
    rig.known.add(bundle);
    rig.fa(true).eradicateAll(otherFamilyId);
    assertTrue(rig.known.contains(bundle));
    rig.fa(true).eradicateAll(familyId);
    assertFalse(rig.known.contains(bundle));
    var refreshes= refreshes();
    rig.fa(true).eradicateAll(familyId);
    assertEquals(refreshes, refreshes());
  }
  @EnabledOnOs(MAC) @Test void onMacOsACallRegistersAgainARecordedBundleChangedJustBefore(){
    var bundle= rig.apps.get(rig.installed("otherprogram", one));
    rig.known.add(bundle);
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(two, "editor", 1)), List.of());
    assertTrue(rig.registered.contains(bundle));
  }
  @Test void eradicateAllLeavesNothingOfTheFamilyIdFromADirtyDesk(){
    if (Util.isLinux()){ Util.write(rig.root.resolve("home/applications/userapp-editor-A1B2C3.desktop"), "[Desktop Entry]\nType=Application\nName=editor\nExec=\""+rig.program("editor")+"\" %f\nMimeType=text/plain;\n"); }
    rig.fa(true).setExtensions(otherFamilyId, List.of(rig.objective(three, "editor", 3)), List.of());
    var before= rig.snapshot();
    for (var i= 1; i < 6; i += 1){
      rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", i)), List.of());
      rig.fa(true).releaseExtensions(familyId, List.of(one));
    }
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    Util.write(o1.picture().javaPath(), Rig.png(9, 64));
    Util.ofV(() -> Files.delete(o2.program().javaPath()));
    if (Util.isLinux()){
      var e= rig.entry(familyId, o2);
      Util.write(e, Util.content(e).length == 0 ? new byte[]{(byte)0xff} : Arrays.copyOf(Util.content(e), Util.content(e).length + 1));
      Util.write(rig.root.resolve("sys/mime/globs2"), "90:text/x-winner:*.fassocone\n50:text/x-fassocone:*.fassocone\n50:text/plain:*.txt\n");
      Util.write(rig.root.resolve("sys/applications/winner.desktop"), "[Desktop Entry]\nType=Application\nName=winner\nExec=winner %f\nMimeType=text/x-winner;\n");
    }
    if (Util.isWindows()){ rig.opened(one, "otherProgram"); }
    if (Rig.isMac()){ rig.holders.put(one.name(), Path.of("/Applications/Winner.app")); }
    rig.fa(true).eradicateAll(familyId);
    if (Util.isLinux()){
      Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-fassocone:*.fassocone\n50:text/plain:*.txt\n");
      Util.ofV(() -> Files.delete(rig.root.resolve("sys/applications/winner.desktop")));
    }
    if (Util.isWindows()){ Rig.reg("delete", Rig.hkcu+"Classes\\.fassocone", "/f"); }
    if (Rig.isMac()){ rig.holders.remove(one.name()); }
    assertEquals(List.of(), rig.stored(familyId));
    assertEquals(before, rig.snapshot());
  }
  @Test void releaseExtensionsLeavesNothingOfTheReleasedExtensionsFromADirtyDesk(){
    if (Util.isLinux()){ Util.write(rig.root.resolve("home/applications/userapp-editor-A1B2C3.desktop"), "[Desktop Entry]\nType=Application\nName=editor\nExec=\""+rig.program("editor")+"\" %f\nMimeType=text/plain;\n"); }
    var b= rig.objective(two, "editor", 2);
    var c= rig.objective(three, "editor", 3);
    rig.fa(true).setExtensions(familyId, List.of(b), List.of());
    rig.fa(true).setExtensions(otherFamilyId, List.of(c), List.of());
    var expected= left(b);
    rig.fa(true).eradicateAll(familyId);
    rig.fa(true).eradicateAll(otherFamilyId);
    if (Util.isLinux()){ Util.write(rig.root.resolve("home/applications/userapp-editor-A1B2C3.desktop"), "[Desktop Entry]\nType=Application\nName=editor\nExec=\""+rig.program("editor")+"\" %f\nMimeType=text/plain;\n"); }
    for (var i= 4; i < 9; i += 1){
      rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", i)), List.of());
      rig.fa(true).releaseExtensions(familyId, List.of(one));
    }
    var a= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(a, b), List.of());
    rig.fa(true).setExtensions(otherFamilyId, List.of(c), List.of());
    Util.write(a.picture().javaPath(), Rig.png(9, 64));
    if (Util.isLinux()){
      Util.write(rig.root.resolve("sys/mime/globs2"), "90:text/x-winner:*.fassocone\n50:text/x-fassocone:*.fassocone\n50:text/plain:*.txt\n");
      Util.write(rig.root.resolve("sys/applications/winner.desktop"), "[Desktop Entry]\nType=Application\nName=winner\nExec=winner %f\nMimeType=text/x-winner;\n");
    }
    if (Util.isWindows()){ rig.opened(one, "otherProgram"); }
    if (Rig.isMac()){ rig.holders.put(one.name(), Path.of("/Applications/Winner.app")); }
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    if (Util.isLinux()){
      Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-fassocone:*.fassocone\n50:text/plain:*.txt\n");
      Util.ofV(() -> Files.delete(rig.root.resolve("sys/applications/winner.desktop")));
    }
    if (Util.isWindows()){ Rig.reg("delete", Rig.hkcu+"Classes\\.fassocone", "/f"); }
    if (Rig.isMac()){ rig.holders.remove(one.name()); }
    assertEquals(Rig.kept(b), rig.stored(familyId));
    assertEquals(expected, left(b));
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsTheIconFileIsInTheFolderNamedAfterTheCodeUnitsOfTheFamilyId(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    var folder= Path.of(System.getenv("LOCALAPPDATA"), "IconsFor_0066006100730073006F00630074006500730074");
    assertEquals(1, Util.entries(folder).stream().filter(p -> p.getFileName().toString().endsWith(".ico")).count());
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsABatchFileStartsThroughTheDelegatorWithTheClickedFile() throws Exception{
    var log= rig.root.resolve("clicked.log");
    var program= rig.root.resolve("programs/a%1b%PATH%c^d&e/Run.CMD");
    Util.write(program, "@echo off\r\n>\""+log+"\" echo(%1%P0%%P1%\r\n");
    var o= Rig.objective(one, program, rig.picture(1));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var copy= Rig.windowsIcons(familyId).resolve("delegator.exe");
    assertEquals(Optional.of("\""+copy+"\" \""+o.program().base16()+"\" \"%1\""), WindowsAssociations.value(Rig.hkcu+"Classes\\fassoctest.fassocone\\shell\\open\\command", ""));
    assertEquals(List.of(Kept.of(o)), rig.given(familyId));
    assertEquals(List.of(Kept.of(o)), Rig.inEffect(familyId));
    var file= rig.root.resolve("a&b %PATH%.fassocone");
    Util.write(file, "x");
    java.awt.Desktop.getDesktop().open(file.toFile());
    for (var i= 0; i < 600 && !new String(Util.content(log)).endsWith("\n"); i += 1){ Thread.sleep(100); }
    assertEquals("\""+file+"\"\r\n", new String(Util.content(log)));
    Util.ofV(() -> Files.delete(copy));
    assertEquals(List.of(), Rig.inEffect(familyId));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertTrue(Files.exists(copy));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertFalse(Files.exists(Rig.windowsIcons(familyId)));
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsTheDelegatorIsThereOnlyWhileAnAssociationStartsIt(){
    var folder= Rig.windowsIcons(familyId);
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    assertEquals(1, Util.entries(folder).size());
    var batch= Rig.objective(two, rig.root.resolve("programs/run.bat"), rig.picture(2));
    rig.fa(true).setExtensions(familyId, List.of(batch), List.of());
    assertTrue(Files.exists(folder.resolve("delegator.exe")));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertTrue(Files.exists(folder.resolve("delegator.exe")));
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    rig.fa(true).releaseExtensions(familyId, List.of(two));
    assertEquals(1, Util.entries(folder).size());
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsADamagedOrDeletedFileOfTheFamilyIdIsWrittenAgain(){
    var batch= Rig.objective(one, rig.root.resolve("programs/run.bat"), rig.picture(1));
    rig.fa(true).setExtensions(familyId, List.of(batch), List.of());
    var before= rig.snapshot();
    for (var file : Util.entries(Rig.windowsIcons(familyId))){
      var content= Util.content(file);
      for (Runnable damage : List.<Runnable>of(() -> Util.write(file, "x"), () -> Util.ofV(() -> Files.delete(file)))){
        damage.run();
        rig.fa(true).setExtensions(familyId, List.of(batch), List.of());
        assertArrayEquals(content, Util.content(file));
        assertEquals(List.of(Kept.of(batch)), Rig.inEffect(familyId));
      }
    }
    assertEquals(before, rig.snapshot());
  }
  @Test void aProgramThatIsTheRootFolderIsStored(){
    var before= rig.snapshot();
    var o= Rig.objective(one, rig.root.getRoot(), rig.picture(1));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(Rig.kept(o), rig.stored(familyId));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(before, rig.snapshot());
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsTheMenuOpenWithNamesTheFileOfTheProgramAndShowsTheIconOfThePicture(){
    var progId= Rig.hkcu+"Classes\\fassoctest.fassocone";
    for (var name : List.of("editor.exe", "my tool.cmd", "run 50%.bat", "100%x%/editor.exe")){
      var program= rig.root.resolve("programs").resolve(name);
      rig.fa(true).setExtensions(familyId, List.of(Rig.objective(one, program, rig.picture(1))), List.of());
      assertEquals(Optional.of(program.getFileName().toString()), WindowsAssociations.value(progId+"\\Application", "ApplicationName"));
      var icon= WindowsAssociations.value(progId+"\\DefaultIcon", "");
      assertTrue(icon.isPresent());
      assertEquals(icon, WindowsAssociations.value(progId+"\\Application", "ApplicationIcon"));
    }
  }
  private String shownOne(){ return Util.join(rig.fa(true).associations().stream().filter(a -> a.extension().equals(one)).map(a -> a.familyId()+" "+a.program().map(p -> p.javaPath().toString()).orElse("none")), ",", ""); }
  @EnabledOnOs(WINDOWS) @Test void onWindowsAProgIdWithAnIconAndNoProgramIsKeptWithNoProgram(){
    var other= Rig.hkcu+"Classes\\otherProgram.fassocone";
    rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\.fassocone", "", "otherProgram.fassocone")+Rig.regKey(other+"\\shell", "", ""));
    assertEquals("", shownOne());
    rig.importReg(Rig.regKey(other+"\\DefaultIcon", "", "C:\\x.ico,0"));
    assertEquals("otherprogram none", shownOne());
    var f= rig.fa(true).associations().stream().filter(a -> a.extension().equals(one)).map(IconAssociation::familyId).findFirst().orElseThrow();
    for (var command : List.of("\"%1\" %*", "%L", "%1 /S")){
      rig.importReg(Rig.regKey(other+"\\shell\\open\\command", "", command));
      assertEquals("", shownOne());
    }
    rig.importReg(Rig.regKey(other+"\\shell\\open\\command", "", "")+Rig.regKey(other+"\\shell\\open\\command", "DelegateExecute", "{00000000-0000-0000-0000-000000000000}"));
    assertEquals("", shownOne());
    rig.fa(true).eradicateAll(f);
    assertEquals("", Rig.reg("query", other));
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsAMissingProgramNamedWithNoFolderIsWhereWindowsLooksFirst(){
    rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\.fassocone", "", "otherProgram.fassocone"));
    var system= System.getenv("SystemRoot")+"\\System32\\";
    for (var command : List.of("fassocmissing.exe \"%1\"", "\"fassocmissing\" \"%1\"")){
      rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\otherProgram.fassocone\\shell\\open\\command", "", command));
      assertEquals("otherprogram "+system+"fassocmissing.exe", shownOne());
    }
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsAMissingProgramOfACommandWithNoQuotesIsItsWholePath(){
    var commands= Map.of("C:\\Program Files\\fassocgone\\gone.EXE /a \"%1\"", "C:\\Program Files\\fassocgone\\gone.EXE", "C:\\fassoc gone\\run.cmd C:\\fassoc\\app.exe \"%1\"", "C:\\fassoc gone\\run.cmd", "C:\\fassoc\\tool /with C:\\fassoc\\app.exe %1", "C:\\fassoc\\tool");
    commands.forEach((command, program) -> {
      rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\.fassocone", "", "otherProgram.fassocone")+Rig.regKey(Rig.hkcu+"Classes\\otherProgram.fassocone\\shell\\open\\command", "", command));
      assertEquals("otherprogram "+program, shownOne());
    });
  }
  private FamilyId familyOfOne(){ return rig.fa(true).associations().stream().filter(a -> a.extension().equals(one)).map(IconAssociation::familyId).findFirst().orElseThrow(); }
  @EnabledOnOs(WINDOWS) @Test void onWindowsAFamilyIdWhoseProgIdIsANestedKeyWorksLikeAnyFamilyId(){
    var nested= Rig.hkcu+"Classes\\Applications\\fassocprog.";
    rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\.fassocone", "", "Applications\\fassocprog.exe")+Rig.regKey(nested+"exe\\shell\\open\\command", "", "\""+rig.program("viewer")+"\" \"%1\""));
    var f= familyOfOne();
    var o= rig.objective(two, "editor", 1);
    rig.fa(true).setExtensions(f, List.of(o), List.of());
    assertEquals(List.of(Kept.of(o)), Rig.inEffect(f));
    rig.fa(true).eradicateAll(f);
    assertEquals("", Rig.reg("query", nested+"exe")+Rig.reg("query", nested+two.name()));
    assertFalse(Files.exists(Rig.windowsIcons(f)));
  }
  private void bothName(String progId){
    var command= Rig.regKey(Rig.hkcu+"Classes\\"+progId+"\\shell\\open\\command", "", "\""+rig.program("viewer")+"\" \"%1\"");
    rig.importReg(command+Rig.regKey(Rig.hkcu+"Classes\\.fassocone", "", progId)+Rig.regKey(Rig.hkcu+"Classes\\.fassoctwo", "", progId)+Rig.regKey(Rig.hkcu+"Classes\\.fassoctwo\\OpenWithProgids", progId, "")+Rig.regKey(Rig.toasts, progId+"_.fassoctwo", "x"));
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsAReleaseRemovesTheProgIdOfItsExtensionAndEachExtensionThatNamesThatProgId(){
    var before= rig.snapshot();
    bothName("fassoctest.fassocone");
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(before, rig.snapshot());
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsAReleaseKeepsAProgIdOfNoExtensionThatAnotherExtensionNames(){
    bothName("fassoctest.document");
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(List.of(two.name()), rig.given(familyId).stream().map(Kept::extension).toList());
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsSetExtensionsTakesItsProgIdFromAnotherExtensionThatNamesIt(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var clean= rig.snapshot();
    rig.fa(true).eradicateAll(familyId);
    bothName("FassocTest.FassocOne");
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(List.of(Kept.of(o)), Rig.inEffect(familyId));
    assertEquals(clean, rig.snapshot());
    rig.fa(true).eradicateAll(familyId);
    bothName("fassoctest.fassocone");
    var both= List.of(o, rig.objective(two, "viewer", 2));
    rig.fa(true).setExtensions(familyId, both, List.of());
    assertEquals(Set.copyOf(both.stream().map(Kept::of).toList()), Set.copyOf(Rig.inEffect(familyId)));
  }
  private void setNeedsTheRight(String key, String right, String blocked){
    var o= rig.objective(one, "editor", 1);
    var before= rig.snapshot()+Rig.reg("query", key, "/s");
    Rig.withDenied(key, right, () -> assertEquals("NotAble fassoctest [] ["+blocked+"]", refused(rig.fa(true), List.of(), List.of(o))));
    assertEquals(List.of(), rig.asked);
    assertEquals(before, rig.snapshot()+Rig.reg("query", key, "/s"));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(List.of(Kept.of(o)), Rig.inEffect(familyId));
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsAProgIdThatAnExtensionNamesForTheWholeMachineLeavesWithTheRights(){
    rig.importReg(Rig.regKey(Rig.machine+".fassoctwo", "", "fassoctest.fassocone")+Rig.regKey(Rig.machine+".fassoctwo", "PerceivedType", "text"));
    setNeedsTheRight(Rig.machine+".fassoctwo", "SetValue", "fassoctwo");
    var left= Rig.reg("query", Rig.machine+".fassoctwo", "/s");
    Err.strCmp("[###]PerceivedType[###]", left);
    assertFalse(left.contains("fassoctest"));
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsAProgIdThatIsThereForTheWholeMachineLeavesWithTheRights(){
    rig.importReg(Rig.regKey(Rig.machine+"fassoctest.fassocone\\shell\\open\\command", "DelegateExecute", "{00000000-0000-0000-0000-000000000000}"));
    setNeedsTheRight(Rig.machine+"fassoctest.fassocone", "Delete", "fassocone");
    assertEquals("", Rig.reg("query", Rig.machine+"fassoctest.fassocone"));
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsTheKeyOfAProtocolStaysWithEradicateAll(){
    var protocol= Rig.hkcu+"Classes\\fassoctest";
    rig.importReg(Rig.regKey(protocol, "URL Protocol", ""));
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    rig.fa(true).eradicateAll(familyId);
    assertTrue(Rig.reg("query", protocol).contains("URL Protocol"));
    Rig.reg("delete", protocol, "/f");
    rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\.fassocone", "", "fassoctest")+Rig.regKey(protocol, "URL Protocol", "")+Rig.regKey(protocol+"\\shell\\open\\command", "", "\""+rig.program("viewer")+"\" \"%1\""));
    rig.fa(true).eradicateAll(familyId);
    assertEquals("", Rig.reg("query", protocol));
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsAPackagedProgramIsTheProgramOfItsManifest(){
    var packaged= rig.fa(true).associations().stream().filter(a -> a.familyId().name().startsWith("appx")).toList();
    assertFalse(packaged.isEmpty());
    packaged.forEach(a -> assertTrue(Files.isRegularFile(a.program().orElseThrow().javaPath()), a.toString()));
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsAConfusedExtensionIsNotKnownAndSetExtensionsFixesIt(){
    var shortcut= Rig.hkcu+"Classes\\otherProgram.fassocone";
    var linked= Rig.hkcu+"Classes\\SystemFileAssociations\\.fassocone";
    assertTrue(rig.fa(true).knownExtensions().stream().noneMatch("lnk"::equals));
    for (var place : List.of(shortcut, linked)){
      rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\.fassocone", "", "otherProgram.fassocone")+Rig.regKey(shortcut+"\\shell\\open\\command", "", "\""+rig.program("viewer")+"\" \"%1\"")+Rig.regKey(place, "IsShortcut", ""));
      assertEquals("", shownOne());
      var confused= Rig.reg("query", shortcut, "/s")+Rig.reg("query", linked, "/s")+Rig.reg("query", Rig.hkcu+"Classes\\.fassocone", "/s");
      rig.fa(true).setExtensions(familyId, List.of(rig.objective(two, "viewer", 2)), List.of());
      assertEquals(confused, Rig.reg("query", shortcut, "/s")+Rig.reg("query", linked, "/s")+Rig.reg("query", Rig.hkcu+"Classes\\.fassocone", "/s"));
      rig.fa(true).eradicateAll(familyId);
      var o= rig.objective(one, "editor", 1);
      rig.fa(true).setExtensions(familyId, List.of(o), List.of());
      assertEquals(List.of(Kept.of(o)), Rig.inEffect(familyId));
      assertEquals("fassoctest "+o.program().javaPath(), shownOne());
      rig.importReg(Rig.regKey(linked, "IsShortcut", ""));
      assertEquals(List.of(), Rig.inEffect(familyId));
      rig.fa(true).eradicateAll(familyId);
      Rig.reg("delete", linked, "/f");
    }
  }
  private static String opens(String key, String verb, Path program){ return Rig.regKey(key+"\\shell\\"+verb+"\\command", "", "\""+program+"\" \"%1\""); }
  private void generalRule(Extension e, String more){
    var none= Rig.hkcu+"Classes\\otherProgram."+e.name();
    rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\."+e.name(), "", "otherProgram."+e.name())+Rig.regKey(Rig.hkcu+"Classes\\."+e.name(), "PerceivedType", "fassocgeneral")+Rig.regKey(none+"\\DefaultIcon", "", "x.ico,0")+opens(Rig.hkcu+"Classes\\SystemFileAssociations\\fassocgeneral", "open", rig.program("viewer"))+more);
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsAGeneralRuleGivesTheProgramOfAProgIdWithNoVerb(){
    var own= Rig.hkcu+"Classes\\SystemFileAssociations\\.fassocone";
    var progId= Rig.hkcu+"Classes\\otherProgram.fassocone";
    var editor= rig.program("editor");
    var none= "otherprogram none";
    var general= "systemfileassociations\\fassocgeneral "+rig.program("viewer")+","+none;
    var byOwn= "systemfileassociations\\ "+editor+","+none;
    var states= new LinkedHashMap<String,String>();
    states.put("", general);
    states.put(Rig.regKey(progId+"\\shell", "", ""), general);
    states.put(opens(own, "open", editor), byOwn);
    states.put(opens(own, "print", editor), general);
    states.put(opens(own, "print", editor)+Rig.regKey(own+"\\shell", "", "print"), byOwn);
    states.put(Rig.regKey(own+"\\shell\\open", "", "Open"), none);
    states.put(Rig.regKey(progId+"\\shell\\open", "", "Open"), none);
    states.put(Rig.regKey(Rig.hkcu+"Classes\\.fassocone\\OpenWithProgids", "fassocgone.doc", ""), none);
    states.put(Rig.regKey(Rig.hkcu+"Classes\\.fassocone", "", "fassocgone.doc"), "");
    states.forEach((more, expected) -> {
      Stream.of(own, progId, Rig.hkcu+"Classes\\.fassocone").forEach(k -> Rig.reg("delete", k, "/f"));
      generalRule(one, more);
      assertEquals(expected, shownOne(), more);
    });
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsAnAssociationOfAGeneralRuleNamesTheProgIdThatDeclaresTheExtension(){
    generalRule(one, "");
    var a= rig.fa(true).associations().stream().filter(i -> i.extension().equals(one)).findFirst().orElseThrow();
    assertEquals(List.of("systemfileassociations\\fassocgeneral", "otherprogram", "x.ico,0"), List.of(a.familyId().name(), a.owner().name(), a.icon().toString()));
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsAReleaseTakesOnlyItsExtensionFromAGeneralRuleAndEradicateAllRemovesTheRule(){
    var rule= Rig.hkcu+"Classes\\SystemFileAssociations\\fassocgeneral";
    generalRule(one, "");
    generalRule(two, "");
    var shown= shownOne();
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals("fassoctest "+o.program().javaPath(), shownOne());
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals("", shownOne());
    generalRule(one, "");
    assertEquals(shown, shownOne());
    var general= rig.fa(true).associations().stream().filter(a -> a.extension().equals(one)).findFirst().orElseThrow().familyId();
    Supplier<List<Extension>> extensions= () -> rig.fa(true).associations().stream().filter(a -> a.familyId().equals(general)).map(IconAssociation::extension).toList();
    assertEquals(List.of(one, two), extensions.get());
    rig.fa(true).releaseExtensions(general, List.of(one));
    assertEquals(List.of(two), extensions.get());
    assertEquals("otherprogram none", shownOne());
    assertNotEquals("", Rig.reg("query", rule));
    rig.fa(true).eradicateAll(general);
    assertEquals(List.of(), extensions.get());
    assertEquals("", Rig.reg("query", rule));
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsACorruptedExtensionIsNotAbleAndIsFixableWithTheRights(){
    var place= Rig.machine+"SystemFileAssociations\\.fassocone";
    rig.importReg(Rig.regKey(place, "IsShortcut", ""));
    setNeedsTheRight(place, "SetValue", "fassocone");
    assertFalse(Rig.reg("query", place).contains("IsShortcut"));
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsALoneDelegatorLeavesWithEradicateAll(){
    var before= rig.snapshot();
    Util.write(Rig.windowsIcons(familyId).resolve("delegator.exe"), "x");
    rig.fa(true).eradicateAll(familyId);
    assertEquals(before, rig.snapshot());
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsTheProgramOfACommandIsTheFileThatWindowsStarts(){
    rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\.fassocone", "", "otherProgram.fassocone"));
    var expand= "\"%USERPROFILE%\\fassocprogram.exe\" \"%1\"";
    assertEquals(Optional.of(Path.of(System.getenv("USERPROFILE"), "fassocprogram.exe")), programOf("@=hex(2):"+java.util.HexFormat.ofDelimiter(",").formatHex(Util.windowsBytes(expand+"\0"))));
    assertEquals(Optional.empty(), programOf("@=\" \""));
    var tooLong= "\"C:\\fassoc\\"+"%PATH%".repeat(100)+".exe\" \"%1\"";
    assertEquals(Optional.empty(), programOf("@=hex(2):"+java.util.HexFormat.ofDelimiter(",").formatHex(Util.windowsBytes(tooLong+"\0"))));
    var spaced= rig.executable(rig.root.resolve("programs/my editor.exe"));
    assertEquals(Optional.of(spaced), programOf(Rig.regKey("x", "", spaced+" %1").replaceFirst("(?s).*\\]\r\n", "")));
    assertEquals(Optional.of(Path.of(System.getenv("SystemRoot"), "regedit.exe")), programOf(Rig.regKey("x", "", "regedit.exe \"%1\"").replaceFirst("(?s).*\\]\r\n", "")));
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsTheGetterGivesTheProgramThatWindowsFinds(){
    var viewer= rig.program("viewer");
    rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\.fassocone", "", "otherProgram.fassocone"));
    var wrong= new java.util.ArrayList<String>();
    for (var command : List.of("\""+viewer+"\" \"%1\"", "\""+viewer+"\" \"%1\"\n", "\""+viewer+"\"\t\"%1\"", viewer+"\t\"%1\"", "powershell.exe \"%1\"", "iexplore.exe \"%1\"", "\"%SystemRoot%\\regedit.exe\" \"%1\"")){
      var given= programOf("@=hex(1):"+java.util.HexFormat.ofDelimiter(",").formatHex(Util.windowsBytes(command+"\0")));
      var found= Rig.windowsOpener(".fassocone");
      if (found.isPresent() && !found.equals(given)){ wrong.add(command+" "+found+" "+given); }
    }
    assertEquals(List.of(), wrong);
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsTheGetterFollowsTheCurrentVersionOfAProgIdAsWindowsDoes(){
    var viewer= rig.program("viewer");
    rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\.fassocone", "", "otherProgram.fassocone")+Rig.regKey(Rig.hkcu+"Classes\\otherProgram.fassocone\\CurVer", "", "fassocother.fassocone")+opens(Rig.hkcu+"Classes\\fassocother.fassocone", "open", viewer));
    assertEquals(Rig.windowsOpener(".fassocone"), programOf());
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsTheIconOfAProgIdIsTheIconOfItsCurrentVersionWhenThatVersionExists(){
    var progId= Rig.hkcu+"Classes\\otherProgram.fassocone";
    rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\.fassocone", "", "otherProgram.fassocone")+Rig.regKey(progId+"\\DefaultIcon", "", "C:\\old.ico")+Rig.regKey(progId+"\\CurVer", "", "fassocother.fassocone"));
    var icons= (java.util.function.Supplier<List<String>>) () -> rig.fa(true).associations().stream().filter(a -> a.extension().equals(one)).map(a -> a.icon().toString()).toList();
    assertEquals(List.of("C:\\old.ico"), icons.get());
    rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\fassocother.fassocone\\DefaultIcon", "", "C:\\new.ico"));
    assertEquals(List.of("C:\\new.ico"), icons.get());
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsTheProgramOfACommandWithNoFolderIsTheOneRegisteredWithThatName(){
    var viewer= rig.program("viewer");
    rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\.fassocone", "", "otherProgram.fassocone")+Rig.regKey(Rig.hkcu+"Microsoft\\Windows\\CurrentVersion\\App Paths\\fassocprog.exe", "", "\""+viewer+"\""));
    for (var command : List.of("fassocprog \"%1\"", "fassocprog.exe %1", "\"fassocprog.exe\" \"%1\"")){
      rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\otherProgram.fassocone\\shell\\open\\command", "", command));
      assertEquals(Optional.of(viewer), programOf(), command);
    }
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsTheProgramOfAProgIdIsTheProgramOfItsDefaultVerb(){
    var editor= rig.program("editor");
    var viewer= rig.program("viewer");
    var other= Rig.hkcu+"Classes\\otherProgram.fassocone\\shell";
    rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\.fassocone", "", "otherProgram.fassocone")+Rig.regKey(other+"\\preview\\command", "", "\""+editor+"\" \"%1\""));
    assertEquals(Optional.of(editor), programOf());
    rig.importReg(Rig.regKey(other, "", "edit")+Rig.regKey(other+"\\open\\command", "", "\""+viewer+"\" \"%1\"")+Rig.regKey(other+"\\edit\\command", "", "\""+editor+"\" \"%1\""));
    assertEquals(Optional.of(editor), programOf());
    rig.importReg(Rig.regKey(other, "", " edit"));
    assertEquals(Optional.empty(), programOf());
    rig.importReg(Rig.regKey(other, "", " "));
    assertEquals(Optional.empty(), programOf());
    Rig.reg("delete", Rig.hkcu+"Classes\\.fassocone", "/f");
    var o= Rig.objective(one, viewer, rig.picture(1));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var own= Rig.hkcu+"Classes\\fassoctest.fassocone\\shell";
    rig.importReg(Rig.regKey(own, "", "edit")+Rig.regKey(own+"\\edit\\command", "", "\""+editor+"\" \"%1\""));
    assertEquals(List.of(editor), Rig.inEffect(familyId).stream().map(k -> k.program().javaPath()).toList());
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(List.of(Kept.of(o)), Rig.inEffect(familyId));
  }
  @Test void onWindowsAVerbWithNeverDefaultIsNotTheDefaultVerb(){
    if (!Util.isWindows()){ return; }
    var progId= Rig.hkcu+"Classes\\otherProgram.fassocone";
    var editor= rig.program("editor");
    var viewer= rig.program("viewer");
    rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\.fassocone", "", "otherProgram.fassocone")+opens(progId, "aprint", editor)+Rig.regKey(progId+"\\shell\\aprint", "NeverDefault", ""));
    assertEquals("", shownOne());
    rig.importReg(Rig.regKey(progId+"\\DefaultIcon", "", "x.ico,0")+Rig.regKey(Rig.hkcu+"Classes\\.fassocone\\OpenWithProgids", "fassocother.fassocone", "")+opens(Rig.hkcu+"Classes\\fassocother.fassocone", "open", viewer));
    assertEquals("fassocother "+viewer+",otherprogram none", shownOne());
    rig.importReg(opens(progId, "edit", editor));
    assertEquals("otherprogram "+editor+",fassocother "+viewer, shownOne());
  }
  private Optional<Path> programOf(){ return rig.fa(true).associations().stream().filter(a -> a.extension().equals(one)).findFirst().flatMap(IconAssociation::program).map(FilePath::javaPath); }
  private Optional<Path> programOf(String value){
    rig.importReg("\r\n["+Rig.hkcu+"Classes\\otherProgram.fassocone\\shell\\open\\command]\r\n"+value+"\r\n");
    return programOf();
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsAProgramWhosePathHasMoreThan256CodeUnitsIsNotAble(){
    var folder= rig.root.resolve("programs");
    var name= 256 - folder.toString().length() - 1;
    var fits= Rig.objective(one, folder.resolve("a".repeat(name - 4)+".exe"), rig.picture(1));
    var over= Rig.objective(one, folder.resolve("a".repeat(name - 3)+".exe"), rig.picture(1));
    var before= rig.snapshot();
    assertEquals("NotAble fassoctest [] [fassocone]", refused(rig.fa(true), List.of(over), List.of()));
    assertEquals(before, rig.snapshot());
    rig.fa(true).setExtensions(familyId, List.of(fits), List.of());
    assertEquals(Rig.kept(fits), rig.stored(familyId));
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsAFamilyIdWhoseIconFileWouldHaveMoreThan259CodeUnitsIsNotAble(){
    var o= rig.objective(one, "editor", 1);
    var room= (259 - System.getenv("LOCALAPPDATA").length() - "\\IconsFor_\\0123456789abcdef.ico".length()) / 4;
    var fits= FileAssociations.familyId("f".repeat(room));
    var over= FileAssociations.familyId("f".repeat(room + 1));
    try{
      Err.strCmp("NotAble "+over.name()+" [[###]IconsFor_[###].ico] []", assertThrows(IllegalStateException.class, () -> rig.fa(true).setExtensions(over, List.of(o), List.of())).getMessage());
      assertEquals("", Rig.reg("query", Rig.hkcu+"Classes\\"+over.name()+".fassocone"));
      assertFalse(Files.exists(Rig.windowsIcons(over)));
      rig.fa(true).setExtensions(fits, List.of(o), List.of());
      assertEquals(Rig.kept(o), rig.stored(fits));
    }
    finally{ rig.fa(true).eradicateAll(fits); }
  }
  @EnabledOnOs(MAC) @Test void onMacOsAFamilyIdWhoseFolderNameWouldHaveMoreThan255BytesIsNotAble(){
    var o= rig.objective(one, "editor", 1);
    var fits= FileAssociations.familyId("f".repeat(118));
    var over= FileAssociations.familyId("f".repeat(119));
    var before= rig.snapshot();
    Err.strCmp("NotAble "+over.name()+" [[###]/BundlesFor_[###].noindex] []", assertThrows(IllegalStateException.class, () -> rig.fa(true).setExtensions(over, List.of(o), List.of())).getMessage());
    assertEquals(before, rig.snapshot());
    rig.fa(true).setExtensions(fits, List.of(o), List.of());
    assertEquals(Rig.kept(o), rig.stored(fits));
    rig.fa(true).eradicateAll(fits);
    assertEquals(before, rig.snapshot());
  }
  private static final String both= "<key>UTExportedTypeDeclarations</key><array><dict><key>UTTypeIdentifier</key><string>com.example.both</string><key>UTTypeTagSpecification</key><dict><key>public.filename-extension</key><array><string>fassocone</string><string>fassoctwo</string></array></dict></dict></array>";
  private FamilyId installedWithOneTypeForTwoExtensions(){
    var f= rig.installed("otherprogram", one, two);
    var info= rig.apps.get(f).resolve("Contents/Info.plist");
    Util.write(info, Util.of(() -> Files.readString(info)).replaceFirst("<key>UTExportedTypeDeclarations</key><array>.*?</array></dict></dict></array>", both).replaceFirst("<string>com.example.fassocone</string><string>com.example.fassoctwo</string>", "<string>com.example.both</string>"));
    Util.req(List.of("/usr/bin/codesign", "-f", "-s", "-", rig.apps.get(f).toString()));
    return f;
  }
  @EnabledOnOs(MAC) @Test void onMacOsAReleaseKeepsTheChoiceOfThePersonForTheOtherExtensionOfTheSameType(){
    var f= installedWithOneTypeForTwoExtensions();
    Rig.pick("com.example.both", f.name());
    rig.fa(true).releaseExtensions(f, List.of(one));
    assertEquals(List.of(two.name()), new Bundle(rig.apps.get(f)).extensions().toList());
    assertTrue(Rig.defaults("read", Rig.domain(), "LSHandlers").contains("com.example.both"));
    rig.tags.put("com.example.both", List.of(two.name()));
    rig.fa(true).releaseExtensions(f, List.of(two));
    assertFalse(Rig.defaults("read", Rig.domain(), "LSHandlers").contains("com.example.both"));
  }
  @EnabledOnOs(MAC) @Test void onMacOsAChoiceOfThePersonForATypeOfTwoExtensionsThatTheBundleDoesNotDeclareIsNotAbleForOneOfThem(){
    var f= rig.installed("otherprogram", three);
    rig.tags.put("com.example.both", List.of(one.name(), two.name()));
    Rig.pick("com.example.both", f.name());
    var before= rig.snapshot();
    assertEquals("NotAble com.example.otherprogram [] [fassocone]", assertThrows(IllegalStateException.class, () -> rig.fa(true).releaseExtensions(f, List.of(one))).getMessage());
    assertEquals(before, rig.snapshot());
    rig.fa(true).releaseExtensions(f, List.of(one, two));
    assertFalse(Rig.defaults("read", Rig.domain(), "LSHandlers").contains("com.example.both"));
  }
  @EnabledOnOs(MAC) @Test void onMacOsSettingsThatCanNotBeWrittenAreNotAble(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    var before= rig.snapshot();
    var refreshes= refreshes();
    Rig.withReadOnly(Rig.choicesFile().getParent(), () -> {
      var message= "NotAble fassoctest ["+Rig.choicesFile()+"] []";
      assertEquals(message, refused(rig.fa(true), List.of(rig.objective(two, "editor", 1)), List.of()));
      assertEquals(message, assertThrows(IllegalStateException.class, () -> rig.fa(true).releaseExtensions(familyId, List.of(one))).getMessage());
      assertEquals(message, assertThrows(IllegalStateException.class, () -> rig.fa(true).eradicateAll(familyId)).getMessage());
    });
    assertEquals(before, rig.snapshot());
    assertEquals(refreshes, refreshes());
  }
  @EnabledOnOs(MAC) @Test void onMacOsABundleOfAnotherFamilyIdThatMacOsCanNotRegisterStopsNoCall(){
    var other= rig.apps.get(rig.installed("otherprogram", two));
    Util.write(other.resolve("Contents/Info.plist"), "foreign");
    var register= MacAssociations.register;
    MacAssociations.register = b -> b.equals(other) ? -10817 : register.applyAsInt(b);
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(Rig.kept(o), Rig.inEffect(familyId));
    assertEquals(1, refreshes());
  }
  @EnabledOnOs(MAC) @Test void onMacOsAFamilyIdThatOnlyDeclaresATypeLosesThatTypeOrIsNotAble(){
    var types= rig.root.resolve("apps/types.bundle");
    Util.write(types.resolve("Contents/Info.plist"), "<plist version=\"1.0\"><dict><key>CFBundleIdentifier</key><string>com.example.types</string>"+both+"</dict></plist>");
    rig.known.add(types);
    var f= new FamilyId("com.example.types");
    java.util.function.Supplier<List<String>> given= () -> rig.fa(true).associations().stream().filter(a -> a.familyId().equals(f)).map(a -> a.extension()+" "+a.program()+" "+a.owner()).toList();
    assertEquals(List.of("fassocone Optional.empty com.example.types", "fassoctwo Optional.empty com.example.types"), given.get());
    rig.developer.add(types);
    var before= rig.snapshot();
    assertEquals("NotAble com.example.types ["+types.resolve("Contents/Info.plist")+"] [fassocone, fassoctwo]", assertThrows(IllegalStateException.class, () -> rig.fa(true).eradicateAll(f)).getMessage());
    assertEquals(before, rig.snapshot());
    rig.developer.clear();
    rig.fa(true).eradicateAll(f);
    assertEquals(List.of(), given.get());
  }
  private void withZero(FamilyId f, String key, String place){
    var info= rig.apps.get(f).resolve("Contents/Info.plist");
    Util.write(info, Util.of(() -> Files.readString(info)).replaceFirst(place, "<key>"+key+"</key><string>zero#text</string>$1"));
    Util.req(List.of("/usr/bin/plutil", "-convert", "binary1", info.toString()));
    var bytes= Util.content(info);
    bytes[new String(bytes, StandardCharsets.ISO_8859_1).indexOf("zero#text") + 4] = 0;
    Util.write(info, bytes);
  }
  @EnabledOnOs(MAC) @Test void onMacOsATextWithTheCharacterZeroInABundleStopsNoCallAndStays(){
    for (var place : List.of(List.of("CFBundleName", "(<key>CFBundleIdentifier</key>)"), List.of("CFBundleTypeIconFile", "(<key>CFBundleTypeRole</key>)"))){
      var f= rig.installed("otherprogram", one, two);
      var bundle= rig.apps.get(f);
      withZero(f, place.getFirst(), place.getLast());
      Util.req(List.of("/usr/bin/codesign", "-f", "-s", "-", bundle.toString()));
      assertEquals(List.of(one.name(), two.name()), rig.given(f).stream().map(Kept::extension).toList());
      rig.fa(true).setExtensions(f, List.of(rig.objective(three, "editor", 1)), List.of());
      rig.fa(true).releaseExtensions(f, List.of(one));
      assertEquals(List.of(three.name(), two.name()), rig.given(f).stream().map(Kept::extension).toList());
      assertTrue(new String(Util.content(bundle.resolve("Contents/Info.plist")), StandardCharsets.ISO_8859_1).contains("zero\0text"));
      rig.fa(true).eradicateAll(f);
      assertEquals(List.of(), rig.given(f));
      Util.rmTree(bundle);
      rig.apps.clear();
      rig.holders.clear();
    }
  }
  @EnabledOnOs(MAC) @Test void onMacOsAProgramWhoseNameHoldsTheCharacterZeroStopsNoCall(){
    var f= rig.installed("otherprogram", one);
    withZero(f, "CFBundleExecutable", "<key>CFBundleExecutable</key><string>[^<]*</string>()");
    MacAssociations.executable = Bundle::executable;
    assertTrue(rig.fa(true).knownExtensions().contains(one));
    var o= rig.objective(two, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(Rig.kept(o), Rig.inEffect(familyId));
  }
  @EnabledOnOs(MAC) @Test void onMacOsThePermissionsThatThePersonGaveToABundleLeaveWithThatBundle(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    var o3= rig.objective(three, "viewer", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2, o3), List.of());
    var ids= Stream.of(o1, o2).map(o -> new Bundle(macBundle(o)).identifier()).toList();
    rig.fa(true).releaseExtensions(familyId, List.of(three));
    assertEquals(List.of(), rig.forgotten);
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(List.of(ids.getFirst()), rig.forgotten);
    Util.write(macBundle(o2).resolve("Contents/Info.plist"), "x");
    rig.fa(true).eradicateAll(familyId);
    assertEquals(ids, rig.forgotten);
  }
  @EnabledOnOs(MAC) @Test void onMacOsABundleOfTheFamilyIdInAnyShapeIsMadeAgainByASet(){
    var before= rig.snapshot();
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 1);
    var contents= macBundle(o1).resolve("Contents");
    java.util.function.Consumer<Path> file= p -> { Util.rmTree(p); Util.write(p, "x"); };
    java.util.function.Consumer<Path> folder= p -> { Util.rmTree(p); Util.ofV(() -> Files.createDirectories(p.resolve("inner"))); };
    var files= Stream.of("MacOS", "Resources").map(contents::resolve).map(p -> (Runnable)() -> file.accept(p));
    var folders= Stream.of("Resources/start", "MacOS/droplet").map(contents::resolve).map(p -> (Runnable)() -> folder.accept(p));
    var added= Stream.<Runnable>of(() -> Util.write(contents.resolve("MacOS/helper.sh"), "x"), () -> Util.write(contents.resolveSibling("readme.txt"), "x"));
    for (var shape : Stream.of(files, folders, added).flatMap(s -> s).toList()){
      rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
      shape.run();
      rig.fa(true).setExtensions(familyId, List.of(o1), List.of());
      assertEquals(Rig.sorted(Rig.kept(o1, o2)), Rig.inEffect(familyId));
      Util.req(List.of("/usr/bin/codesign", "--verify", "--strict", macBundle(o1).toString()));
      rig.fa(true).eradicateAll(familyId);
      assertEquals(before, rig.snapshot());
    }
  }
  @EnabledOnOs(MAC) @Test void onMacOsABundleThatMacOsCanNotSignAgainIsNotAble(){
    var icon= "0000000000000000040000000000000000000000000000000000000000000000";
    for (var dirt : List.<java.util.function.Consumer<Path>>of(b -> Util.write(b.resolve("Contents/MacOS/helper.sh"), "x"), b -> Util.write(b.resolve("readme.txt"), "x"), b -> Util.req(List.of("/usr/bin/xattr", "-wx", "com.apple.FinderInfo", icon, b.toString())))){
      var f= rig.installed("otherprogram", one, two);
      var bundle= rig.apps.get(f);
      rig.systemTypes.put(one.name(), new SystemType("com.example.fassocone", bundle));
      rig.tags.put("com.example.fassocone", List.of(one.name(), two.name()));
      dirt.accept(bundle);
      var before= rig.snapshot();
      for (var call : List.<Executable>of(() -> rig.fa(true).releaseExtensions(f, List.of(one, two)), () -> rig.fa(true).eradicateAll(f), () -> rig.fa(true).setExtensions(familyId, List.of(), List.of(rig.objective(one, "editor", 1))))){
        Err.strCmp("NotAble [###] ["+bundle.resolve("Contents/Info.plist")+"] []", assertThrows(IllegalStateException.class, call).getMessage());
        assertEquals(before, rig.snapshot());
      }
      assertEquals(List.of(), rig.asked);
      Util.rmTree(bundle);
      rig.apps.clear();
      rig.holders.clear();
    }
  }
  @EnabledOnOs(MAC) @Test void onMacOsAFileOfFinderInTheFolderOfTheFamilyIdLeavesWithTheLastExtension(){
    var before= rig.snapshot();
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 2);
    for (var last : List.<Runnable>of(() -> rig.fa(true).releaseExtensions(familyId, List.of(two)), () -> rig.fa(true).eradicateAll(familyId))){
      rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
      List.of(MacAssociations.own(familyId), macBundle(o1).getParent(), macBundle(o2).getParent()).forEach(d -> Util.write(d.resolve(".DS_Store"), "x"));
      rig.fa(true).releaseExtensions(familyId, List.of(one));
      assertEquals(Rig.kept(o2), Rig.inEffect(familyId));
      last.run();
      assertEquals(before, rig.snapshot());
    }
  }
  @EnabledOnOs(MAC) @Test void onMacOsAHomeFolderThatIsASymbolicLinkWorksLikeAnyHomeFolder(){
    var before= rig.snapshot();
    var home= System.getProperty("user.home");
    System.setProperty("user.home", Util.of(() -> Files.createSymbolicLink(rig.root.resolve("link"), Path.of(home))).toString());
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(), List.of(o));
    assertEquals(Rig.kept(o), Rig.inEffect(familyId));
    assertEquals(List.of(Kept.of(o)), rig.given(familyId));
    rig.fa(_ -> fail()).setExtensions(familyId, List.of(), List.of(o));
    rig.fa(true).eradicateAll(familyId);
    System.setProperty("user.home", home);
    assertEquals(before, rig.snapshot());
  }
  @EnabledOnOs(MAC) @Test void onMacOsConnectedExtensionsOfABundleWithADamagedInfoPlistAreNotAble(){
    var bundle= rig.root.resolve("apps/damaged.app");
    rig.systemTypes.put(one.name(), new SystemType("com.example.both", bundle));
    rig.tags.put("com.example.both", List.of(one.name(), two.name()));
    for (var damage : List.of("<plist version=\"1.0\"><dict>", "foreign", "")){
      Util.write(bundle.resolve("Contents/Info.plist"), damage);
      var before= rig.snapshot();
      assertEquals("NotAble fassoctest [] [fassocone]", refused(rig.fa(true), List.of(rig.objective(one, "editor", 1)), List.of()));
      assertEquals(before, rig.snapshot());
    }
  }
  @EnabledOnOs(MAC) @Test void onMacOsAReleaseTakesAnExtensionWrittenInUppercaseOutOfABinaryInfoPlist(){
    var f= rig.installed("otherprogram", one, two);
    var bundle= rig.apps.get(f);
    var info= bundle.resolve("Contents/Info.plist");
    Util.write(info, Util.of(() -> Files.readString(info)).replace("<string>fassocone</string>", "<string>FassocONE</string>").replaceFirst("<key>LSItemContentTypes</key>", "<key>CFBundleTypeExtensions</key><array><string>FASSOCONE</string></array>$0"));
    Util.req(List.of("/usr/bin/plutil", "-convert", "binary1", info.toString()));
    Util.req(List.of("/usr/bin/codesign", "-f", "-s", "-", bundle.toString()));
    assertEquals(List.of(one.name(), two.name()), rig.given(f).stream().map(Kept::extension).toList());
    rig.fa(true).releaseExtensions(f, List.of(one));
    assertEquals(List.of(two.name()), rig.given(f).stream().map(Kept::extension).toList());
    assertFalse(plist(bundle).toLowerCase(java.util.Locale.ROOT).contains("fassocone</string>\n\t\t\t\t</array>"));
  }
  @EnabledOnOs(MAC) @Test void onMacOsTwoBundlesWithTheSameIdentifierLeaveTogether(){
    var f= rig.installed("otherprogram", one);
    var copy= rig.root.resolve("apps/copies/otherprogram.app");
    Util.tree(rig.apps.get(f)).stream().filter(Files::isRegularFile).forEach(p -> Util.write(copy.resolve(rig.apps.get(f).relativize(p)), Util.content(p)));
    rig.known.add(copy);
    var apps= MacAssociations.apps;
    MacAssociations.apps = i -> i.equals(f) ? List.of(rig.apps.get(f), copy) : apps.apply(i);
    assertEquals(2, rig.given(f).size());
    rig.fa(true).eradicateAll(f);
    assertEquals(List.of(), rig.given(f));
    assertEquals(List.of(List.of(), List.of()), List.of(new Bundle(copy).extensions().toList(), new Bundle(rig.apps.get(f)).extensions().toList()));
  }
  @EnabledOnOs(MAC) @Test void onMacOsASetTakesConnectedExtensionsOutOfEachCopyOfABundle(){
    var f= installedWithOneTypeForTwoExtensions();
    var copy= rig.root.resolve("apps/copies/otherprogram.app");
    Util.tree(rig.apps.get(f)).stream().filter(Files::isRegularFile).forEach(p -> Util.write(copy.resolve(rig.apps.get(f).relativize(p)), Util.content(p)));
    rig.known.add(copy);
    var apps= MacAssociations.apps;
    MacAssociations.apps = i -> i.equals(f) ? List.of(rig.apps.get(f), copy) : apps.apply(i);
    var types= MacAssociations.fileTypes;
    MacAssociations.fileTypes = e -> types.apply(e).stream().collect(java.util.stream.Collectors.toMap(SystemType::type, t -> t, (a, _) -> a, LinkedHashMap::new)).values().stream().toList();
    rig.holders.clear();
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    assertEquals(List.of(List.of(), List.of()), List.of(new Bundle(copy).extensions().toList(), new Bundle(rig.apps.get(f)).extensions().toList()));
    List.of(o1, o2).forEach(o -> assertTrue(rig.associated(familyId, o)));
  }
  @EnabledOnOs(MAC) @Test void onMacOsAnExtensionReleasedAfterAnotherFamilyIdReleasedItStaysReleased(){
    var o= rig.objective(one, "editor", 1);
    var kept= rig.objective(two, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    rig.fa(true).setExtensions(otherFamilyId, List.of(o, kept), List.of());
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    rig.fa(true).releaseExtensions(otherFamilyId, List.of(one));
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "viewer", 2)), List.of());
    assertEquals(Rig.kept(kept), rig.given(otherFamilyId));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(Optional.empty(), rig.opener(one));
  }
  @EnabledOnOs(MAC) @Test void onMacOsABundleThatMacOsNamesInTwoUnicodeFormsGivesOneAssociation(){
    var o= rig.objective(one, "\u00e9diteur", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var holder= MacAssociations.holder;
    MacAssociations.holder = e -> holder.apply(e).stream().map(p -> Path.of(java.text.Normalizer.normalize(p.toString(), java.text.Normalizer.Form.NFD))).toList();
    assertEquals(List.of(Kept.of(o)), rig.given(familyId));
  }
  @EnabledOnOs(MAC) @Test void onMacOsABundleSignedWithADeveloperIdentityInTheFolderOfTheFamilyIdIsNotAble(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    rig.developer.add(macBundle(o));
    var before= rig.snapshot();
    var message= "NotAble fassoctest ["+macBundle(o).resolve("Contents/Info.plist")+"] [fassocone]";
    assertEquals(message, refused(rig.fa(true), List.of(rig.objective(one, "viewer", 1)), List.of()));
    assertEquals(message, assertThrows(IllegalStateException.class, () -> rig.fa(true).eradicateAll(familyId)).getMessage());
    assertEquals(before, rig.snapshot());
    rig.developer.clear();
  }
  @EnabledOnOs(MAC) @Test void onMacOsAnExtensionThatOnlyAChoiceOfThePersonNamesIsInTheResultOfAssociations(){
    var f= rig.installed("otherprogram", two);
    var before= rig.snapshot();
    var program= FileAssociations.path(rig.program("otherprogram"));
    Rig.write("-array-add", "<dict><key>LSHandlerContentTag</key><string>fassocone</string><key>LSHandlerContentTagClass</key><string>public.filename-extension</string><key>LSHandlerRoleAll</key><string>"+f+"</string></dict>");
    assertEquals(List.of(new Kept(one.name(), program), new Kept(two.name(), program)), Rig.sorted(rig.given(f)));
    rig.fa(true).releaseExtensions(f, List.of(one));
    assertEquals(List.of(new Kept(two.name(), program)), rig.given(f));
    assertEquals(before, rig.snapshot());
  }
  @EnabledOnOs(MAC) @Test void onMacOsATypeOfTwoExtensionsThatMacOsDoesNotUseForAnExtensionStopsNoSetOfThatExtension(){
    var other= Path.of("/Applications/Other.app");
    rig.systemTypes.put(one.name(), new SystemType("com.example.first", other));
    rig.tags.put("com.example.both", List.of(one.name(), two.name()));
    var types= MacAssociations.fileTypes;
    MacAssociations.fileTypes = e -> Stream.concat(types.apply(e).stream(), Stream.of(new SystemType("com.example.both", other)).filter(_ -> e.equals(one.name()))).toList();
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertTrue(rig.associated(familyId, o));
  }
  @EnabledOnOs(MAC) @Test void onMacOsAProgramForATypeOfAnExtensionThatMacOsDoesNotUseIsNotInTheResultOfAssociations(){
    var f= rig.installed("otherprogram", one);
    rig.holders.clear();
    assertEquals(1, rig.stored(f).size());
    var types= MacAssociations.fileTypes;
    MacAssociations.fileTypes = e -> Stream.concat(Stream.of(new SystemType("com.example.first", Path.of("/Applications/Other.app"))), types.apply(e).stream()).toList();
    assertEquals(List.of(), rig.stored(f));
  }
  @EnabledOnOs(MAC) @Test void onMacOsAnExtensionThatABundleOpensThroughAMoreGeneralTypeIsNotAble(){
    var f= rig.installed("otherprogram", two);
    var info= rig.apps.get(f).resolve("Contents/Info.plist");
    Util.write(info, Util.of(() -> Files.readString(info)).replaceFirst("(LSItemContentTypes</key><array>)", "$1<string>public.text</string>"));
    Util.req(List.of("/usr/bin/codesign", "-f", "-s", "-", rig.apps.get(f).toString()));
    rig.systemTypes.put(one.name(), new SystemType("com.example.one", Path.of("/Applications/Other.app")));
    rig.systemTypes.put("", new SystemType("public.text", Path.of("/")));
    rig.tags.put("public.text", List.of());
    rig.holders.put(one.name(), rig.apps.get(f));
    assertEquals(List.of(one.name(), two.name()), rig.given(f).stream().map(Kept::extension).toList());
    var before= rig.snapshot();
    assertEquals("NotAble com.example.otherprogram [] [fassocone]", assertThrows(IllegalStateException.class, () -> rig.fa(true).releaseExtensions(f, List.of(one))).getMessage());
    assertEquals("NotAble com.example.otherprogram [] [fassocone]", assertThrows(IllegalStateException.class, () -> rig.fa(true).eradicateAll(f)).getMessage());
    assertEquals(before, rig.snapshot());
    rig.fa(true).releaseExtensions(f, List.of(two));
    assertEquals(List.of(one.name()), rig.given(f).stream().map(Kept::extension).toList());
  }
  @EnabledOnOs(MAC) @Test void onMacOsAHomeFolderWithALongPathWorksOrIsNotAble(){
    var home= System.getProperty("user.home");
    var o= Rig.objective(one, rig.root.resolve("programs").resolve("p".repeat(250)), rig.picture(1));
    for (var length : List.of(700, 786, 850, 899)){
      var deep= rig.root.toString()+"/"+"d".repeat(200)+"/"+"d".repeat(200)+"/"+"d".repeat(200)+"/";
      var folder= Path.of(deep+"d".repeat(length - deep.length()));
      Util.ofV(() -> Files.createDirectories(folder.resolve("Library/Application Support")));
      Util.ofV(() -> Files.createDirectories(folder.resolve("Library/Preferences/com.apple.LaunchServices")));
      System.setProperty("user.home", folder.toString());
      var before= Util.tree(folder);
      if (length < 800){
        rig.fa(true).setExtensions(familyId, List.of(o), List.of());
        assertEquals(Rig.kept(o), rig.given(familyId));
        rig.fa(true).eradicateAll(familyId);
        assertEquals(List.of(), Util.entries(folder.resolve("Library/Application Support")));
      }
      else{
        assertEquals("NotAble fassoctest ["+MacAssociations.own(familyId)+"] []", refused(rig.fa(true), List.of(o), List.of()));
        assertEquals(before, Util.tree(folder));
      }
      System.setProperty("user.home", home);
    }
  }
  @EnabledOnOs(MAC) @Test void onMacOsTheRecordOfABundleWhoseNameHoldsANewLineIsReadWhole(){
    var line= "-".repeat(80)+"\n";
    var dump= line+"alias id:                   /x/a\nb.app (0x1)\npath:                       /x/a\nb.app\n"+line+"Bookmark: x\n"+line+"path:                       /x/c\rd .app \n"+line;
    assertEquals(List.of(Path.of("/x/a\nb.app"), Path.of("/x/c\rd .app ")), MacAssociations.recordedIn(Util.utf8(dump)));
  }
  @EnabledOnOs(WINDOWS) @Test void aWinGuardedExtensionInTheListThatAsksNothingIsNotAble(){
    rig.guarded(List.of(one), List.of());
    var before= rig.snapshot();
    assertEquals("NotAble fassoctest [] [fassocone]", refused(rig.fa(true), List.of(rig.objective(one, "editor", 1)), List.of(rig.objective(two, "editor", 1))));
    assertEquals(List.of(), rig.asked);
    assertEquals(before, rig.snapshot());
  }
  @EnabledOnOs(WINDOWS) @Test void aWinGuardedExtensionIsSetWhenThePersonConfirmsToWindows(){
    rig.guarded(List.of(one), List.of("fassoctest"));
    machineLists(one);
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(), List.of(o));
    assertEquals(List.of(List.of(o)), rig.asked);
    assertEquals(List.of("fassocone"), rig.windows);
    assertTrue(rig.shows(familyId, o));
    assertEquals("", Rig.reg("query", shared));
    var next= rig.objective(one, "viewer", 2);
    rig.fa(true).setExtensions(familyId, List.of(next), List.of());
    assertTrue(rig.shows(familyId, next));
    assertEquals(List.of("fassocone"), rig.windows);
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    Err.strCmp("[###]otherProgram.fassocone[###]", Rig.reg("query", Rig.fileExts+".fassocone\\UserChoice"));
  }
  @EnabledOnOs(WINDOWS) @Test void aWinGuardedExtensionThatThePersonDoesNotConfirmToWindowsIsNotAble(){
    rig.guarded(List.of(one), List.of(""));
    var before= rig.snapshot();
    assertEquals("NotAble fassoctest [] [fassocone]", refused(rig.fa(true), List.of(), List.of(rig.objective(one, "editor", 1), rig.objective(two, "editor", 1))));
    assertEquals(List.of("fassocone"), rig.windows);
    assertEquals(before, rig.snapshot());
  }
  @EnabledOnOs(WINDOWS) @Test void aWinGuardedExtensionThatThePersonGivesToAnotherProgramIsNotAbleAndIsAsBefore(){
    rig.guarded(List.of(one), List.of("otherViewer"));
    rig.chosen(one, "personProgram");
    var before= rig.snapshot();
    assertEquals("NotAble fassoctest [] [fassocone]", refused(rig.fa(true), List.of(), List.of(rig.objective(one, "editor", 1))));
    assertEquals(before, rig.snapshot());
  }
  @EnabledOnOs(WINDOWS) @Test void aWinGuardedExtensionConfirmedBeforeANoOpensItsFormerProgram(){
    rig.guarded(List.of(one, two, three), List.of("fassoctest", ""));
    rig.chosen(one, "personProgram");
    var progId= Rig.hkcu+"Classes\\fassoctest.fassocone";
    rig.importReg(Rig.regKey(progId+"\\shell\\open\\command", "", "old")+Rig.regKey(progId+"\\empty", "", ""));
    Rig.reg("add", progId, "/v", "number", "/t", "REG_DWORD", "/d", "7", "/f");
    var before= rig.snapshot();
    assertEquals("NotAble fassoctest [] [fassoctwo]", refused(rig.fa(true), List.of(), Stream.of(one, two, three).map(e -> rig.objective(e, "editor", 1)).toList()));
    assertEquals(List.of("fassocone", "fassoctwo"), rig.windows);
    assertEquals(before, rig.snapshot());
  }
  @EnabledOnOs(WINDOWS) @Test void whileWindowsAsksThePersonNoProgramOfTheSetStarts(){
    rig.guarded(List.of(one), List.of("fassoctest"));
    var command= Rig.hkcu+"Classes\\fassoctest.fassocone\\shell\\open\\command";
    var window= WindowsAssociations.window;
    WindowsAssociations.window = e -> { assertTrue(Rig.reg("query", command).strip().endsWith("\\System32\\rundll32.exe\"")); window.accept(e); };
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(), List.of(o));
    assertEquals(List.of("fassocone"), rig.windows);
    assertTrue(rig.shows(familyId, o));
  }
  @EnabledOnOs(WINDOWS) @Test void aSetOfAWinGuardedExtensionKeepsTheListsOfOtherPrograms(){
    rig.guarded(List.of(one), List.of("fassoctest"));
    var key= Rig.fileExts+".fassocone\\";
    rig.importReg(Rig.regKey(key+"OpenWithList", "a", "viewer.exe")+Rig.regKey(key+"OpenWithProgids", "personProgram.fassocone", ""));
    rig.fa(true).setExtensions(familyId, List.of(), List.of(rig.objective(one, "editor", 1)));
    Err.strCmp("[###]viewer.exe[###]personProgram.fassocone[###]", Rig.reg("query", key.substring(0, key.length() - 1), "/s"));
    assertEquals("", Rig.reg("query", Rig.fileExts+"aside .fassocone"));
  }
  @EnabledOnOs(WINDOWS) @Test void theProgIdInUseIsNotHiddenWhileWindowsAsks(){
    var used= Rig.hkcu+"Classes\\otherProgram.fassocone";
    rig.guarded(List.of(one), List.of(""));
    rig.importReg(Rig.regKey(used, "NoOpenWith", ""));
    var window= WindowsAssociations.window;
    WindowsAssociations.window = e -> { assertFalse(Rig.reg("query", used).contains("NoOpenWith")); window.accept(e); };
    refused(rig.fa(true), List.of(), List.of(rig.objective(one, "editor", 1)));
    assertEquals(List.of("fassocone"), rig.windows);
    Err.strCmp(isHidden, Rig.reg("query", used));
  }
  @EnabledOnOs(WINDOWS) @Test void anExtensionWhoseChoiceWindowsDoesNotLetAProgramMoveIsNotAble(){
    var key= Rig.fileExts+".fassocone";
    rig.chosen(one, "personProgram");
    var before= rig.snapshot();
    assertTrue(Rig.deniedDelete(key));
    try{ assertEquals("NotAble fassoctest [] [fassocone]", refused(rig.fa(true), List.of(rig.objective(one, "editor", 1)), List.of())); }
    finally{ Rig.allowedDelete(key); }
    assertEquals(before, rig.snapshot());
  }
  @EnabledOnOs(WINDOWS) @Test void onWindowsTheFamilyIdOfAProgIdIsTheTextThatWindowsComparesInLowercase(){
    var progId= "FASSOC\u0130.fassocone";
    rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\"+progId+"\\shell\\open\\command", "", "\""+rig.program("editor")+"\" \"%1\"")+Rig.regKey(Rig.hkcu+"Classes\\.fassocone", "", progId));
    var f= rig.fa(true).associations().stream().filter(a -> a.extension().equals(one)).map(IconAssociation::familyId).findFirst().orElseThrow();
    assertEquals("fassoc\u0130", f.name());
    rig.fa(true).eradicateAll(f);
    assertEquals("", Rig.reg("query", Rig.hkcu+"Classes\\"+progId));
  }
}
