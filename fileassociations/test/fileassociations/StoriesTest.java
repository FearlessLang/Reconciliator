package fileassociations;

import static fileassociations.Rig.familyId;
import static fileassociations.Rig.one;
import static fileassociations.Rig.otherFamilyId;
import static fileassociations.Rig.three;
import static fileassociations.Rig.two;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.fail;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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
    assertEquals(List.of(rig.iconAssociation(familyId, o1), rig.iconAssociation(familyId, o2)), rig.given(familyId));
  }
  @Test void anObjectiveThatHoldsIsNotAsked(){
    var o1= rig.objective(one, "editor", 0x112233);
    var o2= rig.objective(two, "editor", 0x445566);
    rig.fa(true).setExtensions(familyId, List.of(o2), List.of());
    rig.fa(false).setExtensions(familyId, List.of(o1), List.of(o2));
    assertEquals(List.of(), rig.asked);
    assertEquals(List.of(rig.iconAssociation(familyId, o1), rig.iconAssociation(familyId, o2)), rig.given(familyId));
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
  private int refreshes(){ return rig.started.size() + rig.shellNotified.size() + rig.registered.size(); }
  @Test void noProgramIsReportedBeforeAnyQuestion(){
    var missing= new Objective(one, tmp.resolve("missing"), rig.picture(0x112233));
    var before= rig.snapshot();
    assertEquals("NoProgram fassoctest "+tmp.resolve("missing"), refused(rig.fa(true), List.of(rig.objective(two, "editor", 1)), List.of(missing)));
    assertEquals(List.of(), rig.asked);
    assertEquals(before, rig.snapshot());
  }
  @Test void aReservedExtensionIsReportedBeforeAnyQuestion(){
    var before= rig.snapshot();
    assertEquals("ReservedExtension fassoctest pdf", refused(rig.fa(true), List.of(rig.objective(one, "editor", 1)), List.of(rig.objective(new Extension("pdf"), "editor", 2))));
    assertEquals("ReservedExtension fassoctest flatpakref", refused(rig.fa(true), List.of(rig.objective(new Extension("flatpakref"), "editor", 1)), List.of()));
    assertEquals(List.of(), rig.asked);
    assertEquals(before, rig.snapshot());
  }
  @Test void noPictureIsReportedBeforeAnyQuestion(){
    var text= tmp.resolve("picture.txt");
    Util.write(text, "x");
    var unreadable= tmp.resolve("unreadable.png");
    var before= rig.snapshot();
    assertEquals("NoPicture fassoctest picture.txt is neither an SVG file nor a PNG file", refused(rig.fa(true), List.of(), List.of(new Objective(one, rig.program("editor"), text))));
    assertEquals("NoPicture fassoctest missing.png is not a file", refused(rig.fa(true), List.of(), List.of(new Objective(one, rig.program("editor"), tmp.resolve("missing.png")))));
    assertEquals("NoPicture fassoctest missing.svg is not a file", refused(rig.fa(true), List.of(), List.of(new Objective(one, rig.program("editor"), tmp.resolve("missing.svg")))));
    Util.write(unreadable, "not an image");
    assertEquals("NoPicture fassoctest unreadable.png is a PNG file that can not be read", refused(rig.fa(true), List.of(), List.of(new Objective(one, rig.program("editor"), unreadable))));
    assertEquals(List.of(), rig.asked);
    assertEquals(before, rig.snapshot());
  }
  @Test void anExtensionTwiceInOneCallIsABugOfTheCaller(){
    var o1= rig.objective(one, "editor", 1);
    var e= assertThrows(IllegalArgumentException.class, () -> rig.fa(true).setExtensions(familyId, List.of(o1), List.of(rig.objective(one, "viewer", 2))));
    assertEquals("The extension \"fassocone\" is twice in the Objectives or the Extensions of one call: a call names each extension at most once.", e.getMessage());
    assertThrows(IllegalArgumentException.class, () -> rig.fa(true).releaseExtensions(familyId, List.of(one, one)));
  }
  @Test void oneSettingOfTheDeskForTwoExtensionsIsNotAbleOnMacOsAndHoldsOnLinuxAndWindows(){
    if (!Rig.isMac()){
      if (Util.isLinux()){ Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-pair:*.fassocone\n50:text/x-pair:*.fassoctwo\n"); }
      var o= rig.objective(one, "editor", 1);
      var other= rig.opener(two);
      rig.fa(true).setExtensions(familyId, List.of(), List.of(o));
      assertEquals(List.of(o), rig.stored(familyId));
      assertEquals(Optional.of(o.program()), rig.opener(one));
      assertEquals(other, rig.opener(two));
      return;
    }
    rig.systemTypes.put(one.name(), new SystemType("com.example.both", Path.of("/Applications/Other.app")));
    rig.systemTypes.put(two.name(), new SystemType("com.example.both", Path.of("/Applications/Other.app")));
    rig.tags.put("com.example.both", List.of(one.name(), two.name()));
    var before= rig.snapshot();
    assertEquals("NotAble fassoctest [fassocone] [] [fassocone]", refused(rig.fa(true), List.of(), List.of(rig.objective(one, "editor", 1))));
    assertEquals(List.of(), rig.asked);
    assertEquals(before, rig.snapshot());
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(), List.of(o1, o2));
    assertEquals(List.of(List.of(o1, o2)), rig.asked);
    assertEquals(List.of(rig.iconAssociation(familyId, o1), rig.iconAssociation(familyId, o2)), rig.given(familyId));
  }
  @Test void aClickStartsTheProgramWithTheFile(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    if (Util.isWindows()){ Err.strCmp("[###]\""+o.program()+"\" \"%1\"[###]", Rig.reg("query", Rig.hkcu+"Classes\\fassoctest.fassocone\\shell\\open\\command", "/ve")); return; }
    if (Rig.isMac()){
      var bundle= rig.registered.getLast();
      assertEquals("#!/bin/sh\nexec '"+o.program()+"' OpenedByDesk\n", Util.of(() -> Files.readString(bundle.resolve("Contents/MacOS/fassoctest"))));
      return;
    }
    assertEquals(List.of("[/tmp/x y.fassocone]"), rig.launched(rig.entry(familyId, o.program()), "/tmp/x y.fassocone"));
  }
  @Test void aProgramWhosePathHoldsTheSignsOfTheArgumentsOfTheDesk(){
    if (Util.isWindows()){ fail("check on Windows: a program whose path holds %1, %L and %*; setExtensions, then a double click starts that program with the clicked file"); }
    var o= new Objective(one, rig.executable(rig.root.resolve("programs/a%1b%Lc%*d")), rig.picture(1));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(List.of(o), rig.stored(familyId));
    if (Util.isLinux()){ assertEquals(List.of("[/tmp/a.fassocone]"), rig.launched(rig.entry(familyId, o.program()), "/tmp/a.fassocone")); }
  }
  @Test void aProgramAndAPictureWhosePathsAreNotUnicode(){
    if (Util.isWindows()){ fail("check on Windows: a program and a picture whose file names are not valid UTF-16; setExtensions, a double click, the icon, releaseExtensions and eradicateAll"); }
    if (Rig.isMac()){ fail("check on macOS: whether a file system of macOS keeps a file name that is not valid UTF-8; if it does, setExtensions, a double click, the icon, releaseExtensions and eradicateAll"); }
    var before= rig.snapshot();
    var program= rig.executable(rig.raw("programs/ed%FFitor"));
    var picture= rig.raw("pictures/p%FE.png");
    Util.write(picture, Rig.png(0x445566, 64));
    var o= new Objective(one, program, picture);
    var o2= new Objective(two, o.program(), picture);
    rig.fa(true).setExtensions(familyId, List.of(o, o2), List.of());
    assertEquals(List.of(o, o2), rig.stored(familyId));
    if (Util.isLinux()){ assertEquals(List.of("[/tmp/a.fassocone]"), rig.launched(rig.entry(familyId, program), "/tmp/a.fassocone")); }
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(List.of(o2), rig.stored(familyId));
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
    if (Util.isWindows()){ rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\"+familyId.name()+"."+o.extension().name()+"\\shell\\open\\command", "", "not a program")); return; }
    var e= Rig.isMac() ? MacAssociations.own().resolve(familyId.name()+"_"+Util.hash(Util.bytes(o.program()))+".app/Contents/Resources/objectives.txt") : rig.entry(familyId, o.program());
    var program= Rig.isMac() ? "program .*" : "X-FileAssociations-Program=.*";
    Util.write(e, Util.of(() -> Files.readString(e)).replaceFirst(program, Rig.isMac() ? "program 41" : "X-FileAssociations-Program=41"));
  }
  @Test void storedDataOfTheFamilyIdThatCanNotBeReadLeavesWithTheReleaseOfItsExtension(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    rig.fa(true).setExtensions(familyId, List.of(o2), List.of());
    var expected= rig.snapshot();
    rig.fa(true).eradicateAll(familyId);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    unreadable(o1);
    assertEquals(List.of(o2), rig.stored(familyId));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(expected, rig.snapshot());
  }
  @Test void storedDataEditedByHandEndsNoCallWithAnError(){
    if (Util.isWindows()){ fail("check on Windows: the stored program of an Objective of F changed by hand to the program of another Objective; then associations, setExtensions and eradicateAll end with no error and eradicateAll gives back the desk"); }
    var before= rig.snapshot();
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1), List.of());
    var stored= Rig.isMac() ? MacAssociations.own().resolve("fassoctest_"+Util.hash(Util.bytes(o1.program()))+".app/Contents/Resources/objectives.txt") : rig.entry(familyId, o1.program());
    var text= Util.of(() -> Files.readString(stored)).replace(Util.hex(o1.program()), Util.hex(o2.program()));
    var last= text.strip().lines().reduce((a, b) -> b).orElseThrow();
    Util.write(stored, text+last+"\n");
    rig.given(familyId);
    rig.fa(true).setExtensions(familyId, List.of(o1), List.of());
    rig.fa(true).eradicateAll(familyId);
    assertEquals(before, rig.snapshot());
  }
  @Test void setThenReleaseGivesBackTheDesk(){
    if (Rig.isMac()){ fail("check on macOS: the Story of setThenReleaseGivesBackTheDesk is //unsure on macOS; check it on a Mac, then write here what this test checks"); }
    var before= rig.snapshot();
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(before, rig.snapshot());
  }
  @Test void setThenEradicateAllGivesBackTheDesk(){
    if (Rig.isMac()){ fail("check on macOS: the Story of setThenEradicateAllGivesBackTheDesk is //unsure on macOS; check it on a Mac, then write here what this test checks"); }
    var before= rig.snapshot();
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1), rig.objective(two, "viewer", 2)), List.of());
    assertEquals(2, rig.stored(familyId).size());
    rig.fa(true).eradicateAll(familyId);
    assertEquals(before, rig.snapshot());
    assertEquals(List.of(), rig.stored(familyId));
  }
  @Test void aChoiceOfThePersonComesBackOnLinuxAndIsGoneElsewhere(){
    rig.chosen(one, "otherProgram");
    var before= rig.snapshot();
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(List.of(o), rig.stored(familyId));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    if (Util.isLinux()){ assertEquals(before, rig.snapshot()); return; }
    if (Util.isWindows()){ assertEquals(Optional.empty(), rig.opener(one)); assertEquals("", Rig.reg("query", Rig.fileExts+".fassocone\\UserChoice")); return; }
    fail("check on macOS: after the release, a double click on a file .fassocone makes the desk ask which program to start; write here what this test can check of that");
  }
  @Test void aChoiceOfThePersonComesBackOnLinuxAndIsGoneElsewhereAfterEradicateAll(){
    rig.chosen(one, "otherProgram");
    var before= rig.snapshot();
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    rig.fa(true).eradicateAll(familyId);
    if (Util.isLinux()){ assertEquals(before, rig.snapshot()); return; }
    if (Util.isWindows()){ assertEquals(Optional.empty(), rig.opener(one)); assertEquals("", Rig.reg("query", Rig.fileExts+".fassocone\\UserChoice")); return; }
    fail("check on macOS: after eradicateAll, a double click on a file .fassocone makes the desk ask which program to start; write here what this test can check of that");
  }
  @Test void anotherProgramThatOpensTheExtensionOpensItAgainAfterTheRelease(){
    if (Util.isWindows()){ fail("check on Windows: the Story of anotherProgramThatOpensTheExtensionOpensItAgainAfterTheRelease is //unsure on Windows and macOS; check it on Windows, then write here what this test checks"); }
    if (Rig.isMac()){ fail("check on macOS: the Story of anotherProgramThatOpensTheExtensionOpensItAgainAfterTheRelease is //unsure on Windows and macOS; check it on a Mac, then write here what this test checks"); }
    rig.opened(one, "otherProgram");
    var before= rig.snapshot();
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(before, rig.snapshot());
  }
  @Test void aReleaseOfTheSecondFamilyIdForTheSameExtensionGivesTheExtensionBackToTheFirst(){
    if (Util.isWindows()){ fail("check on Windows: the Story of two FamilyIds for the same extension is //unsure on Windows and macOS; check it on Windows, then write here what this test checks"); }
    if (Rig.isMac()){ fail("check on macOS: the Story of two FamilyIds for the same extension is //unsure on Windows and macOS; check it on a Mac, then write here what this test checks"); }
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(Optional.of(o.program()), rig.opener(one));
    var other= rig.objective(one, "viewer", 2);
    rig.fa(true).setExtensions(otherFamilyId, List.of(), List.of(other));
    assertEquals(List.of(List.of(other)), rig.asked);
    assertEquals(Optional.of(other.program()), rig.opener(one));
    rig.fa(true).releaseExtensions(otherFamilyId, List.of(one));
    assertEquals(List.of(rig.iconAssociation(familyId, o)), rig.given(familyId));
    assertEquals(Optional.of(o.program()), rig.opener(one));
  }
  @Test void aReleaseGivesBackTheAssociationThatAnotherNameKeepsForTheSameProgram(){
    if (Util.isWindows()){ fail("check on Windows: the Story of a release that gives back the association that another name keeps for the program is //unsure on Windows and macOS; check it on Windows, then write here what this test checks"); }
    if (Rig.isMac()){ fail("check on macOS: the Story of a release that gives back the association that another name keeps for the program is //unsure on Windows and macOS; check it on a Mac, then write here what this test checks"); }
    var kept= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(otherFamilyId, List.of(kept), List.of());
    var before= rig.snapshot();
    var o= rig.objective(one, "editor", 2);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(List.of(rig.iconAssociation(familyId, o)), rig.given(familyId));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(List.of(rig.iconAssociation(otherFamilyId, kept)), rig.given(otherFamilyId));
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
    assertEquals(before, rig.snapshot());
    if (Util.isWindows()){ Rig.reg("delete", Rig.hkcu+"Classes\\.fassocone", "/f"); }
    if (Rig.isMac()){ Rig.unpick("otherProgram"); }
  }
  @Test void onMacOsAReleaseIsBlockedOnlyByATypeThatTheFamilyIdKeeps(){
    if (!Rig.isMac()){ return; }
    var both= new SystemType("com.example.both", Path.of("/Applications/Other.app"));
    rig.systemTypes.put(one.name(), both);
    rig.systemTypes.put(two.name(), both);
    rig.tags.put("com.example.both", List.of(one.name(), two.name()));
    rig.fa(true).setExtensions(otherFamilyId, List.of(rig.objective(one, "editor", 1), rig.objective(two, "editor", 1)), List.of());
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    assertEquals(List.of("fassocone", "fassoctwo"), rig.given(otherFamilyId).stream().map(IconAssociation::extension).toList());
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(List.of(), rig.stored(familyId));
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1), rig.objective(two, "editor", 1)), List.of());
    var before= rig.snapshot();
    assertEquals("NotAble fassoctest [fassocone] [] [fassocone]", assertThrows(IllegalStateException.class, () -> rig.fa(true).releaseExtensions(familyId, List.of(one))).getMessage());
    assertEquals(before, rig.snapshot());
  }
  @Test void onMacOsABundleWithADamagedProgramLineLosesOnlyTheReleasedExtension(){
    if (!Rig.isMac()){ return; }
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    unreadable(o1);
    var bundle= MacAssociations.own().resolve(familyId.name()+"_"+Util.hash(Util.bytes(o1.program()))+".app");
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    var lines= MacAssociations.objectiveLines(bundle);
    assertEquals(List.of(false, true), List.of(lines.stream().anyMatch(l -> l.startsWith("fassocone ")), lines.stream().anyMatch(l -> l.startsWith("fassoctwo "))));
    var plist= Util.of(() -> Files.readString(bundle.resolve("Contents/Info.plist")));
    assertEquals(List.of(false, true), List.of(plist.contains("fassocone"), plist.contains("fassoctwo")));
    assertTrue(Files.exists(bundle.resolve("Contents/MacOS/"+familyId.name())));
  }
  @Test void onMacOsAHandlerWithAValueThatIsNoStringOrAVeryLongStringBreaksNoCall(){
    if (!Rig.isMac()){ return; }
    Rig.defaults("write", Rig.domain(), "LSHandlers", "-array-add", "<dict><key>LSHandlerContentTag</key><integer>3</integer><key>LSHandlerContentTagClass</key><string>public.filename-extension</string><key>LSHandlerRoleAll</key><string>fassoctest.0123456789abcdef</string></dict>");
    Rig.defaults("write", Rig.domain(), "LSHandlers", "-array-add", "<dict><key>LSHandlerContentType</key><string>"+"a".repeat(5000)+"</string><key>LSHandlerRoleAll</key><string>Other</string></dict>");
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(List.of(o), rig.stored(familyId));
    rig.fa(true).eradicateAll(familyId);
    assertFalse(Rig.defaults("read", Rig.domain(), "LSHandlers").contains("fassoctest."));
    Rig.unpick("Other");
  }
  @Test void onMacOsARoleViewerOfTheFamilyIdLeavesWithEradicateAll(){
    if (!Rig.isMac()){ return; }
    Rig.defaults("write", Rig.domain(), "LSHandlers", "-array-add", "<dict><key>LSHandlerContentType</key><string>fassoctest.fassocone</string><key>LSHandlerRoleViewer</key><string>fassoctest.0123456789abcdef</string></dict>");
    rig.fa(true).eradicateAll(familyId);
    assertFalse(Rig.defaults("read", Rig.domain(), "LSHandlers").contains("fassoctest."));
  }
  @Test void aProgIdOfTheFamilyIdForTheMachineWithAnExtensionThatIsNotAnExtensionIsNamedByNotAble(){
    if (!Util.isWindows()){ return; }
    fail("check on Windows, as an administrator: write HKEY_LOCAL_MACHINE\\Software\\Classes\\fassoctest.tar.gz, and in another run HKEY_LOCAL_MACHINE\\Software\\Classes\\.fassocthree with the default fassoctest.tar.gz; in each, eradicateAll must end with NotAble with the blocked extension tar.gz and change nothing");
  }
  @Test void onWindowsAProgIdOfTheFamilyIdWithAnExtensionThatHoldsADotLeavesWithEradicateAll(){
    if (!Util.isWindows()){ return; }
    rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\fassoctest.tar.gz\\shell\\open\\command", "", "x"));
    rig.fa(true).eradicateAll(familyId);
    assertEquals("", Rig.reg("query", Rig.hkcu+"Classes\\fassoctest.tar.gz"));
  }
  @Test void onWindowsOrMacOsAnAssociationWithoutItsIconFileIsNotInEffect(){
    if (Util.isLinux()){ return; }
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var icons= Util.isWindows() ? Path.of(System.getenv("LOCALAPPDATA"), "fileassociations") : Rig.macOwn();
    Util.tree(icons).stream().filter(p -> p.getFileName().toString().matches("(fassoctest_)?[0-9a-f]{16}[.](ico|icns)")).forEach(p -> Util.ofV(() -> Files.delete(p)));
    assertEquals(List.of(), rig.given(familyId));
  }
  @Test void onWindowsOrMacOsAnOrphanOfTheFamilyIdLeavesOnlyWithEradicateAll(){
    if (Util.isLinux()){ return; }
    var orphan= Util.isWindows() ? Path.of(System.getenv("LOCALAPPDATA"), "fileassociations", "fassoctest_0000000000000000.ico") : Rig.macOwn().resolve("fassoctest_0000000000000000.app/Contents/Resources/objectives.txt");
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    Util.write(orphan, Util.isWindows() ? "x" : "program 2f61\n");
    rig.fa(true).releaseExtensions(familyId, List.of(two));
    assertTrue(Files.exists(orphan));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertTrue(Files.exists(orphan));
    rig.fa(true).eradicateAll(familyId);
    assertFalse(Files.exists(orphan));
  }
  @Test void onWindowsSavedValuesAndDefaultsThatNameTheFamilyIdLeaveWithIt(){
    if (!Util.isWindows()){ return; }
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o, rig.objective(two, "viewer", 2)), List.of());
    rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\fassoctest.fassocone", "FileAssociationsPrevious", "fassoctest.fassoctwo"));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(Optional.empty(), WindowsAssociations.choice(".fassocone"));
    Rig.reg("add", Rig.hkcu+"Classes\\.fassocthree", "/ve", "/t", "REG_EXPAND_SZ", "/d", "fassoctest.fassocthree", "/f");
    rig.fa(true).eradicateAll(familyId);
    assertEquals(Optional.empty(), WindowsAssociations.choice(".fassocone"));
    assertEquals("", Rig.reg("query", Rig.hkcu+"Classes\\.fassocthree"));
  }
  @Test void onMacOsALineOfAnExtensionThatIsNotAnExtensionStaysWithAReleaseAndLeavesWithEradicateAll(){
    if (!Rig.isMac()){ return; }
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var bundle= MacAssociations.own().resolve(familyId.name()+"_"+Util.hash(Util.bytes(o.program()))+".app");
    var file= bundle.resolve("Contents/Resources/objectives.txt");
    Util.write(file, Util.of(() -> Files.readString(file))+"tar.gz fassoctest.tar.gz 0123456789abcdef.icns 2f61\n");
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertTrue(MacAssociations.objectiveLines(bundle).contains("tar.gz fassoctest.tar.gz 0123456789abcdef.icns 2f61"));
    rig.fa(true).eradicateAll(familyId);
    assertFalse(Files.exists(bundle));
  }
  @Test void onMacOsAListOfHandlersThatIsNoArrayIsAFileThatCanNotBeWritten(){
    if (!Rig.isMac()){ return; }
    Rig.defaults("write", Rig.domain(), "LSHandlers", "-string", "x");
    try{ assertEquals("NotAble fassoctest [fassocone] ["+Rig.choicesFile()+"] []", refused(rig.fa(true), List.of(rig.objective(one, "editor", 1)), List.of())); }
    finally{ Rig.defaults("delete", Rig.domain(), "LSHandlers"); }
  }
  @Test void onMacOsAnElementThatIsNoDictionaryIsSkipped(){
    if (!Rig.isMac()){ return; }
    Rig.defaults("write", Rig.domain(), "LSHandlers", "-array-add", "x");
    Rig.defaults("write", Rig.domain(), "LSHandlers", "-array-add", "<dict><key>LSHandlerContentType</key><string>fassoctest.fassocone</string><key>LSHandlerRoleAll</key><string>fassoctest.0123456789abcdef</string></dict>");
    rig.fa(true).eradicateAll(familyId);
    var left= Rig.defaults("read", Rig.domain(), "LSHandlers");
    assertFalse(left.contains("fassoctest."));
    assertTrue(left.contains("x"));
    Rig.defaults("delete", Rig.domain(), "LSHandlers");
  }
  @Test void onMacOsASavedHandlerOfABundleOfTheShapeOfTheLibraryThatDoesNotExistIsNotPutBack(){
    if (!Rig.isMac()){ return; }
    Util.ofV(() -> Files.createDirectories(Rig.macOwn()));
    var saved= Rig.macOwn().resolve("fassoctest_previous");
    Rig.defaults("write", saved.toString(), "LSHandlers", "-array-add", "<dict><key>LSHandlerContentType</key><string>com.example.x</string><key>LSHandlerRoleAll</key><string>fassocother.0123456789abcdef</string></dict>");
    var other= rig.objective(two, "viewer", 2);
    rig.fa(true).setExtensions(otherFamilyId, List.of(other), List.of());
    var existing= "fassocother."+Util.hash(Util.bytes(other.program()));
    Rig.defaults("write", saved.toString(), "LSHandlers", "-array-add", "<dict><key>LSHandlerContentType</key><string>com.example.y</string><key>LSHandlerRoleAll</key><string>"+existing+"</string></dict>");
    rig.fa(true).eradicateAll(familyId);
    var left= Rig.defaults("read", Rig.domain(), "LSHandlers");
    assertFalse(left.contains("fassocother.0123456789abcdef"));
    assertTrue(left.contains("com.example.y"));
  }
  @Test void onMacOsSetExtensionsOnABundleWithADamagedProgramLineKeepsTheOtherLines(){
    if (!Rig.isMac()){ return; }
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    unreadable(o1);
    rig.fa(true).setExtensions(familyId, List.of(o1), List.of());
    var bundle= MacAssociations.own().resolve(familyId.name()+"_"+Util.hash(Util.bytes(o1.program()))+".app");
    assertTrue(MacAssociations.objectiveLines(bundle).stream().anyMatch(l -> l.startsWith("fassoctwo ")));
    assertEquals(List.of(o1, o2), rig.stored(familyId));
  }
  @Test void anObjectiveSetAgainWithAReplacedPictureHoldsForTheFamilyIdWhoseIconTheScreenShows(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(otherFamilyId, List.of(o), List.of());
    Util.write(o.picture(), Rig.png(2, 64));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(List.of(rig.iconAssociation(familyId, o)), rig.given(familyId));
    assertEquals(List.of(), rig.given(otherFamilyId));
  }
  private Path macBundle(Objective o){ return MacAssociations.own().resolve(familyId.name()+"_"+Util.hash(Util.bytes(o.program()))+".app"); }
  @Test void onMacOsALauncherThatIsNotExecutableIsNotInEffect(){
    if (!Rig.isMac()){ return; }
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertTrue(macBundle(o).resolve("Contents/MacOS/"+familyId.name()).toFile().setExecutable(false));
    assertEquals(List.of(), rig.given(familyId));
  }
  @Test void onMacOsAnInfoPlistThatIsMissingDoesNotParseOrNamesAnotherExecutableIsNotInEffect(){
    if (!Rig.isMac()){ return; }
    var o= rig.objective(one, "editor", 1);
    var plist= macBundle(o).resolve("Contents/Info.plist");
    for (var damage : List.<Runnable>of(() -> Util.ofV(() -> Files.delete(plist)), () -> Util.write(plist, Util.of(() -> Files.readString(plist)).replace("</dict></plist>", "")), () -> Util.write(plist, Util.of(() -> Files.readString(plist)).replace("<key>CFBundleExecutable</key><string>fassoctest</string>", "<key>CFBundleExecutable</key><string>other</string>")))){
      rig.fa(true).setExtensions(familyId, List.of(o), List.of());
      assertEquals(List.of(rig.iconAssociation(familyId, o)), rig.given(familyId));
      damage.run();
      assertEquals(List.of(), rig.given(familyId));
    }
  }
  @Test void onMacOsALineEditedByHandKeepsTheInfoPlistXmlAndItsBytes(){
    if (!Rig.isMac()){ return; }
    var o1= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o1, rig.objective(two, "editor", 2)), List.of());
    var file= macBundle(o1).resolve("Contents/Resources/objectives.txt");
    var line= ("a&\u00e9 fassoctest.a&\u00e9 0123456789abcdef.icns 2f61\n").getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
    var text= Util.content(file);
    var edited= Arrays.copyOf(text, text.length + line.length);
    System.arraycopy(line, 0, edited, text.length, line.length);
    Util.write(file, edited);
    assertEquals(List.of(rig.iconAssociation(familyId, o1), rig.iconAssociation(familyId, rig.objective(two, "editor", 2))), rig.given(familyId));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    var kept= Util.content(file);
    assertTrue(new String(kept, java.nio.charset.StandardCharsets.ISO_8859_1).contains(new String(line, java.nio.charset.StandardCharsets.ISO_8859_1)));
    var plist= macBundle(o1).resolve("Contents/Info.plist");
    Err.strCmp("[###]fassoctest.a&amp;\u00e9[###]", Util.of(() -> Files.readString(plist)));
    assertEquals(0, Util.of(new ProcessBuilder("plutil", "-lint", plist.toString())::start).onExit().join().exitValue());
  }
  private void declaredOnlyByInfoPlist(String plist){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Util.ofV(() -> Files.delete(macBundle(o).resolve("Contents/Resources/objectives.txt")));
    var file= macBundle(o).resolve("Contents/Info.plist");
    if (plist.isEmpty()){ assertEquals(0, Util.of(new ProcessBuilder("plutil", "-convert", "binary1", file.toString())::start).onExit().join().exitValue()); }
    else{ Util.write(file, "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<plist version=\"1.0\"><dict>"+plist+"</dict></plist>\n"); }
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertFalse(Files.exists(macBundle(o)));
  }
  @Test void onMacOsABinaryInfoPlistDeclaresItsExtensions(){ if (Rig.isMac()){ declaredOnlyByInfoPlist(""); } }
  @Test void onMacOsAnExtensionGivenAsAStringInInfoPlistIsDeclared(){ if (Rig.isMac()){ declaredOnlyByInfoPlist("<key>UTExportedTypeDeclarations</key><array><dict><key>UTTypeTagSpecification</key><dict><key>public.filename-extension</key><string>fassocone</string></dict></dict></array>"); } }
  @Test void onMacOsAnImportedTypeInInfoPlistIsDeclared(){ if (Rig.isMac()){ declaredOnlyByInfoPlist("<key>UTImportedTypeDeclarations</key><array><dict><key>UTTypeTagSpecification</key><dict><key>public.filename-extension</key><array><string>fassocone</string></array></dict></dict></array>"); } }
  @Test void onMacOsTheExtensionsOfTheDocumentTypesInInfoPlistAreDeclared(){ if (Rig.isMac()){ declaredOnlyByInfoPlist("<key>CFBundleDocumentTypes</key><array><dict><key>CFBundleTypeExtensions</key><array><string>fassocone</string></array></dict></array>"); } }
  @Test void onMacOsABundleWhoseInfoPlistDeclaresMoreThanItsLinesIsRemovedOrNotAble(){
    if (!Rig.isMac()){ return; }
    var o1= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o1), List.of());
    Util.ofV(() -> Files.delete(macBundle(o1).resolve("Contents/Resources/objectives.txt")));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertFalse(Files.exists(macBundle(o1)));
    rig.fa(true).setExtensions(familyId, List.of(o1, rig.objective(two, "editor", 2)), List.of());
    var file= macBundle(o1).resolve("Contents/Resources/objectives.txt");
    Util.write(file, Util.of(() -> Files.readString(file)).replaceAll("(?m)^fassoctwo .*\n", ""));
    assertEquals(List.of(rig.iconAssociation(familyId, o1)), rig.given(familyId));
    var refreshes= refreshes();
    rig.fa(true).setExtensions(familyId, List.of(o1), List.of());
    assertEquals(refreshes, refreshes());
    assertEquals("NotAble fassoctest [fassocone] [] [fassocone]", assertThrows(IllegalStateException.class, () -> rig.fa(true).releaseExtensions(familyId, List.of(one))).getMessage());
    Err.strCmp("NotAble fassoctest [fassocthree] [] [fassocthree]", refused(rig.fa(true), List.of(rig.objective(three, "editor", 3)), List.of()));
  }
  @Test void onMacOsASavedEntryWithNoTypeIsNotPutBack(){
    if (!Rig.isMac()){ return; }
    Util.ofV(() -> Files.createDirectories(Rig.macOwn()));
    Rig.defaults("write", Rig.macOwn().resolve("fassoctest_previous").toString(), "LSHandlers", "-array-add", "<dict><key>LSHandlerRoleAll</key><string>Other</string></dict>");
    rig.fa(true).eradicateAll(familyId);
    assertFalse(Rig.defaults("read", Rig.domain(), "LSHandlers").contains("Other"));
  }
  @Test void onWindowsTheToastOfALongerProgIdStaysWhenAShorterOneLeaves(){
    if (!Util.isWindows()){ return; }
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    Rig.reg("add", Rig.toasts, "/v", "fassoctest.fassocone_b_.fassocone_b", "/t", "REG_DWORD", "/d", "0", "/f");
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    Err.strCmp("[###]fassoctest.fassocone_b_.fassocone_b[###]", Rig.reg("query", Rig.toasts, "/v", "fassoctest.fassocone_b_.fassocone_b"));
    Rig.reg("delete", Rig.toasts, "/v", "fassoctest.fassocone_b_.fassocone_b", "/f");
  }
  @Test void associationsAreOrderedByFamilyId(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    rig.fa(true).setExtensions(otherFamilyId, List.of(rig.objective(two, "viewer", 2)), List.of());
    var names= rig.fa(true).associations().stream().map(a -> a.familyId().name()).filter(n -> n.equals(familyId.name()) || n.equals(otherFamilyId.name())).toList();
    assertEquals(List.of("fassocother", "fassoctest"), names);
  }
  @Test void onWindowsOrMacOsAWinnerWhoseCommandDoesNotStartTheProgramWithTheFileIsNoEffectOfTheFamilyId(){
    if (Util.isLinux()){ return; }
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    if (Util.isWindows()){
      var key= Rig.hkcu+"Classes\\fassocother.fassocone";
      var own= Rig.hkcu+"Classes\\fassoctest.fassocone";
      rig.importReg(Rig.regKey(key, "FileAssociationsPicture", Util.hex(o.picture()))+Rig.regKey(key+"\\DefaultIcon", "", WindowsAssociations.value(own+"\\DefaultIcon", "").orElseThrow())+Rig.regKey(key+"\\shell\\open\\command", "", "\""+o.program()+"\"")+Rig.regKey(Rig.hkcu+"Classes\\.fassocone", "", "fassocother.fassocone"));
    }
    else{
      var copy= Rig.macOwn().resolve("fassocother_"+Util.hash(Util.bytes(o.program()))+".app");
      Util.tree(macBundle(o)).stream().filter(p -> Files.isRegularFile(p) && !p.getParent().getFileName().toString().equals("MacOS")).forEach(p -> Util.write(copy.resolve(macBundle(o).relativize(p)), new String(Util.content(p), java.nio.charset.StandardCharsets.ISO_8859_1).replace("fassoctest", "fassocother").getBytes(java.nio.charset.StandardCharsets.ISO_8859_1)));
      Util.write(copy.resolve("Contents/MacOS/fassocother"), Util.launcher(o.program(), ""));
      assertTrue(copy.resolve("Contents/MacOS/fassocother").toFile().setExecutable(true));
      rig.registered.add(copy);
      Rig.pick(rig.typeOf(one), "fassocother."+Util.hash(Util.bytes(o.program())));
    }
    assertEquals(List.of(), rig.given(familyId));
  }
  @Test void onWindowsAReleaseKeepsTheKeysOfOtherExtensionsAndRemovesEveryChoiceOfTheFamilyIdForItsExtensions(){
    if (!Util.isWindows()){ return; }
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1), rig.objective(two, "viewer", 2)), List.of());
    rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\.fassocthree", "", "fassoctest.fassocone")+"\r\n["+Rig.hkcu+"Classes\\.fassocthree\\OpenWithProgids]\r\n"+"\r\n["+Rig.hkcu+"Classes\\.fassocthree\\OpenWithProgids\\sub]\r\n"+Rig.regKey(Rig.hkcu+"Classes\\.fassocfour", "", "fassoctest.fassocone")+"\r\n["+Rig.hkcu+"Classes\\.fassocfour\\OpenWithProgids]\r\n");
    rig.importReg(Rig.regKey(Rig.fileExts+".fassocone\\UserChoice", "ProgId", "fassoctest.fassoctwo"));
    rig.fa(true).releaseExtensions(familyId, List.of(two));
    var notified= rig.shellNotified.size();
    rig.fa(true).releaseExtensions(familyId, List.of(two));
    assertEquals(notified, rig.shellNotified.size());
    Err.strCmp("[###]fassoctest.fassoctwo[###]", Rig.reg("query", Rig.fileExts+".fassocone\\UserChoice"));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals("", Rig.reg("query", Rig.fileExts+".fassocone\\UserChoice"));
    Err.strCmp("[###]OpenWithProgids[###]", Rig.reg("query", Rig.hkcu+"Classes\\.fassocthree", "/s"));
    Err.strCmp("[###]OpenWithProgids[###]", Rig.reg("query", Rig.hkcu+"Classes\\.fassocfour", "/s"));
  }
  @Test void onWindowsOrMacOsAPlaceThatCanNotBeWrittenIsNotAble(){
    if (Util.isLinux()){ return; }
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var place= Util.isWindows() ? Util.entries(Path.of(System.getenv("LOCALAPPDATA"), "fileassociations")).stream().filter(p -> p.getFileName().toString().startsWith("fassoctest_")).findFirst().orElseThrow() : Rig.macOwn();
    var before= rig.snapshot();
    rig.asked.clear();
    Rig.withReadOnly(place, () -> {
      Err.strCmp("NotAble fassoctest [fassocone] [[###]"+place+"[###]] []", refused(rig.fa(true), List.of(), List.of(rig.objective(one, "editor", 2))));
      Err.strCmp("NotAble fassoctest [fassocone] [[###]"+place+"[###]] []", assertThrows(IllegalStateException.class, () -> rig.fa(true).releaseExtensions(familyId, List.of(one))).getMessage());
      Err.strCmp("NotAble fassoctest [fassocone] [[###]"+place+"[###]] []", assertThrows(IllegalStateException.class, () -> rig.fa(true).eradicateAll(familyId)).getMessage());
    });
    assertEquals(List.of(), rig.asked);
    assertEquals(before, rig.snapshot());
  }
  @Test void aUserChoiceThatAloneNamesAProgIdOfTheFamilyIdLeavesWithEradicateAllOnWindows(){
    if (!Util.isWindows()){ return; }
    rig.chosen(one, familyId.name());
    rig.fa(true).eradicateAll(familyId);
    assertEquals("", Rig.reg("query", Rig.fileExts+".fassocone\\UserChoice"));
  }
  @Test void twoFamilyIdsSetInTurnHoldOneAssociationAtATime(){
    var before= rig.snapshot();
    var o= rig.objective(one, "editor", 1);
    var other= rig.objective(one, "viewer", 2);
    for (var i= 0; i < 6; i += 1){
      rig.fa(true).setExtensions(familyId, List.of(o), List.of());
      assertEquals(List.of(rig.iconAssociation(familyId, o)), rig.given(familyId));
      assertEquals(List.of(), rig.given(otherFamilyId));
      rig.fa(true).setExtensions(otherFamilyId, List.of(other), List.of());
      assertEquals(List.of(rig.iconAssociation(otherFamilyId, other)), rig.given(otherFamilyId));
      assertEquals(List.of(), rig.given(familyId));
    }
    assertEquals(List.of(o), rig.stored(familyId));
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
    assertEquals(List.of(rig.iconAssociation(otherFamilyId, kept), rig.iconAssociation(otherFamilyId, shared)), rig.given(otherFamilyId));
  }
  @Test void releasingOneOfTwoExtensionsOfOneProgramKeepsTheOther(){
    if (Rig.isMac()){ fail("check on macOS: the Story of releasingOneOfTwoExtensionsOfOneProgramKeepsTheOther is //unsure on macOS; check it on a Mac, then write here what this test checks"); }
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(List.of(rig.iconAssociation(familyId, o2)), rig.given(familyId));
    assertNotEquals(Optional.of(o1.program()), rig.opener(one));
    assertEquals(Optional.of(o2.program()), rig.opener(two));
  }
  @Test void twoProgramsOfOneFamilyIdLeaveWithEradicateAll(){
    if (Rig.isMac()){ fail("check on macOS: the Story of twoProgramsOfOneFamilyIdLeaveWithEradicateAll is //unsure on macOS; check it on a Mac, then write here what this test checks"); }
    var before= rig.snapshot();
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    assertEquals(List.of(o1, o2), rig.stored(familyId));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(before, rig.snapshot());
  }
  @Test void aReplacedPictureMakesSetExtensionsAskAgainAndStoreTheNewIcon(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(), List.of(o));
    Util.write(o.picture(), Rig.png(2, 64));
    assertEquals(List.of(o), rig.stored(familyId));
    rig.fa(true).setExtensions(familyId, List.of(), List.of(o));
    assertEquals(List.of(List.of(o), List.of(o)), rig.asked);
    assertTrue(Arrays.equals(Util.joined(FileAssociations.desk.madeIcon(rig.fa(true), o.picture()).orElseThrow()), FileAssociations.desk.icon(familyId, Kept.of(o))));
  }
  @Test void aPictureThatCanNotBeReadIsNoPicture(){
    if (Util.isWindows()){ fail("check on Windows: which picture file Windows does not let a program read; then write here a NoPicture that ends with can not be read for that file"); }
    var picture= rig.picture(0x123456);
    assertTrue(picture.toFile().setReadable(false));
    try{
      assertFalse(Files.isReadable(picture), "This test needs a user that the permission denies: run the tests as a normal user, not as root.");
      assertEquals("NoPicture fassoctest "+picture.getFileName()+" can not be read", refused(rig.fa(true), List.of(), List.of(new Objective(one, rig.program("editor"), picture))));
    }
    finally{ picture.toFile().setReadable(true); }
  }
  @Test void anSvgPictureTheLambdaCanNotConvertIsNoPicture(){
    var broken= rig.root.resolve("pictures/broken.svg");
    Util.write(broken, "<svg/>");
    assertEquals("NoPicture fassoctest broken.svg can not be turned into an icon", refused(rig.fa(true), List.of(), List.of(new Objective(one, rig.program("editor"), broken))));
    assertEquals(List.of(), rig.asked);
  }
  @Test void aPictureThatCanNotBeReadAnyMoreKeepsTheAssociationAndSetExtensionsEndsWithNoPicture(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Util.write(o.picture(), Arrays.copyOf(Rig.png(1, 64), 60));
    assertEquals(List.of(o), rig.stored(familyId));
    assertEquals("NoPicture fassoctest 1.png is a PNG file that can not be read", refused(rig.fa(true), List.of(o), List.of()));
  }
  @Test void associationsReadsNoPicture(){
    if (Util.isWindows()){ fail("check on Windows: an SVG picture that the person can not read any more; associations must end with the Objective and with no call of the lambdas"); }
    var o= new Objective(one, rig.program("editor"), rig.svg(0x123456));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertTrue(o.picture().toFile().setReadable(false));
    try{ assertEquals(List.of(o.program()), rig.fa(_ -> fail("no question")).associations().stream().filter(a -> a.familyId().equals(familyId)).map(IconAssociation::program).toList()); }
    finally{ o.picture().toFile().setReadable(true); }
  }
  @Test void associationsGivesEachAssociationInEffectWithTheIconMadeFromItsPicture(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    assertEquals(List.of(rig.iconAssociation(familyId, o1), rig.iconAssociation(familyId, o2)), rig.given(familyId));
    rig.fa(true).setExtensions(otherFamilyId, List.of(), List.of(rig.objective(two, "editor", 3)));
    assertEquals(List.of(rig.iconAssociation(familyId, o1)), rig.given(familyId));
  }
  private FamilyId givenFamilyId(Objective... objectives){
    rig.fa(true).setExtensions(Rig.longFamilyId, List.of(objectives), List.of());
    return rig.fa(true).associations().stream().map(IconAssociation::familyId).filter(f -> f.name().equals("fassoclongerthanthefactory")).findFirst().orElseThrow();
  }
  @Test void eradicateAllOfAFamilyIdThatAssociationsGivesLeavesNoAssociationOfThatFamilyId(){
    if (Util.isWindows()){ fail("check on Windows: the Story of eradicateAll of a FamilyId that fileAssociations$associations gives is //unsure on Windows and macOS; check it on Windows, then write here what this test checks"); }
    if (Rig.isMac()){ fail("check on macOS: the Story of eradicateAll of a FamilyId that fileAssociations$associations gives is //unsure on Windows and macOS; check it on a Mac, then write here what this test checks"); }
    var f= givenFamilyId(rig.objective(one, "editor", 1));
    rig.fa(true).eradicateAll(f);
    assertEquals(List.of(), rig.given(f));
  }
  @Test void setExtensionsOfAFamilyIdThatAssociationsGivesKeepsItsOtherAssociations(){
    if (Util.isWindows()){ fail("check on Windows: the Story of setExtensions of a FamilyId that fileAssociations$associations gives is //unsure on Windows and macOS; check it on Windows, then write here what this test checks"); }
    if (Rig.isMac()){ fail("check on macOS: the Story of setExtensions of a FamilyId that fileAssociations$associations gives is //unsure on Windows and macOS; check it on a Mac, then write here what this test checks"); }
    var o2= rig.objective(two, "editor", 2);
    var f= givenFamilyId(o2);
    var o1= rig.objective(one, "editor", 1);
    assertNotEquals(Optional.of(o1.program()), rig.opener(one));
    rig.fa(true).setExtensions(f, List.of(o1), List.of());
    assertEquals(List.of(rig.iconAssociation(f, o1), rig.iconAssociation(f, o2)), rig.given(f));
    assertEquals(Optional.of(o1.program()), rig.opener(one));
  }
  @Test void releaseExtensionsOfAFamilyIdThatAssociationsGivesKeepsItsOtherAssociations(){
    if (Util.isWindows()){ fail("check on Windows: the Story of releaseExtensions of a FamilyId that fileAssociations$associations gives is //unsure on Windows and macOS; check it on Windows, then write here what this test checks"); }
    if (Rig.isMac()){ fail("check on macOS: the Story of releaseExtensions of a FamilyId that fileAssociations$associations gives is //unsure on Windows and macOS; check it on a Mac, then write here what this test checks"); }
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    var f= givenFamilyId(o1, o2);
    rig.fa(true).releaseExtensions(f, List.of(one));
    assertEquals(List.of(rig.iconAssociation(f, o2)), rig.given(f));
  }
  @Test void twoThreadsOfOneProgramCallOneAfterTheOther() throws InterruptedException{
    var errors= new CopyOnWriteArrayList<Throwable>();
    var objectives= List.of(one, two).stream().map(e -> rig.objective(e, "editor", 1)).toList();
    var threads= objectives.stream().map(o -> new Thread(() -> rig.fa(true).setExtensions(familyId, List.of(o), List.of()))).toList();
    threads.forEach(t -> t.setUncaughtExceptionHandler((_, x) -> errors.add(x)));
    threads.forEach(Thread::start);
    for (var t : threads){ t.join(); }
    assertEquals(List.of(), errors);
    assertEquals(List.of(one, two), rig.stored(familyId).stream().map(Objective::extension).toList());
  }
  @Test void anSvgPictureIsMadeThroughTheLambdasOfTheCaller(){
    var o= new Objective(one, rig.program("editor"), rig.svg(0x123456));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(List.of(o), rig.stored(familyId));
  }
  @Test void aMovedExtensionLeavesTheEntryOfItsFormerProgram(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(one, "viewer", 1);
    rig.fa(true).setExtensions(familyId, List.of(o1, rig.objective(two, "editor", 2)), List.of());
    rig.fa(true).setExtensions(familyId, List.of(o2), List.of());
    assertEquals(List.of(o2, rig.objective(two, "editor", 2)), rig.stored(familyId));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(List.of(), rig.stored(familyId));
  }
  @Test void aDeletedBundleOnMacOsIsMadeAgainWithNoQuestion(){
    if (!Rig.isMac()){ return; }
    fail("check on macOS: the Story of the person deleting the bundle is //unsure; delete the bundle, then associations must not hold the Objective, and setExtensions must make the bundle again with no question");
  }
  @Test void theFirstOpeningOfAFileOnWindowsAsksNothing(){
    if (!Util.isWindows()){ return; }
    fail("check on Windows: the person never chose a program for .fassocone; after setExtensions, the first double click on a file .fassocone starts the program with no question");
  }
  @Test void aProtectedChoiceOnWindowsIsNotAble(){
    if (!Util.isWindows()){ return; }
    fail("check on Windows: deny the deletion of the key UserChoice of .fassocone; setExtensions must end with NotAble with the blocked extension fassocone, with no question and no change");
  }
  @Test void aReleaseTheDeskDoesNotAllowEndsWithNotAbleAndChangesNothing(){
    if (Util.isWindows()){ fail("check on Windows: deny the deletion of the key UserChoice of .fassocone that names the ProgId fassoctest.fassocone; releaseExtensions must end with NotAble with the blocked extension fassocone, and the desk must not change"); }
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var locked= Rig.isMac() ? Rig.macOwn() : rig.root.resolve("etc/mimeapps.list");
    if (Util.isLinux()){ Util.write(locked, "[Added Associations]\ntext/x-fassocone="+rig.entry(familyId, o.program()).getFileName()+";\n"); }
    var before= rig.snapshot();
    assertTrue(locked.toFile().setWritable(false));
    try{
      assertFalse(Files.isWritable(locked), "This test needs a user that the permission denies: run the tests as a normal user, not as root.");
      var e= assertThrows(IllegalStateException.class, () -> rig.fa(true).releaseExtensions(familyId, List.of(one)));
      Err.strCmp("NotAble fassoctest [fassocone] [[###]"+locked+"[###]] []", e.getMessage());
    }
    finally{ locked.toFile().setWritable(true); }
    assertEquals(before, rig.snapshot());
    assertEquals(List.of(o), rig.stored(familyId));
  }
  private Path readOnlyPlace(){
    if (Util.isWindows()){
      var p= Path.of(System.getenv("LOCALAPPDATA"), "fileassociations", "fassocother_0000000000000000.ico");
      Util.write(p, "x");
      return p;
    }
    var p= Rig.isMac() ? Rig.macOwn() : rig.root.resolve("home/applications");
    Util.ofV(() -> Files.createDirectories(p));
    return p;
  }
  @Test void associationsWaitsForTheLock() throws Exception{
    var held= new java.util.concurrent.CountDownLatch(1);
    var release= new java.util.concurrent.CountDownLatch(1);
    var holder= new Thread(() -> FileAssociations.locked(() -> { held.countDown(); try{ return release.await(30, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException e){ throw new Error(e); } }));
    holder.start();
    held.await();
    var reader= new Thread(() -> rig.fa(true).associations());
    reader.start();
    reader.join(500);
    assertTrue(reader.isAlive());
    release.countDown();
    reader.join();
    holder.join();
  }
  @Test void aFolderIsNoProgram(){
    var folder= tmp.resolve("programs/folder");
    Util.ofV(() -> Files.createDirectories(folder));
    assertEquals("NoProgram fassoctest "+folder, refused(rig.fa(true), List.of(new Objective(one, folder, rig.picture(1))), List.of()));
  }
  @Test void settingWhatHoldsEndsWithDoneAlsoWhereTheDeskCanNotBeWritten(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var refreshes= refreshes();
    var place= Util.isWindows() ? Util.entries(Path.of(System.getenv("LOCALAPPDATA"), "fileassociations")).stream().filter(p -> p.getFileName().toString().startsWith("fassoctest_")).findFirst().orElseThrow() : readOnlyPlace();
    Rig.withReadOnly(place, () -> rig.fa(true).setExtensions(familyId, List.of(o), List.of()));
    assertEquals(refreshes, refreshes());
  }
  private void released(){
    rig.fa(true).releaseExtensions(familyId, List.of(one, three));
    rig.fa(true).eradicateAll(familyId);
  }
  @Test void releasingWhatIsNotThereChangesNothingAndRefreshesNothing(){
    var place= readOnlyPlace();
    var before= rig.snapshot();
    Rig.withReadOnly(place, this::released);
    assertEquals(before, rig.snapshot());
    assertEquals(0, refreshes());
  }
  @Test void aReleaseOfExtensionsWithNoAssociationOfTheProgramsChangesNothingAndRefreshesNothing(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    var place= Util.isWindows() ? Util.entries(Path.of(System.getenv("LOCALAPPDATA"), "fileassociations")).getFirst() : readOnlyPlace();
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
    Util.ofV(() -> Files.delete(o.picture()));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(List.of(), rig.stored(familyId));
    assertNotEquals(Optional.of(o.program()), rig.opener(one));
    assertEquals(before, rig.snapshot());
  }
  @Test void aReplacedPictureThenReleaseExtensionsRemovesTheAssociation(){
    var o= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 2);
    rig.fa(true).setExtensions(familyId, List.of(o, o2), List.of());
    Util.write(o.picture(), Rig.png(3, 64));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(List.of(o2), rig.stored(familyId));
    assertNotEquals(Optional.of(o.program()), rig.opener(one));
  }
  @Test void dataOfTheFamilyIdInAPlaceThatOnlyAnAdministratorCanChangeIsNotAble(){
    if (Util.isWindows()){ fail("check on Windows, as an administrator: write HKEY_LOCAL_MACHINE\\Software\\Classes\\fassoctest.fassocone with a command, and in another run HKEY_LOCAL_MACHINE\\Software\\Classes\\.fassocthree with the default fassoctest.fassocone, and in a third run a value fassoctest.fassocone in HKEY_LOCAL_MACHINE\\Software\\Classes\\.fassocthree\\OpenWithProgids; in each, releaseExtensions of fassocone and eradicateAll must end with NotAble with the blocked extension fassocone and change nothing, and releaseExtensions of fassocthree must end with done"); }
    if (Rig.isMac()){ fail("check on macOS: the Story of the places that a program can not change is //unsure on macOS; find those places on a Mac, then write here what this test checks"); }
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    assertEquals(List.of(rig.iconAssociation(familyId, o1), rig.iconAssociation(familyId, o2)), rig.given(familyId));
    var system= rig.root.resolve("sys/mime/packages/fassoctest.xml");
    Util.write(system, Util.of(() -> Files.readString(rig.root.resolve("home/mime/packages/fassoctest.xml"))).replaceAll("  <mime-type type=\"application/x-fassoctest.fassoctwo\".*\n", ""));
    var before= rig.snapshot();
    assertEquals("NotAble fassoctest [fassocone,fassoctwo] ["+system+"] []", assertThrows(IllegalStateException.class, () -> rig.fa(true).eradicateAll(familyId)).getMessage());
    assertEquals("NotAble fassoctest [fassocone] ["+system+"] []", assertThrows(IllegalStateException.class, () -> rig.fa(true).releaseExtensions(familyId, List.of(one))).getMessage());
    assertEquals(before, rig.snapshot());
    rig.fa(true).releaseExtensions(familyId, List.of(two));
    assertEquals(List.of(o1), rig.stored(familyId));
    Util.ofV(() -> Files.delete(system));
  }
  @Test void aDeskThatChangesWhileThePersonIsAskedEndsWithNotAbleAndChangesNothing(){
    if (Util.isWindows()){ fail("check on Windows: deny the writing of the key .fassocone while the person is asked; setExtensions must end with NotAble and the desk must not change"); }
    var place= readOnlyPlace();
    var o= rig.objective(one, "editor", 1);
    var before= rig.snapshot();
    try{
      var e= assertThrows(IllegalStateException.class, () -> rig.fa(_ -> place.toFile().setWritable(false)).setExtensions(familyId, List.of(), List.of(o)));
      Err.strCmp("NotAble fassoctest [fassocone] [[###]"+place+"[###]] []", e.getMessage());
    }
    finally{ place.toFile().setWritable(true); }
    assertEquals(before, rig.snapshot());
  }
  @Test void anotherCallDoesNotWaitWhileThePersonIsAsked(){
    var o= rig.objective(one, "editor", 1);
    var other= rig.objective(two, "viewer", 2);
    rig.fa(_ -> answered(() -> rig.fa(true).setExtensions(otherFamilyId, List.of(other), List.of()))).setExtensions(familyId, List.of(), List.of(o));
    assertEquals(List.of(o), rig.stored(familyId));
    assertEquals(List.of(other), rig.stored(otherFamilyId));
  }
  private static boolean answered(Runnable call){
    var t= new Thread(call);
    t.start();
    try{ t.join(60_000); }
    catch (InterruptedException e){ throw new AssertionError(e); }
    return !t.isAlive();
  }
  @Test void aFileUnderTheFamilyIdWrittenByAnotherProgramLeavesWithEradicateAll(){
    var o= rig.objective(one, "editor", 1);
    if (Util.isLinux()){ Util.ofV(() -> Files.createDirectories(rig.root.resolve("home/mime/packages"))); }
    var before= rig.snapshot();
    if (Util.isWindows()){ rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\fassoctest.fassocone", "", "foreign")); }
    if (Rig.isMac()){ Util.write(Rig.macOwn().resolve("fassoctest_"+Util.hash(Util.bytes(o.program()))+".app/Contents/Info.plist"), "foreign"); }
    if (Util.isLinux()){ Util.write(rig.root.resolve("home/mime/packages/fassoctest.xml"), "<mime-info><mime-type type=\"text/x-foreign\"/></mime-info>\n"); }
    rig.fa(true).eradicateAll(familyId);
    assertEquals(before, rig.snapshot());
    if (Util.isWindows()){ rig.importReg(Rig.regKey(Rig.hkcu+"Classes\\fassoctest.fassocone", "", "foreign")); }
    if (Rig.isMac()){ Util.write(Rig.macOwn().resolve("fassoctest_"+Util.hash(Util.bytes(o.program()))+".app/Contents/Info.plist"), "foreign"); }
    if (Util.isLinux()){ Util.write(rig.root.resolve("home/mime/packages/fassoctest.xml"), "<mime-info><mime-type type=\"text/x-foreign\"/></mime-info>\n"); }
    rig.fa(true).setExtensions(familyId, List.of(), List.of(o));
    assertEquals(List.of(o), rig.stored(familyId));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(before, rig.snapshot());
  }
  @Test void eachChangeRefreshesTheDesk(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(two, "viewer", 2)), List.of());
    rig.fa(true).eradicateAll(familyId);
    if (Util.isWindows()){ fail("check on Windows: whether SHChangeNotify after each change makes Explorer show the new icon and start the new program; then write here what this test checks"); }
    if (Rig.isMac()){ fail("check on macOS: whether registering the bundles and restarting lsd after each change makes Finder show the new icon and start the new program; then write here what this test checks"); }
    var script= List.of("setsid", "sh", "-c", LinuxAssociations.refreshScript, "sh");
    var deleted= List.of("", rig.entry(familyId, rig.program("editor")).getFileName().toString(), "", rig.entry(familyId, rig.program("viewer")).getFileName().toString());
    assertEquals(deleted.stream().map(d -> Util.push(script, List.of(d))).toList(), rig.started);
  }
  @Test void aProgramThatIsNotAnExecutableFileIsNoProgramAndItsAssociationLeavesWithEradicateAll(){
    if (Util.isWindows()){ fail("check on Windows: which file Windows does not start as a program; then write here a NoProgram for that file"); }
    var plain= tmp.resolve("programs/plain");
    Util.write(plain, "#!/bin/sh\n");
    assertEquals("NoProgram fassoctest "+plain, refused(rig.fa(true), List.of(), List.of(new Objective(one, plain, rig.picture(1)))));
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertTrue(o.program().toFile().setExecutable(false));
    assertEquals(List.of(o), rig.stored(familyId));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(List.of(), rig.stored(familyId));
    assertTrue(o.program().toFile().setExecutable(true));
  }
  @Test void aPictureOrAProgramThatChangesWhileThePersonIsAskedIsNotCheckedAgain(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(_ -> deleted(o.picture())).setExtensions(familyId, List.of(), List.of(o));
    assertEquals(List.of(o), rig.stored(familyId));
    rig.fa(true).eradicateAll(familyId);
    var o2= rig.objective(one, "editor", 2);
    rig.fa(_ -> deleted(o2.program())).setExtensions(familyId, List.of(), List.of(o2));
    assertEquals(List.of(o2), rig.stored(familyId));
    rig.fa(true).eradicateAll(familyId);
  }
  private static boolean deleted(Path file){
    Util.ofV(() -> Files.delete(file));
    return true;
  }
  @Test void afterThePermissionTheChangeIsCommittedAndRefreshedAlsoWhenAnotherCallSetItMeanwhile(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(_ -> set(o)).setExtensions(familyId, List.of(), List.of(o));
    assertEquals(2, refreshes());
    assertEquals(List.of(o), rig.stored(familyId));
  }
  private boolean set(Objective o){
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    return true;
  }
  @Test void aSecondFamilyIdThatSetsTheSameObjectiveKeepsItForBothFamilyIds(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(otherFamilyId, List.of(o), List.of());
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(List.of(o), rig.stored(otherFamilyId));
    assertEquals(List.of(o), rig.stored(familyId));
    assertEquals(List.of(rig.iconAssociation(otherFamilyId, o)), rig.given(otherFamilyId));
    assertEquals(List.of(rig.iconAssociation(familyId, o)), rig.given(familyId));
    var before= rig.snapshot();
    var refreshes= refreshes();
    rig.fa(true).setExtensions(otherFamilyId, List.of(o), List.of());
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(before, rig.snapshot());
    assertEquals(refreshes, refreshes());
  }
  @Test void anExtensionInUppercaseOnWindowsAndMacOs(){
    if (Util.isLinux()){ return; }
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(Optional.of(o.program()), rig.opener(one));
    if (Util.isWindows()){
      assertEquals(Optional.of(o.program()), Rig.windowsOpener(".FASSOCONE"));
      Err.strCmp("[###]"+Rig.assoc(".FASSOCONE", 15).orElseThrow()+"[###]", Rig.reg("query", Rig.hkcu+"Classes\\fassoctest.fassocone\\DefaultIcon", "/ve"));
    }
    if (Rig.isMac()){ fail("check on macOS: a double click on a file whose name ends with .FASSOCONE starts the program, and the Finder shows its icon"); }
  }
  @Test void aReplacedPictureThenEradicateAllRemovesTheAssociation(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Util.write(o.picture(), Rig.png(3, 64));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(List.of(), rig.stored(familyId));
    assertNotEquals(Optional.of(o.program()), rig.opener(one));
  }
  @Test void aDeletedPictureThenReleaseExtensionsRemovesTheAssociation(){
    var o= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 2);
    rig.fa(true).setExtensions(familyId, List.of(o, o2), List.of());
    Util.ofV(() -> Files.delete(o.picture()));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(List.of(o2), rig.stored(familyId));
    assertNotEquals(Optional.of(o.program()), rig.opener(one));
  }
  @Test void aRefusedQuestionAfterThePictureWasReplacedChangesNothing(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(), List.of(o));
    Util.write(o.picture(), Rig.png(3, 64));
    var before= rig.snapshot();
    assertEquals("Refused fassoctest [fassocone]", refused(rig.fa(false), List.of(), List.of(o)));
    assertEquals(before, rig.snapshot());
    assertEquals(List.of(o), rig.stored(familyId));
  }
  @Test void aDeletedProgramThenEradicateAllRemovesTheAssociation(){
    var before= rig.snapshot();
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Util.ofV(() -> Files.delete(o.program()));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(List.of(), rig.stored(familyId));
    assertEquals(before, rig.snapshot());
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
    assertNotEquals(Optional.of(o.program()), winning);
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
    assertNotEquals(Optional.of(o.program()), rig.opener(one));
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
    Util.write(o1.picture(), Rig.png(9, 64));
    Util.ofV(() -> Files.delete(o2.program()));
    if (Util.isLinux()){
      var e= rig.entry(familyId, o2.program());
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
    assertEquals(before, rig.snapshot(), "the snapshot holds the names and contents of the files and the keys; the folder times, the time of the hicolor folder and the lock file are not in it");
  }
  @Test void releaseExtensionsLeavesNothingOfTheReleasedExtensionsFromADirtyDesk(){
    if (Util.isLinux()){ Util.write(rig.root.resolve("home/applications/userapp-editor-A1B2C3.desktop"), "[Desktop Entry]\nType=Application\nName=editor\nExec=\""+rig.program("editor")+"\" %f\nMimeType=text/plain;\n"); }
    var b= rig.objective(two, "editor", 2);
    var c= rig.objective(three, "editor", 3);
    rig.fa(true).setExtensions(familyId, List.of(b), List.of());
    rig.fa(true).setExtensions(otherFamilyId, List.of(c), List.of());
    var expected= rig.snapshot();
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
    Util.write(a.picture(), Rig.png(9, 64));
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
    assertEquals(List.of(b), rig.stored(familyId));
    assertEquals(expected, rig.snapshot(), "the snapshot holds the names and contents of the files and the keys; the folder times, the time of the hicolor folder and the lock file are not in it");
  }
}
