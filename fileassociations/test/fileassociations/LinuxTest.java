package fileassociations;

import static fileassociations.Rig.familyId;
import static fileassociations.Rig.one;
import static fileassociations.Rig.three;
import static fileassociations.Rig.two;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.condition.OS.LINUX;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.io.TempDir;

@EnabledOnOs(LINUX)
final class LinuxTest{
  @TempDir Path tmp;
  Rig rig;
  @BeforeEach void desk(){ rig = new Rig(tmp); }
  @AfterEach void restored(){ rig.close(); }
  private Path home(String file){ return rig.root.resolve("home").resolve(file); }
  private static String entry(Objective o){ return "fassoctest_"+Rig.entryHash(o)+".desktop"; }
  private Objective rawObjective(Extension e, int rgb){ return Rig.objective(e, rig.executable(rig.raw("programs/ed%FFitor")), rig.picture(rgb)); }
  private Path launcher(){ return home("applications/"+entry(rawObjective(one, 1)).replace(".desktop", "")); }
  private Path pack(){ return home("mime/packages/fassoctest.xml"); }
  private static String icon(Extension e, int rgb){ return "fassoctest_"+e.name()+"_"+Util.hash(Rig.png(rgb, 256)); }
  private String read(Path file){ return Util.of(() -> Files.readString(file)); }
  private List<String> icons(){
    return LinuxData.sizes.stream().flatMap(s -> Util.entries(home("icons/hicolor/"+s+"x"+s+"/mimetypes")).stream()).map(p -> rig.root.relativize(p).toString()).sorted().toList();
  }
  private String refused(Runnable call){ return assertThrows(IllegalStateException.class, call::run).getMessage(); }
  @Test void oneHiddenEntryForEachProgramAndPictureNamedAfterTheFamilyIdShowsTheProgram(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 1);
    var o3= rig.objective(three, "my viewer", 3);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2, o3), List.of());
    assertEquals("""
[Desktop Entry]
Type=Application
Name=editor
Icon=%s
NoDisplay=true
Exec="%s" %%f
Terminal=false
MimeType=application/x-fassoctest.fassoctwo;text/x-fassocone;
""".formatted(icon(two, 1), o1.program().javaPath()), read(home("applications/"+entry(o1))));
    Err.strCmp("[###]MimeType=application/x-fassoctest.fassocthree;[###]", read(home("applications/"+entry(o3))));
    assertEquals(List.of("[/tmp/it's here.fassocthree]"), rig.launched(home("applications/"+entry(o3)), "/tmp/it's here.fassocthree"));
  }
  @Test void theTypeThatTheDeskDeclaresForAnExtensionGetsTheIconAndAnExtensionWithNoTypeGetsATypeOfTheFamilyId(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1), rig.objective(two, "editor", 2)), List.of());
    assertEquals("""
<?xml version="1.0" encoding="UTF-8"?>
<mime-info xmlns="http://www.freedesktop.org/standards/shared-mime-info">
  <mime-type type="text/x-fassocone"><icon name="%1$s"/><generic-icon name="%1$s"/></mime-type>
  <mime-type type="application/x-fassoctest.fassoctwo"><glob pattern="*.fassoctwo"/><icon name="%2$s"/><generic-icon name="%2$s"/></mime-type>
</mime-info>
""".formatted(icon(one, 1), icon(two, 2)), read(pack()));
    Err.strCmp("[###]\n50:application/x-fassoctest.fassoctwo:*.fassoctwo[###]", read(home("mime/globs2")));
  }
  @Test void aSecondTypeOfTheDeskThatComesLaterEndsTheObjectiveAndIsNotAble(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(), List.of(o));
    Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-fassocone:*.fassocone\n80:text/x-heavy:*.fassocone\n");
    assertEquals(List.of(), Rig.inEffect(familyId));
    assertEquals(List.of(), rig.given(familyId));
    assertEquals("NotAble fassoctest [] [fassocone]", refused(() -> rig.fa(true).setExtensions(familyId, List.of(), List.of(o))));
    rig.variables.put("KDE_SESSION_VERSION", "6");
    rig.fa(true).setExtensions(familyId, List.of(), List.of(o));
    assertEquals(Rig.kept(o), Rig.inEffect(familyId));
    Err.strCmp("[###]<mime-type type=\"text/x-heavy\"><icon [###]", read(pack()));
  }
  @Test void aDeletedLauncherOrAChangedEntryEndsTheObjective(){
    var o= rawObjective(one, 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Util.ofV(() -> Files.delete(launcher()));
    assertEquals(List.of(), Rig.inEffect(familyId));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var entry= home("applications/"+entry(o));
    Util.write(entry, read(entry).replaceFirst("Exec=.*", "Exec=/bin/false %f"));
    assertEquals(List.of(), Rig.inEffect(familyId));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(Rig.kept(o), Rig.inEffect(familyId));
  }
  @Test void theIconIsInEachSizeAndAChangedPictureKeepsTheEarlierNameUntilTheNextChange(){
    var first= icon(one, 1);
    var second= icon(one, 2);
    var third= icon(one, 3);
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    assertEquals(names(first), icons());
    LinuxData.sizes.forEach(s -> assertArrayEquals(Rig.png(1, s), Util.of(() -> Files.readAllBytes(home("icons/hicolor/"+s+"x"+s+"/mimetypes/"+first+".png")))));
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 2)), List.of());
    assertEquals(names(first, second), icons());
    assertArrayEquals(Rig.png(2, 48), Util.of(() -> Files.readAllBytes(home("icons/hicolor/48x48/mimetypes/"+first+".png"))));
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 3)), List.of());
    assertEquals(names(second, third), icons());
  }
  @Test void aFileInThePlaceOfAFolderOfTheDeskIsNotAble(){
    rig.indexed = false;
    var o= rig.objective(one, "editor", 1);
    for (var folder : List.of("home/mime", "home/mime/packages", "home/applications", "home/icons", "config")){
      var file= rig.root.resolve(folder);
      Util.rmTree(file);
      Util.write(file, "x");
      var before= rig.snapshot();
      Err.strCmp("NotAble fassoctest [[###]"+file+"[###]] []", refused(() -> rig.fa(true).setExtensions(familyId, List.of(o), List.of())));
      assertEquals(before, rig.snapshot(), folder);
      Util.rmTree(file);
    }
  }
  @Test void theTypesAndTheIconAreInPlaceBeforeTheEntryIsWritten(){
    var o= rig.objective(one, "editor", 1);
    var seen= new ArrayList<List<Boolean>>();
    var ran= LinuxAssociations.run;
    LinuxAssociations.run= c -> { seen.add(List.of(Files.exists(pack()), Files.exists(home("icons/hicolor/48x48/mimetypes/"+icon(one, 1)+".png")), Files.exists(home("applications/"+entry(o))))); ran.accept(c); };
    try{ rig.fa(true).setExtensions(familyId, List.of(o), List.of()); }
    finally{ LinuxAssociations.run= ran; }
    assertEquals(List.of(true, true, false), seen.getLast());
  }
  private static List<String> names(String... icons){
    return LinuxData.sizes.stream().flatMap(s -> List.of(icons).stream().map(n -> "home/icons/hicolor/"+s+"x"+s+"/mimetypes/"+n+".png")).sorted().toList();
  }
  @Test void aChoiceOfThePersonComesAfterTheProgramOfTheFamilyIdUntilTheRelease(){
    var o= rig.objective(one, "editor", 1);
    var config= rig.root.resolve("config/mimeapps.list");
    var chosen= "[Default Applications]\ntext/plain=viewer.desktop\ntext/x-fassocone=viewer.desktop\n[Added Associations]\ntext/x-fassocone=other.desktop;\n";
    Util.write(config, chosen);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(chosen.replace("text/x-fassocone=viewer.desktop", "text/x-fassocone="+entry(o)+";viewer.desktop"), read(config));
    assertEquals(Rig.kept(o), Rig.inEffect(familyId));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(chosen, read(config));
    Util.write(config, "");
  }
  @Test void aListOfChoicesInTwoFoldersOfTheDeskIsEditedOnce(){
    rig.variables.put("XDG_DATA_DIRS", rig.root.resolve("sys")+":"+rig.root.resolve("home"));
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var list= home("applications/mimeapps.list");
    Util.write(list, "[Added Associations]\ntext/plain=other.desktop;\ntext/x-fassocone="+entry(o)+";\n");
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals("[Added Associations]\ntext/plain=other.desktop;\n", read(list));
  }
  @Test void aListOfChoicesThatIsNotUtf8IsEditedByteByByte(){
    var list= rig.root.resolve("config/mimeapps.list");
    var bytes= new byte[]{'[', 'A', ']', '\n', (byte)0xff, '\n'};
    Util.write(list, bytes);
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    assertArrayEquals(bytes, Arrays.copyOf(Util.content(list), bytes.length));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertArrayEquals(bytes, Util.content(list));
    Util.write(list, "");
  }
  @Test void aListOfChoicesThatCanNotBeChangedIsNotAble(){
    var list= rig.root.resolve("config/mimeapps.list");
    Util.write(list, "[Default Applications]\ntext/x-fassocone=viewer.desktop\n");
    var before= rig.snapshot();
    Rig.withReadOnly(list, () -> assertEquals("NotAble fassoctest ["+list+"] []", refused(() -> rig.fa(true).setExtensions(familyId, List.of(), List.of(rig.objective(one, "editor", 1))))));
    assertEquals(before, rig.snapshot());
    assertEquals(List.of(), rig.asked);
    Util.write(list, "");
  }
  @Test void aTypeOfTheHighestWeightIsUsedLikeAnyOther(){
    Util.write(rig.root.resolve("sys/mime/globs2"), "100:text/x-top:*.fassocthree\n");
    var o= rig.objective(three, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(), List.of(o));
    assertEquals(Rig.kept(o), Rig.inEffect(familyId));
  }
  @Test void aFolderThatCanNotBeWrittenIsNotAble(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var apps= home("applications");
    var before= rig.snapshot();
    Rig.withReadOnly(apps, () -> {
      var places= List.of(apps.resolve("mimeinfo.cache"), apps.resolve(entry(o)), apps);
      assertEquals("NotAble fassoctest "+places+" []", refused(() -> rig.fa(true).setExtensions(familyId, List.of(rig.objective(two, "editor", 1)), List.of())));
      assertEquals("NotAble fassoctest "+places+" []", refused(() -> rig.fa(true).eradicateAll(familyId)));
    });
    assertEquals(before, rig.snapshot());
  }
  @Test void aFolderThatTwoChangedFilesShareIsListedOnceByNotAble(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    var apps= home("applications");
    Rig.withReadOnly(apps, () -> {
      var text= refused(() -> rig.fa(true).setExtensions(familyId, List.of(rig.objective(two, "viewer", 2), rig.objective(three, "player", 3)), List.of()));
      assertEquals(1, text.split(java.util.regex.Pattern.quote(apps+"]")+"|"+java.util.regex.Pattern.quote(apps+", "), -1).length - 1, text);
    });
  }
  @Test void aFolderOfTypesThatCanNotBeWrittenIsNotAbleAndChangesNothing(){
    var mime= home("mime");
    Util.ofV(() -> Files.createDirectories(mime));
    var before= rig.snapshot();
    var places= List.of(mime, mime.resolve("application"), mime.resolve("packages/fassoctest.xml"), mime.resolve("packages"));
    Rig.withReadOnly(mime, () -> assertEquals("NotAble fassoctest "+places+" []", refused(() -> rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of()))));
    assertEquals(before, rig.snapshot());
  }
  @Test void releasingRemovesTheChoicesOfThePersonForTheProgramsOfTheFamilyId(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    var editor= entry(o1);
    var viewer= entry(o2);
    var config= rig.root.resolve("config/mimeapps.list");
    Util.write(config, "[Default Applications]\ntext/x-fassocone="+editor+"\ntext/plain="+editor+";"+viewer+";other.desktop;\n[Added Associations]\ntext/x-fassocone="+viewer+";other.desktop;\n");
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals("[Default Applications]\ntext/plain="+editor+";"+viewer+";other.desktop;\n[Added Associations]\ntext/x-fassocone=other.desktop;\n", read(config));
    assertEquals(Optional.of(o1.program().javaPath()), rig.opener(new Extension("txt")));
    rig.fa(true).eradicateAll(familyId);
    assertEquals("[Default Applications]\ntext/plain=other.desktop;\n[Added Associations]\ntext/x-fassocone=other.desktop;\n", read(config));
  }
  @Test void aDeclarationInUppercaseIsKeptByACommitAndRemovedByItsRelease(){
    var o2= rig.objective(two, "editor", 2);
    rig.fa(true).setExtensions(familyId, List.of(o2), List.of());
    var entry= home("applications/"+entry(o2));
    var pack= pack();
    var written= read(pack);
    var upper= "  <mime-type type=\"application/x-fassoctest.FASSOCONE\"><glob pattern=\"*.FASSOCONE\" weight=\"60\" case-sensitive=\"true\"/><icon name=\"fassoctest_FASSOCONE_0123456789abcdef\"/></mime-type>\n";
    Util.write(pack, written.replace("</mime-info>", upper+"</mime-info>"));
    var entryText= read(entry);
    Util.write(entry, entryText.replace("MimeType=", "MimeType=application/x-fassoctest.FASSOCONE;"));
    var o3= rig.objective(three, "editor", 2);
    rig.fa(true).setExtensions(familyId, List.of(o3), List.of());
    Err.strCmp("[###]"+upper+"[###]", read(pack));
    Err.strCmp("[###]MimeType=application/x-fassoctest.FASSOCONE;application/x-fassoctest.fassocthree;application/x-fassoctest.fassoctwo;[###]", read(entry));
    rig.fa(true).releaseExtensions(familyId, List.of(one, three));
    assertEquals(written, read(pack));
    assertEquals(entryText, read(entry));
    assertEquals(Rig.kept(o2), rig.stored(familyId));
  }
  @Test void theTypesOfTheLibraryDoNotCollideWithTypesOfTheDesk(){
    var ms= FileAssociations.familyId("ms");
    var wim= new Extension("wim");
    Util.write(rig.root.resolve("sys/mime/globs2"), "50:application/x-ms-wim:*.wim\n");
    var config= rig.root.resolve("config/mimeapps.list");
    var chosen= "[Default Applications]\napplication/x-ms-wim=viewer.desktop\n";
    Util.write(config, chosen);
    try{
      rig.fa(true).setExtensions(ms, List.of(rig.objective(wim, "editor", 1)), List.of());
      Err.strCmp("[###]<mime-type type=\"application/x-ms-wim\"><icon [###]", read(home("mime/packages/ms.xml")));
    }
    finally{ rig.fa(true).eradicateAll(ms); }
    assertEquals(chosen, read(config));
  }
  @Test void onKdeEachChangeRebuildsTheDatabaseOfProgramsOfThatPlasma(){
    for (var version : List.of("5", "6")){
      rig.variables.put("KDE_SESSION_VERSION", version);
      var o= rig.objective(one, "editor", Integer.parseInt(version));
      rig.fa(true).setExtensions(familyId, List.of(o), List.of());
      assertEquals(Rig.kept(o), rig.stored(familyId));
      rig.fa(true).releaseExtensions(familyId, List.of(one));
      rig.fa(true).setExtensions(familyId, List.of(o), List.of());
      rig.fa(true).eradicateAll(familyId);
    }
    var mime= "update-mime-database";
    assertEquals(Stream.of("kbuildsycoca5", "kbuildsycoca6").flatMap(k -> Stream.of(mime, k, mime, k, mime, k, mime, k)).toList(), rig.ran);
    rig.ran.clear();
    rig.fa(true).eradicateAll(familyId);
    assertEquals(List.of(), rig.ran);
  }
  @Test void onDesksOtherThanKdeNoDatabaseOfProgramsIsRebuilt(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    rig.fa(true).eradicateAll(familyId);
    assertEquals(List.of("update-mime-database", "update-mime-database"), rig.ran);
  }
  @Test void aCallWaitsForTheProgramThatOpensAFileOnlyWhileARefreshStartsItAgain(){
    var asked= new int[1];
    Supplier<Optional<String>> third= () -> { asked[0] += 1; return Optional.of("opener").filter(_ -> asked[0] == 3); };
    assertEquals(Optional.of("opener"), LinuxAssociations.awaited(third, () -> true));
    asked[0]= 0;
    assertEquals(Optional.empty(), LinuxAssociations.awaited(third, () -> false));
    assertEquals(1, asked[0]);
  }
  @Test void anInterruptedThreadWaitsForTheFileManagerThatTheRefreshRestarts(){
    var asked= new int[1];
    Thread.currentThread().interrupt();
    try{ assertEquals(Optional.of("opener"), LinuxAssociations.awaited(() -> { asked[0] += 1; return Optional.of("opener").filter(_ -> asked[0] == 3); }, () -> true)); }
    finally{ assertTrue(Thread.interrupted()); }
  }
  @Test void aRefreshIsFoundWhileItRuns() throws Exception{
    assertFalse(LinuxAssociations.refreshing());
    var p= new ProcessBuilder("sh", "-c", "read x; exit\n"+LinuxAssociations.refreshScript).start();
    try{ assertTrue(LinuxAssociations.refreshing()); }
    finally{ p.getOutputStream().close(); p.waitFor(); }
    assertFalse(LinuxAssociations.refreshing());
  }
  @Test void theEmptiedDatabaseOfTypesIsBuiltWithNothingInItAndTheRefreshDeletesIt(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(two, "editor", 1)), List.of());
    var start= LinuxAssociations.start;
    var seen= new ArrayList<String>();
    LinuxAssociations.start= c -> { seen.add(read(home("mime/globs2"))); start.accept(c); };
    try{ rig.fa(true).eradicateAll(familyId); }
    finally{ LinuxAssociations.start= start; }
    assertFalse(seen.getFirst().contains("fassoc"));
    assertFalse(Files.exists(home("mime/globs2")));
  }
  @Test void aSetAndAReleaseChangeOnlyTheirOwnLinesOfTheIndexOfPrograms(){
    rig.indexed = false;
    var o= rig.objective(two, "editor", 1);
    var cache= home("applications/mimeinfo.cache");
    var text= "[MIME Cache]\ntext/x-gone=gone.desktop;\n";
    Util.write(home("applications/other.desktop"), "[Desktop Entry]\nMimeType=text/x-other;\n");
    Util.write(cache, text);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals("[MIME Cache]\napplication/x-fassoctest.fassoctwo="+entry(o)+";\ntext/x-gone=gone.desktop;\n", read(cache));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(text, read(cache));
  }
  @Test void theFoldersStayAndNoFileStaysAfterTheLastFamilyIdLeft(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(two, "editor", 1)), List.of());
    rig.fa(true).eradicateAll(familyId);
    List.of(home("mime/packages"), home("icons/hicolor/16x16/mimetypes")).forEach(d -> assertTrue(Files.isDirectory(d), d.toString()));
    assertEquals(List.of(), Util.tree(rig.root.resolve("home")).stream().filter(Files::isRegularFile).toList());
  }
  @Test void aDatabaseOfTypesThatWasNotRebuiltEndsTheObjective(){
    var o= rig.objective(two, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var globs= home("mime/globs2");
    Util.write(globs, read(globs).replaceAll("(?m)^.*fassoctest.*\n", ""));
    assertEquals(List.of(), Rig.inEffect(familyId));
  }
  @Test void aProgramThatThePersonRemovedEndsTheObjectiveAndTheNextChangeBringsItBack(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var config= rig.root.resolve("config/mimeapps.list");
    Util.write(config, "[Removed Associations]\ntext/x-fassocone="+entry(o)+";\n");
    assertEquals(List.of(), Rig.inEffect(familyId));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals("[Removed Associations]\n[Default Applications]\ntext/x-fassocone="+entry(o)+"\n", read(config));
    assertEquals(Rig.kept(o), Rig.inEffect(familyId));
  }
  @Test void releasingRemovesTheChoicesForTheTypeOfTheFamilyId(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o, rig.objective(two, "editor", 2)), List.of());
    var config= rig.root.resolve("config/mimeapps.list");
    Util.write(config, "[Default Applications]\napplication/x-fassoctest.fassocone="+entry(o)+"\ntext/plain=viewer.desktop\n");
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals("[Default Applications]\ntext/plain=viewer.desktop\n", read(config));
  }
  @Test void aGlobWithASetOfCharactersMakesATypeOfTheExtension(){
    Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-c:*.fassocon[ef]\n50:text/x-not:*.fassocon[!e]\n");
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    Err.strCmp("[###]<mime-type type=\"text/x-c\"><icon [###]", read(pack()));
  }
  @Test void aProgramWhosePathIsNotUnicodeStartsFromALauncherNamedAfterItsEntry(){
    var o= rawObjective(one, 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals("#!/bin/sh\nexec '"+rig.root.resolve("programs")+"/ed\u00ffitor' \"$@\"\n", new String(Util.content(launcher()), StandardCharsets.ISO_8859_1));
    Err.strCmp("[###]\nExec=\""+launcher()+"\" %f\n[###]", read(home("applications/"+entry(o))));
    assertEquals(List.of(Kept.of(o)), rig.given(familyId));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertFalse(Files.exists(launcher()));
  }
  @Test void aFileOfTheDeskThatCanNotBeReadIsNotAble(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    var before= rig.snapshot();
    assertTrue(pack().toFile().setReadable(false));
    try{ assertEquals("NotAble fassoctest ["+pack()+"] []", refused(() -> rig.fa(true).setExtensions(familyId, List.of(), List.of(rig.objective(two, "editor", 2))))); }
    finally{ pack().toFile().setReadable(true); }
    assertEquals(List.of(), rig.asked);
    assertEquals(before, rig.snapshot());
  }
  @Test void aLauncherThatIsAlreadyThereIsKept(){
    var o= rawObjective(one, 1);
    Util.write(launcher(), Util.launcher(o.program(), "\"$@\""));
    assertTrue(launcher().toFile().setExecutable(true));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(List.of(Kept.of(o)), rig.given(familyId));
  }
  @Test void aFileInThePlaceOfTheLauncherThatDoesNotOnlyStartTheProgramIsNotAble(){
    var o= rawObjective(one, 1);
    Util.write(launcher(), "x");
    var before= rig.snapshot();
    assertEquals("NotAble fassoctest ["+launcher()+"] []", refused(() -> rig.fa(true).setExtensions(familyId, List.of(o), List.of())));
    assertEquals(before, rig.snapshot());
    assertEquals("x", read(launcher()));
  }
  @Test void aProgramWithALongPathThatIsNotUnicodeStartsFromItsLauncher(){
    var o= Rig.objective(one, rig.executable(rig.raw("programs/%FF"+"a".repeat(250))), rig.picture(1));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(List.of(Kept.of(o)), rig.given(familyId));
    assertEquals(List.of("[/tmp/a.fassocone]"), rig.launched(home("applications/"+entry(o)), "/tmp/a.fassocone"));
  }
  @Test void eradicateAllDeletesALauncherWhoseEntryThePersonDeleted(){
    var o= rawObjective(one, 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertTrue(Files.isExecutable(launcher()));
    Util.ofV(() -> Files.delete(home("applications/"+entry(o))));
    rig.fa(true).eradicateAll(familyId);
    assertFalse(Files.exists(launcher()));
  }
  @Test void aFamilyIdOrAnExtensionTooLongForTheNameOfAFileIsNotAble(){
    var before= rig.snapshot();
    var longFamily= FileAssociations.familyId("f".repeat(300));
    Err.strCmp("NotAble [###]/"+"f".repeat(300)+".xml[###]", refused(() -> rig.fa(true).setExtensions(longFamily, List.of(rig.objective(one, "editor", 1)), List.of())));
    var longExtension= new Extension("e".repeat(300));
    Err.strCmp("NotAble fassoctest [###]fassoctest_"+"e".repeat(300)+"_[###]", refused(() -> rig.fa(true).setExtensions(familyId, List.of(rig.objective(longExtension, "editor", 1)), List.of())));
    assertEquals(before, rig.snapshot());
  }
  @Test void aFamilyIdWhoseLongestFileNameHas255BytesIsSet(){
    var longFamily= FileAssociations.familyId("f".repeat(224));
    var o= rig.objective(one, "editor", 1);
    try{
      rig.fa(true).setExtensions(longFamily, List.of(o), List.of());
      assertEquals(Rig.kept(o), Rig.inEffect(longFamily));
    }
    finally{ rig.fa(true).eradicateAll(longFamily); }
  }
  @Test void anIndexOfProgramsThatCanNotBeWrittenIsNotAble(){
    var cache= home("applications/mimeinfo.cache");
    Util.write(cache, "[MIME Cache]\n");
    var before= rig.snapshot();
    Rig.withReadOnly(cache, () -> Err.strCmp("NotAble fassoctest [[###]"+cache+"[###]] []", refused(() -> rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of()))));
    assertEquals(before, rig.snapshot());
  }
  @Test void aListOfChoicesNamedTwiceByTheDeskIsEditedOnce(){
    rig.variables.put("XDG_CONFIG_DIRS", rig.root.resolve("config").toString());
    var list= rig.root.resolve("config/mimeapps.list");
    var text= "[Added Associations]\ntext/plain=other.desktop;\ntext/x-fassocone=viewer.desktop;\n";
    Util.write(list, text);
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(text+"[Default Applications]\ntext/x-fassocone="+entry(o)+"\n", read(list));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(text, read(list));
    Util.write(list, "");
  }
  @Test void aListOfChoicesThatIsALinkStaysALink(){
    var target= rig.root.resolve("dotfiles/mimeapps.list");
    Util.write(target, "[Default Applications]\ntext/x-fassocone=viewer.desktop\ntext/plain=viewer.desktop\n");
    var list= rig.root.resolve("config/mimeapps.list");
    Util.ofV(() -> Files.createDirectories(list.getParent()));
    Util.ofV(() -> Files.createSymbolicLink(list, target));
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertTrue(Files.isSymbolicLink(list));
    assertEquals("[Default Applications]\ntext/x-fassocone=viewer.desktop\ntext/plain=viewer.desktop\n", read(target));
  }
  @Test void aFolderOfTheDeskThatIsNotAbsoluteIsIgnoredAndTheFolderOfTheDeskComesFromHome(){
    rig.variables.put("HOME", rig.root.resolve("user").toString());
    rig.variables.put("XDG_CONFIG_HOME", "relative");
    Util.write(rig.root.resolve("relative/mime/globs2"), "80:text/x-heavy:*.fassocone\n");
    rig.variables.put("XDG_DATA_DIRS", Path.of("").toAbsolutePath().relativize(rig.root.resolve("relative"))+":"+rig.root.resolve("sys"));
    var list= rig.root.resolve("user/.config/mimeapps.list");
    Util.write(list, "[Default Applications]\ntext/x-fassocone=viewer.desktop\n");
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals("[Default Applications]\ntext/x-fassocone="+entry(o)+";viewer.desktop\n", read(list));
    Err.strCmp("[###]<mime-type type=\"text/x-fassocone\"><icon [###]", read(pack()));
  }
  @Test void aFolderOfTheLibraryThatThePersonTurnedIntoALinkStays(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    var folder= home("icons/hicolor/256x256/mimetypes");
    var elsewhere= rig.root.resolve("elsewhere");
    Util.ofV(() -> Files.move(folder, elsewhere));
    Util.ofV(() -> Files.createSymbolicLink(folder, elsewhere));
    assertEquals(1, rig.stored(familyId).size());
    rig.fa(true).eradicateAll(familyId);
    assertTrue(Files.isSymbolicLink(folder));
    assertEquals(List.of(), Util.entries(elsewhere));
  }
  @Test void aTypeOfTheDeskIsCoveredOnlyByTheGlobsOfItsExtensions(){
    Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-pair:*.fassocone\n50:text/x-pair:*,v\n50:text/x-pair:*xfassoctwo\n");
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var list= rig.root.resolve("config/mimeapps.list");
    Util.write(list, "[Default Applications]\ntext/x-pair="+entry(o)+"\n");
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertFalse(Files.exists(list));
    Util.write(list, "");
  }
  @Test void aReleaseKeepsTheLinesOfThePersonThatHideAnotherProgram(){
    var o= rig.objective(one, "editor", 1);
    var list= rig.root.resolve("config/mimeapps.list");
    Util.write(list, "[Removed Associations]\ntext/x-fassocone="+entry(o)+";other.desktop;\n");
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals("[Removed Associations]\ntext/x-fassocone=other.desktop;\n", read(list));
    Util.write(list, "");
  }
  @Test void anEntryOfTheFamilyIdWithDataThatCanNotBeReadIsNotInEffectAndLeavesWithEradicateAll(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    var o3= rig.objective(three, "third", 3);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2, o3), List.of());
    var e1= home("applications/"+entry(o1));
    Util.write(e1, read(e1).replaceFirst("Exec=.*", "Exec=41"));
    var e2= home("applications/"+entry(o2));
    Util.write(e2, read(e2).replaceFirst("MimeType=.*", "MimeType=application/x-fassoctest.zz;"));
    Util.write(rig.root.resolve("config/mimeapps.list"), "");
    assertEquals(Rig.kept(o3), rig.stored(familyId));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(List.of(), Util.entries(home("applications")).stream().filter(p -> p.getFileName().toString().startsWith("fassoctest_")).toList());
  }
  @Test void theOnlyEntryOfTheFamilyIdDeletedLeavesNothingOfTheFamilyId(){ damaged(e -> Util.ofV(() -> Files.delete(e))); }
  @Test void theOnlyEntryOfTheFamilyIdWithAProgramThatIsNotAPathLeavesNothingOfTheFamilyId(){ damaged(e -> Util.write(e, read(e).replaceFirst("Exec=.*", "Exec=41"))); }
  @Test void anAssociationWhoseExtensionIsNotAnExtensionIsGivenAndStaysWithTheReleaseOfAnotherExtension(){
    var o= rig.objective(three, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var low= "fassoclongextension.x";
    var e= home("applications/"+entry(o));
    for (var p : List.of(pack(), e, rig.root.resolve("config/mimeapps.list"))){ Util.write(p, read(p).replace("fassocthree", low)); }
    for (var p : Util.tree(home("icons")).stream().filter(p -> p.getFileName().toString().contains("fassocthree")).toList()){ Util.ofV(() -> Files.move(p, p.resolveSibling(p.getFileName().toString().replace("fassocthree", low)))); }
    var o2= rig.objective(two, "viewer", 2);
    rig.fa(true).setExtensions(familyId, List.of(o2), List.of());
    assertEquals(List.of(low, "fassoctwo"), rig.given(familyId).stream().map(Kept::extension).toList());
    rig.fa(true).releaseExtensions(familyId, List.of(two));
    assertEquals(List.of(low), rig.given(familyId).stream().map(Kept::extension).toList());
    assertTrue(Files.exists(e));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(List.of(), rig.stored(familyId));
  }
  @Test void eradicateAllRemovesEveryChoiceThatNamesTheFamilyId(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var list= rig.root.resolve("config/mimeapps.list");
    Util.write(list, "[Default Applications]\ninode/directory="+entry(o)+";other.desktop;\napplication/x-fassoctest.abcdefghijklmnopqrst=other.desktop;\n[Removed Associations]\nx-scheme-handler/fassoc="+entry(o)+";\n");
    rig.fa(true).eradicateAll(familyId);
    assertEquals("[Default Applications]\ninode/directory=other.desktop;\n[Removed Associations]\n", read(list));
    Util.write(list, "");
  }
  @Test void aPackageWhereOneTypeLostItsClosingTagBreaksNoOtherCall(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    Util.write(pack(), read(pack()).replaceFirst("</mime-type>", ""));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(Rig.kept(o2), rig.stored(familyId));
    Err.strCmp("[###]application/x-fassoctest.fassoctwo[###]", read(pack()));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(List.of(), rig.stored(familyId));
    rig.fa(true).setExtensions(familyId, List.of(o1), List.of());
    Util.write(pack(), read(pack()).replaceFirst("</mime-type>", ""));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertFalse(Files.exists(pack()));
  }
  @Test void aPackageWithNoTypeStaysWithEveryReleaseUntilEradicateAll(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1), rig.objective(two, "editor", 2)), List.of());
    Util.write(pack(), "");
    rig.fa(true).releaseExtensions(familyId, List.of(three));
    assertTrue(Files.exists(pack()));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertTrue(Files.exists(pack()));
    rig.fa(true).eradicateAll(familyId);
    assertFalse(Files.exists(pack()));
  }
  @Test void anIconOfTheFamilyIdInAFolderOfDataOfTheSystemBlocksOnlyTheReleaseOfItsExtension(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1), rig.objective(two, "editor", 2)), List.of());
    var system= rig.root.resolve("sys/icons/hicolor/16x16/mimetypes/fassoctest_fassoctwo_0123456789abcdef.png");
    Util.write(system, Rig.png(2, 16));
    Rig.withReadOnly(system.getParent(), () -> assertEquals("NotAble fassoctest ["+system+", "+system.getParent()+"] []", refused(() -> rig.fa(true).releaseExtensions(familyId, List.of(two)))));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(Rig.kept(rig.objective(two, "editor", 2)), rig.stored(familyId));
    Util.ofV(() -> Files.delete(system));
  }
  @Test void anEntryOfTheFamilyIdInAFolderOfDataOfTheSystemBlocksOnlyTheReleaseOfItsExtension(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1), rig.objective(two, "viewer", 2)), List.of());
    var system= rig.root.resolve("sys/applications/fassoctest_0123456789abcdef.desktop");
    Util.write(system, "[Desktop Entry]\nType=Application\nName=x\nExec=x %f\nMimeType=application/x-fassoctest.fassoctwo;\n");
    Rig.withReadOnly(system.getParent(), () -> assertEquals("NotAble fassoctest ["+system+", "+system.getParent()+"] []", refused(() -> rig.fa(true).releaseExtensions(familyId, List.of(two)))));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(Rig.kept(rig.objective(two, "viewer", 2)), rig.stored(familyId));
    Util.ofV(() -> Files.delete(system));
  }
  @Test void aReleaseOfAnotherExtensionMakesNoLauncher(){
    var o1= rawObjective(one, 1);
    var o2= rig.objective(two, "viewer", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    var launcher= launcher();
    assertTrue(launcher.toFile().setExecutable(false));
    rig.fa(true).releaseExtensions(familyId, List.of(two));
    assertFalse(Files.isExecutable(launcher));
    Util.ofV(() -> Files.delete(launcher));
    var before= rig.snapshot();
    var refreshes= rig.started.size();
    rig.fa(true).releaseExtensions(familyId, List.of(three));
    assertEquals(before, rig.snapshot());
    assertEquals(refreshes, rig.started.size());
    assertFalse(Files.exists(launcher));
  }
  @Test void filesOfTheFamilyIdThatNameNoReleasedExtensionStayAndAnIconLeavesWithTheExtensionInItsName(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    var orphan= home("icons/hicolor/16x16/mimetypes/fassoctest_fassocthree_0123456789abcdef.png");
    Util.write(orphan, Rig.png(3, 16));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertTrue(Files.exists(orphan));
    Util.ofV(() -> Files.delete(pack()));
    Util.ofV(() -> Files.delete(home("applications/"+entry(o2))));
    rig.indexed = false;
    var before= rig.snapshot();
    var refreshes= rig.started.size();
    rig.fa(true).releaseExtensions(familyId, List.of(new Extension("zzz")));
    assertEquals(before, rig.snapshot());
    assertEquals(refreshes, rig.started.size());
    rig.fa(true).releaseExtensions(familyId, List.of(two));
    assertEquals(List.of(), Util.tree(home("icons")).stream().filter(p -> p.getFileName().toString().startsWith("fassoctest_fassoctwo_")).toList());
    assertTrue(Files.exists(orphan));
    rig.fa(true).eradicateAll(familyId);
    assertFalse(Files.exists(orphan));
  }
  @Test void aReleaseOfTheOnlyExtensionKeepsTheDataOfTheFamilyIdThatNamesNoExtension(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Util.write(pack(), read(pack()).replace("</mime-info>", "  <mime-type type=\"text/x-other\"><glob pattern=\"*.other\"/></mime-type>\n</mime-info>"));
    var hand= home("applications/fassoctest_0123456789abcdef.desktop");
    Util.write(hand, "[Desktop Entry]\nType=Application\nName=x\nExec=x %f\nMimeType=text/plain;\n");
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    Err.strCmp("[###]text/x-other[###]", read(pack()));
    assertFalse(read(pack()).contains("fassocone"));
    assertTrue(Files.exists(hand));
  }
  @Test void anEntryWhoseTypesStayKeepsItsBytesWhenAnotherEntryLeaves(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    var e= home("applications/"+entry(o1));
    Util.write(e, read(e).replace("application/x-fassoctest.fassocone;", "application/x-fassoctest.fassocone"));
    var bytes= Util.content(e);
    rig.fa(true).releaseExtensions(familyId, List.of(two));
    assertArrayEquals(bytes, Util.content(e));
  }
  @Test void aListOfChoicesThatIsALinkIntoAFolderThatCanNotBeWrittenIsNotAble(){
    var folder= rig.root.resolve("locked");
    var target= folder.resolve("mimeapps.list");
    Util.write(target, "[Default Applications]\ntext/x-fassocone=other.desktop\n");
    var list= rig.root.resolve("config/mimeapps.list");
    Util.ofV(() -> Files.createDirectories(list.getParent()));
    Util.ofV(() -> Files.createSymbolicLink(list, target));
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    var before= rig.snapshot();
    assertTrue(folder.toFile().setWritable(false));
    try{ Err.strCmp("NotAble fassoctest [[###]"+list+"[###]] []", refused(() -> rig.fa(true).eradicateAll(familyId))); }
    finally{ folder.toFile().setWritable(true); }
    assertEquals(before, rig.snapshot());
    Util.ofV(() -> Files.delete(list));
  }
  @Test void aReleaseRemovesTheEntryOfTheFamilyIdFromARemovedLineOfItsTypeAlsoWhenTheEntryStays(){
    var o1= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o1, rig.objective(two, "editor", 1)), List.of());
    var list= rig.root.resolve("config/mimeapps.list");
    Util.write(list, "[Removed Associations]\ntext/x-fassocone="+entry(o1)+";\n");
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals("[Removed Associations]\n", read(list));
    assertTrue(Files.exists(home("applications/"+entry(o1))));
    Util.write(list, "");
  }
  @Test void aPatternThatIsNoRegularExpressionMatchesNothing(){
    Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-bad:*.[a\n50:text/x-worse:*.x[z-a]\n50:text/x-fassocone:*.fassocone\n");
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(List.of(Kept.of(o)), rig.given(familyId));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(List.of(), rig.stored(familyId));
  }
  @Test void aLineOfChoicesWithNoEqualSignHasNoValues(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var list= rig.root.resolve("config/mimeapps.list");
    var text= "[Default Applications]\n"+entry(o)+";other.desktop\n";
    Util.write(list, text);
    rig.fa(true).eradicateAll(familyId);
    assertEquals(text, read(list));
    Util.write(list, "");
  }
  @Test void aTypeOfTheFamilyIdIsReadUpToItsDelimiter(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var e= home("applications/"+entry(o));
    for (var p : List.of(pack(), e)){ Util.write(p, read(p).replace("fassocone", "a_b")); }
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(two, "editor", 2)), List.of());
    var before= rig.snapshot();
    var refreshes= rig.started.size();
    rig.fa(true).releaseExtensions(familyId, List.of(new Extension("a")));
    assertEquals(before, rig.snapshot());
    assertEquals(refreshes, rig.started.size());
  }
  @Test void aFileOfTheSystemUnderTheFamilyIdThatNamesNoExtensionDoesNotBlockARelease(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var system= rig.root.resolve("sys/mime/packages/fassoctest.xml");
    Util.write(system, "");
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(List.of(), rig.stored(familyId));
    Rig.withReadOnly(system, () -> assertEquals("NotAble fassoctest ["+system+"] []", refused(() -> rig.fa(true).eradicateAll(familyId))));
    Util.ofV(() -> Files.delete(system));
  }
  @Test void anEntryOfTheFamilyIdWithLinesEndedByCarriageReturnsIsNotWrittenByAReleaseOfAnotherExtension(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var e= home("applications/"+entry(o));
    Util.write(e, read(e).replace("\n", "\r\n"));
    var before= rig.snapshot();
    var refreshes= rig.started.size();
    rig.fa(true).releaseExtensions(familyId, List.of(two));
    assertEquals(before, rig.snapshot());
    assertEquals(refreshes, rig.started.size());
  }
  @Test void aLauncherThatIsNotExecutableIsNotInEffectAndSetExtensionsIsNotAble(){
    var o= rawObjective(one, 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertTrue(launcher().toFile().setExecutable(false));
    assertEquals(List.of(), Rig.inEffect(familyId));
    assertEquals("NotAble fassoctest ["+launcher()+"] []", refused(() -> rig.fa(true).setExtensions(familyId, List.of(o), List.of())));
    assertFalse(Files.isExecutable(launcher()));
  }
  @Test void anObjectiveThatHoldsThroughAnotherFamilyIdHoldsOnlyWithTheSameIcon(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    rig.fa(true).setExtensions(Rig.otherFamilyId, List.of(o), List.of());
    assertEquals(List.of(Kept.of(o)), Rig.inEffect(familyId));
    Util.tree(home("icons")).stream().filter(p -> p.getFileName().toString().startsWith("fassoctest_")).forEach(p -> Util.ofV(() -> Files.delete(p)));
    assertEquals(List.of(), Rig.inEffect(familyId));
    assertEquals(List.of(Kept.of(o)), Rig.inEffect(Rig.otherFamilyId));
  }
  @Test void anAssociationWithoutItsIconFilesIsNotInEffect(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var icon= Util.tree(home("icons")).stream().filter(p -> p.getFileName().toString().startsWith("fassoctest_fassocone_")).findFirst().orElseThrow();
    Util.ofV(() -> Files.delete(icon));
    assertEquals(List.of(), Rig.inEffect(familyId));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(List.of(Kept.of(o)), Rig.inEffect(familyId));
    Util.write(pack(), read(pack()).replaceFirst("<icon name=\"[^\"]*\"/>", ""));
    Util.req(List.of("update-mime-database", home("mime").toString()));
    assertEquals(List.of(), Rig.inEffect(familyId));
  }
  @Test void anEntryOfTheFamilyIdWithAByteThatIsNotUtf8IsReadAndIsNotInEffect(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var e= home("applications/"+entry(o));
    Util.write(e, joined(Util.content(e), new byte[]{(byte)0xff}));
    assertEquals(Rig.kept(o), rig.stored(familyId));
    assertEquals(List.of(), Rig.inEffect(familyId));
  }
  private void damaged(java.util.function.Consumer<Path> damage){
    var before= rig.snapshot();
    for (var release : List.of(false, true)){
      var o= rig.objective(one, "editor", 1);
      rig.fa(true).setExtensions(familyId, List.of(o), List.of());
      damage.accept(home("applications/"+entry(o)));
      assertEquals(List.of(), rig.stored(familyId));
      if (release){ rig.fa(true).releaseExtensions(familyId, List.of(one)); }
      else{ rig.fa(true).eradicateAll(familyId); }
      assertEquals(before, rig.snapshot());
    }
  }
  @Test void aReleaseWithNoReadableProgramRemovesOnlyWhatTheFamilyIdStoresForTheExtensionsOfTheCallWithTwoPrograms(){ releasedWithNoReadableProgram("viewer"); }
  @Test void aReleaseWithNoReadableProgramRemovesOnlyWhatTheFamilyIdStoresForTheExtensionsOfTheCallWithOneProgram(){ releasedWithNoReadableProgram("editor"); }
  private void releasedWithNoReadableProgram(String secondProgram){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, secondProgram, 2);
    rig.fa(true).setExtensions(familyId, List.of(o2), List.of());
    unreadable(o2);
    var expected= rig.snapshot();
    rig.fa(true).eradicateAll(familyId);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    unreadable(o1);
    unreadable(o2);
    assertEquals(List.of(), rig.stored(familyId));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(expected, rig.snapshot());
  }
  @Test void aReleaseOfTheDamagedExtensionRemovesWhatTheFamilyIdStoresForItAndEradicateAllRemovesAll(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    var before= rig.snapshot();
    rig.fa(true).setExtensions(familyId, List.of(o1), List.of());
    var healthy= rig.snapshot();
    rig.fa(true).eradicateAll(familyId);
    for (var release : List.of(true, false)){
      rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
      unreadable(o2);
      assertEquals(Rig.kept(o1), rig.stored(familyId));
      if (release){ rig.fa(true).releaseExtensions(familyId, List.of(two)); }
      else{ rig.fa(true).eradicateAll(familyId); }
      assertEquals(release ? healthy : before, rig.snapshot(), release ? "releaseExtensions" : "eradicateAll");
    }
  }
  @Test void aReleaseOfTheHealthyExtensionKeepsWhatTheFamilyIdStoresForTheDamagedExtension(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    rig.fa(true).setExtensions(familyId, List.of(o2), List.of());
    unreadable(o2);
    var expected= rig.snapshot();
    rig.fa(true).eradicateAll(familyId);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    unreadable(o2);
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(expected, rig.snapshot());
  }
  private void unreadable(Objective o){
    var e= home("applications/"+entry(o));
    if (Files.exists(e)){ Util.write(e, read(e).replaceFirst("Exec=.*", "Exec=41")); }
  }
  @Test void aChoiceThatNamesTheDeletedEntryOfTheFamilyIdLeavesWithEradicateAll(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var list= rig.root.resolve("config/mimeapps.list");
    Util.write(list, "[Default Applications]\ntext/plain="+entry(o)+";\n");
    Util.ofV(() -> Files.delete(home("applications/"+entry(o))));
    rig.fa(true).eradicateAll(familyId);
    assertFalse(Files.exists(list));
    Util.write(list, "");
  }
  @Test void entriesOfTheLibraryWithNoReadableObjectiveLeaveWithEradicateAll(){
    var before= rig.snapshot();
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    var o3= rig.objective(three, "third", 3);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2, o3), List.of());
    var e1= home("applications/"+entry(o1));
    Util.write(e1, read(e1).replaceFirst("Exec=.*", "Exec=41"));
    var e2= home("applications/"+entry(o2));
    Util.write(e2, read(e2).replaceFirst("MimeType=.*", "MimeType=application/x-fassoctest.zz;"));
    Util.ofV(() -> Files.delete(rig.root.resolve("config/mimeapps.list")));
    Util.ofV(() -> Files.delete(home("applications/"+entry(o3))));
    assertEquals(List.of(), rig.stored(familyId));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(before, rig.snapshot());
  }
  private static byte[] joined(byte[] a, byte[] b){
    var res= Arrays.copyOf(a, a.length + b.length);
    System.arraycopy(b, 0, res, a.length, b.length);
    return res;
  }
  @Test void theIconOfASecondFamilyIdHidesTheIconOfTheFirstUntilItsRelease(){
    for (var e : List.of(one, two)){
      var o= rig.objective(e, "editor", 1);
      var other= rig.objective(e, "viewer", 2);
      rig.fa(true).setExtensions(familyId, List.of(o), List.of());
      rig.fa(true).setExtensions(Rig.otherFamilyId, List.of(), List.of(other));
      assertEquals(List.of(Kept.of(other)), rig.given(Rig.otherFamilyId));
      assertEquals(List.of(Kept.of(o)), rig.given(familyId));
      assertEquals(List.of(), Rig.inEffect(familyId));
      assertEquals(Optional.of(other.program().javaPath()), rig.opener(e));
      assertTrue(rig.shows(Rig.otherFamilyId, other));
      rig.fa(true).releaseExtensions(Rig.otherFamilyId, List.of(e));
      assertTrue(rig.shows(familyId, o));
      rig.fa(true).setExtensions(Rig.otherFamilyId, List.of(), List.of(other));
      rig.fa(true).setExtensions(familyId, List.of(o), List.of());
      assertTrue(rig.shows(familyId, o));
      rig.fa(true).eradicateAll(familyId);
      assertTrue(rig.shows(Rig.otherFamilyId, other));
      assertEquals(List.of(), rig.snapshot().lines().filter(l -> l.contains("fassoctest")).toList());
      rig.fa(true).eradicateAll(Rig.otherFamilyId);
    }
  }
  @Test void anExtensionOfOddCharactersWithAnOwnTypeIsSetAndLeavesWithItsRelease(){
    for (var name : List.of("c++", "ht~", "key-tef", "json_crash", "a.b", "\u00e9 x", "\ud83d\ude00", "a&<;\"'b")){
      if (name.chars().anyMatch(c -> c >= 128)){ rig.variables.put("KDE_SESSION_VERSION", "6"); }
      var before= rig.snapshot();
      var o= rig.objective(new Extension(name), "editor", 1);
      rig.fa(true).setExtensions(familyId, List.of(o), List.of());
      assertEquals(Rig.kept(o), rig.given(familyId), name);
      assertEquals(Rig.kept(o), Rig.inEffect(familyId), name);
      assertEquals(Optional.of(o.program().javaPath()), rig.opener(o.extension()), name);
      for (var rgb : List.of(2, 3)){ rig.fa(true).setExtensions(familyId, List.of(rig.objective(o.extension(), "editor", rgb)), List.of()); }
      assertEquals(2, Util.tree(home("icons/hicolor/256x256/mimetypes")).stream().filter(Files::isRegularFile).count(), name);
      rig.fa(true).releaseExtensions(familyId, List.of(o.extension()));
      assertEquals(before, rig.snapshot(), name);
    }
  }
  @Test void onlyOnKdeAnExtensionThatIsNotAsciiIsKnown(){
    var e= new Extension("\u00e9");
    rig.installed("otherprogram", two, e);
    assertFalse(rig.fa(true).knownExtensions().contains(e));
    rig.variables.put("KDE_SESSION_VERSION", "6");
    assertTrue(rig.fa(true).knownExtensions().contains(e));
  }
  @Test void aProgramThatTheDeskDoesNotOfferIsNotInTheResultOfAssociations(){
    var list= rig.root.resolve("config/mimeapps.list");
    for (var n : List.of("offered", "other")){ Util.write(rig.root.resolve("sys/applications/"+n+".desktop"), "[Desktop Entry]\nType=Application\nName="+n+"\nExec=\""+rig.program(n)+"\" %f\nMimeType=text/x-fassocone;\n"); }
    var entry= rig.root.resolve("sys/applications/other.desktop");
    var text= read(entry);
    var chosen= "[Default Applications]\ntext/x-fassocone=other.desktop\n";
    Util.write(list, chosen);
    assertEquals(List.of("other", "offered"), programsOfOne());
    Util.write(entry, text+"Hidden=true\n");
    assertEquals(List.of("other", "offered"), programsOfOne());
    rig.variables.put("KDE_SESSION_VERSION", "6");
    assertEquals(List.of("offered"), programsOfOne());
    rig.variables.remove("KDE_SESSION_VERSION");
    Util.write(list, "");
    assertEquals(List.of("offered"), programsOfOne());
    Util.write(entry, text);
    Util.write(list, "[Removed Associations]\ntext/x-fassocone=other.desktop;\n");
    assertEquals(List.of("offered"), programsOfOne());
    Util.write(list, chosen);
    Util.write(home("applications/other.desktop"), "[Desktop Entry]\nHidden = true\n");
    assertEquals(List.of("other", "offered"), programsOfOne());
    Util.write(list, "");
    assertEquals(List.of("offered"), programsOfOne());
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(Rig.kept(o), Rig.inEffect(familyId));
  }
  @Test void anEntryWhoseProgramIsMissingOpensNothingAndTheNextProgramIsInTheResultOfAssociations(){
    var types= new java.util.LinkedHashMap<String,String>();
    types.put("missing", "Exec=\""+rig.root.resolve("missing")+"\" %f\nMimeType=text/x-fassocone;\n");
    types.put("tried", "TryExec="+rig.root.resolve("missing")+"\nExec=\""+rig.program("tried")+"\" %f\nMimeType=text/x-fassocone;\n");
    types.put("editor", "Exec=\""+rig.program("editor")+"\" %f\nMimeType=text/plain;\n");
    types.forEach((n, l) -> Util.write(rig.root.resolve("sys/applications/"+n+".desktop"), "[Desktop Entry]\nType=Application\nName="+n+"\n"+l));
    Util.write(rig.root.resolve("sys/mime/subclasses"), "text/x-fassocone text/plain\n");
    assertEquals(List.of("missing", "tried", "editor"), programsOfOne());
    rig.variables.put("KDE_SESSION_VERSION", "6");
    assertEquals(List.of("missing"), programsOfOne());
    for (var n : List.of("missing", "viewer")){ Util.of(() -> Files.deleteIfExists(rig.root.resolve("sys/applications/"+n+".desktop"))); }
    assertEquals(List.of("editor"), programsOfOne());
  }
  @Test void anEntryAndAChoiceThatNameAnAliasOfTheTypeAreAssociationsOfItsExtension(){
    Util.write(rig.root.resolve("sys/mime/aliases"), "text/x-alias text/x-fassocone\n");
    for (var n : List.of("first", "second")){ Util.write(rig.root.resolve("sys/applications/"+n+".desktop"), "[Desktop Entry]\nType=Application\nName="+n+"\nExec=\""+rig.program(n)+"\" %f\nMimeType=text/x-alias;\n"); }
    var list= rig.root.resolve("config/mimeapps.list");
    Util.write(list, "[Default Applications]\ntext/x-alias=second.desktop\n");
    var before= rig.snapshot();
    assertEquals(List.of("second", "first"), programsOfOne());
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(List.of("editor", "second", "first"), programsOfOne());
    assertEquals(Rig.kept(o), Rig.inEffect(familyId));
    assertEquals("[Default Applications]\ntext/x-alias="+entry(o)+";second.desktop\n", read(list));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(before, rig.snapshot());
  }
  @Test void theLastOfTwoLinesForOneTypeInAListOfChoicesCounts(){
    for (var n : List.of("first", "second")){ Util.write(rig.root.resolve("sys/applications/"+n+".desktop"), "[Desktop Entry]\nType=Application\nName="+n+"\nExec=\""+rig.program(n)+"\" %f\nMimeType=text/x-fassocone;\n"); }
    var list= rig.root.resolve("config/mimeapps.list");
    Util.write(list, "[Default Applications]\ntext/x-fassocone=first.desktop\ntext/x-fassocone=second.desktop\n");
    assertEquals(List.of("second", "first"), programsOfOne());
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(Rig.kept(o), Rig.inEffect(familyId));
    assertEquals("[Default Applications]\ntext/x-fassocone=first.desktop\ntext/x-fassocone="+entry(o)+";second.desktop\n", read(list));
  }
  private List<String> programsOfOne(){ return rig.fa(true).associations().stream().filter(a -> a.extension().equals(one)).flatMap(a -> a.program().stream()).map(p -> p.javaPath().getFileName().toString()).toList(); }
  @Test void aSecondTypeInDataOfThePersonLeavesWhenTheExtensionIsSet(){
    declared(home("mime/packages/person.xml"), "text/x-person", one);
    var o= rig.objective(one, "editor", 1);
    assertFalse(rig.fa(true).knownExtensions().contains(one));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(Rig.kept(o), Rig.inEffect(familyId));
    assertTrue(rig.fa(true).knownExtensions().contains(one));
    assertFalse(read(home("mime/packages/person.xml")).contains("fassocone"));
  }
  @Test void withTheRightsOfTheSystemASecondTypeOfTheSystemLeavesWhenTheExtensionIsSet(){
    declared(rig.root.resolve("sys/mime/packages/first.xml"), "text/x-first", two);
    declared(rig.root.resolve("sys/mime/packages/second.xml"), "text/x-second", two);
    Util.req(List.of("update-mime-database", rig.root.resolve("sys/mime").toString()));
    var o= rig.objective(two, "editor", 1);
    var packages= rig.root.resolve("sys/mime/packages");
    var before= rig.snapshot();
    Rig.withReadOnly(packages, () -> assertEquals("NotAble fassoctest [] [fassoctwo]", refused(() -> rig.fa(true).setExtensions(familyId, List.of(o), List.of()))));
    assertEquals(before, rig.snapshot());
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(Rig.kept(o), Rig.inEffect(familyId));
    assertEquals(1, Stream.of("first", "second").filter(n -> read(packages.resolve(n+".xml")).contains("fassoctwo")).count());
  }
  @Test void anExtensionOfATypeOfThePersonForTwoExtensionsIsSetAlone(){
    Util.write(home("mime/packages/person.xml"), "<?xml version=\"1.0\"?>\n<mime-info xmlns=\"http://www.freedesktop.org/standards/shared-mime-info\"><mime-type type=\"text/x-person\"><glob pattern=\"*.fassoctwo\"/><glob pattern=\"*.fassocthree\"/></mime-type></mime-info>\n");
    Util.req(List.of("update-mime-database", home("mime").toString()));
    var program= rig.program("otherprogram");
    Util.write(home("applications/otherprogram.desktop"), "[Desktop Entry]\nType=Application\nName=o\nExec=\""+program+"\" %f\nMimeType=text/x-person;\n");
    var o= rig.objective(two, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(Rig.kept(o), Rig.inEffect(familyId));
    assertEquals(Optional.of(program), rig.opener(three));
    rig.fa(true).releaseExtensions(familyId, List.of(two));
    assertEquals(Optional.of(program), rig.opener(two));
    assertEquals(Optional.of(program), rig.opener(three));
    Util.write(rig.root.resolve("config/mimeapps.list"), "");
  }
  @Test void aReleaseAfterAnotherProgramWroteItsPackageAgainLeavesNoAssociationOfTheFamilyId(){
    var program= rig.program("otherprogram");
    Runnable installed= () -> {
      Util.write(home("mime/packages/person.xml"), "<?xml version=\"1.0\"?>\n<mime-info xmlns=\"http://www.freedesktop.org/standards/shared-mime-info\"><mime-type type=\"text/x-person\"><glob pattern=\"*.fassoctwo\"/><glob pattern=\"*.fassocthree\"/></mime-type></mime-info>\n");
      Util.req(List.of("update-mime-database", home("mime").toString()));
    };
    installed.run();
    Util.write(home("applications/otherprogram.desktop"), "[Desktop Entry]\nType=Application\nName=o\nExec=\""+program+"\" %f\nMimeType=text/x-person;\n");
    var o= rig.objective(two, "editor", 1);
    for (var i= 0; i < 2; i += 1){
      rig.fa(true).setExtensions(familyId, List.of(o), List.of());
      assertTrue(rig.associated(familyId, o));
      installed.run();
      assertEquals(Optional.of(program), rig.opener(two));
    }
    rig.fa(true).releaseExtensions(familyId, List.of(two));
    rig.fa(true).setExtensions(Rig.otherFamilyId, List.of(rig.objective(two, "viewer", 2)), List.of());
    assertEquals(List.of(), rig.given(familyId));
  }
  @Test void theIconIsInEachThemeOfTheDesk(){
    var themes= rig.root.resolve("sys/icons");
    Util.write(themes.resolve("Some/index.theme"), "[Icon Theme]\nName=Some\nDirectories=16/mimetypes,big/apps,64@2/mimetypes\n[16/mimetypes]\nSize=16\nContext=MimeTypes\n[big/apps]\nSize=48\nContext=Applications\n[64@2/mimetypes]\nSize=64\nScale=2\nContext=mimetypes\n");
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var name= icon(one, 1)+".png";
    assertArrayEquals(Rig.png(1, 16), Util.content(home("icons/Some/16/mimetypes/"+name)));
    assertArrayEquals(Rig.png(1, 128), Util.content(home("icons/Some/64@2/mimetypes/"+name)));
    assertFalse(Files.exists(home("icons/Some/big")));
    assertEquals(Rig.kept(o), Rig.inEffect(familyId));
    Util.ofV(() -> Files.delete(home("icons/Some/16/mimetypes/"+name)));
    assertEquals(List.of(), Rig.inEffect(familyId));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(Rig.kept(o), Rig.inEffect(familyId));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertFalse(Files.exists(home("icons/Some")));
  }
  @Test void aProgramThatOpensAnExtensionThroughAParentTypeIsGiven(){
    Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-child:*.fassocone\n50:text/x-middle:*.fassoctwo\n50:text/plain:*.txt\n");
    Util.write(rig.root.resolve("sys/mime/subclasses"), "text/x-child text/x-middle\ntext/x-middle text/plain\n");
    var program= FileAssociations.path(rig.program("otherprogram"));
    Util.write(rig.root.resolve("sys/applications/otherprogram.desktop"), "[Desktop Entry]\nType=Application\nName=o\nExec=\""+program.javaPath()+"\" %f\nMimeType=text/plain;\n");
    assertEquals(List.of("fassocone", "fassoctwo", "txt"), rig.given(new FamilyId("otherprogram.desktop")).stream().map(Kept::extension).toList());
  }
  private void children(String... mimeTypes){
    Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-parent:*.fassocone\n50:text/x-child:*.fassoctwo\n50:text/x-grandchild:*.fassocthree\n50:text/x-tar:*.tar.fassocone\n");
    Util.write(rig.root.resolve("sys/mime/subclasses"), "text/x-child text/x-parent\ntext/x-grandchild text/x-child\ntext/x-tar text/x-parent\n");
    for (var t : mimeTypes){ Util.write(rig.root.resolve("sys/applications/"+t.substring(5)+".desktop"), "[Desktop Entry]\nType=Application\nName=o\nExec=\""+rig.program(t.substring(5))+"\" %f\nMimeType="+t+";\n"); }
  }
  @Test void aProgramOfAFolderWithNoIndexOpensAnExtensionOnlyOnKde(){
    children("text/x-parent");
    rig.indexed = false;
    assertEquals("[]", openers());
    rig.variables.put("KDE_SESSION_VERSION", "6");
    assertEquals("[fassocone x-parent, fassocthree x-parent, fassoctwo x-parent, tar.fassocone x-parent]", openers());
  }
  @Test void aDeclaredTypeThatIsAlsoAnAliasSharesItsProgramsWithTheOtherName(){
    children("text/x-parent", "text/x-shared");
    Util.write(rig.root.resolve("sys/mime/aliases"), "text/x-child text/x-shared\n");
    assertEquals("[fassocone x-parent, fassoctwo x-shared, tar.fassocone x-parent]", openers());
    rig.variables.put("KDE_SESSION_VERSION", "6");
    assertEquals("[fassocone x-parent, fassocthree x-shared, fassoctwo x-shared, tar.fassocone x-parent]", openers());
  }
  private void twoParents(){
    children("text/x-first", "text/x-second", "text/x-other");
    Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-first:*.fassocone\n50:text/x-second:*.fassoctwo\n50:text/x-both:*.fassocthree\n");
    Util.write(rig.root.resolve("sys/mime/subclasses"), "text/x-both text/x-first\ntext/x-both text/x-second\n");
  }
  @Test void onKdeAChosenProgramOfAnyParentTypeOpensAnInheritingExtension(){
    twoParents();
    Util.write(rig.root.resolve("config/mimeapps.list"), "[Default Applications]\ntext/x-second=x-other.desktop\n");
    assertEquals("[fassocone x-first, fassocthree x-first, fassoctwo x-other]", openers());
    rig.variables.put("KDE_SESSION_VERSION", "6");
    assertEquals("[fassocone x-first, fassocthree x-other, fassoctwo x-other]", openers());
  }
  @Test void aSetOnTheSecondParentTypeKeepsTheProgramOfAnInheritingExtension(){
    twoParents();
    for (var v : List.of("5", "6", "")){
      rig.variables.put("KDE_SESSION_VERSION", v);
      if (v.isEmpty()){ rig.variables.remove("KDE_SESSION_VERSION"); }
      var before= rig.snapshot();
      rig.fa(true).setExtensions(familyId, List.of(rig.objective(two, "editor", 1)), List.of());
      assertEquals("[fassocone x-first, fassocthree x-first, fassoctwo editor]", openers());
      rig.fa(true).releaseExtensions(familyId, List.of(two));
      assertEquals("[fassocone x-first, fassocthree x-first, fassoctwo x-second]", openers());
      assertEquals(before, rig.snapshot());
    }
  }
  @Test void onKde5EveryParentTypeCountsTheSameAndAnEntryHasItsOwnPreference(){
    children("text/x-child", "text/x-parent", "text/x-other");
    Util.write(rig.root.resolve("config/mimeapps.list"), "[Default Applications]\ntext/x-parent=x-other.desktop\n");
    rig.variables.put("KDE_SESSION_VERSION", "6");
    assertEquals("[fassocone x-other, fassocthree x-child, fassoctwo x-child, tar.fassocone x-other]", openers());
    rig.variables.put("KDE_SESSION_VERSION", "5");
    assertEquals("[fassocone x-other, fassocthree x-other, fassoctwo x-child, tar.fassocone x-other]", openers());
    Util.write(rig.root.resolve("config/mimeapps.list"), "");
    var entry= rig.root.resolve("sys/applications/x-parent.desktop");
    Util.write(entry, read(entry)+"InitialPreference=7\n");
    assertEquals("[fassocone x-parent, fassocthree x-parent, fassoctwo x-child, tar.fassocone x-parent]", openers());
    rig.variables.put("KDE_SESSION_VERSION", "6");
    assertEquals("[fassocone x-parent, fassocthree x-child, fassoctwo x-child, tar.fassocone x-parent]", openers());
  }
  @Test void aProgramRemovedFromATypeDoesNotOpenItThroughAParentType(){
    twoParents();
    Util.write(rig.root.resolve("config/mimeapps.list"), "[Removed Associations]\ntext/x-both=x-first.desktop;\n");
    assertEquals("[fassocone x-first, fassocthree x-second, fassoctwo x-second]", openers());
    rig.variables.put("KDE_SESSION_VERSION", "6");
    assertEquals("[fassocone x-first, fassocthree x-second, fassoctwo x-second]", openers());
  }
  @Test void theChoicesOfOneDeskAreOnlyDefaults(){
    twoParents();
    for (var desk : List.of("GNOME", "KDE")){
      rig.variables.put("XDG_CURRENT_DESKTOP", desk);
      if (desk.equals("KDE")){ rig.variables.put("KDE_SESSION_VERSION", "6"); }
      var list= rig.root.resolve("config/"+desk.toLowerCase(java.util.Locale.ROOT)+"-mimeapps.list");
      Util.write(list, "[Added Associations]\ntext/x-first=x-other.desktop;\n[Removed Associations]\ntext/x-second=x-second.desktop;\n");
      assertEquals("[fassocone x-first, fassocthree x-first, fassoctwo x-second]", openers());
      Util.write(list, "[Default Applications]\ntext/x-first=x-other.desktop;\n");
      assertEquals("[fassocone x-other, fassocthree x-other, fassoctwo x-second]", openers());
    }
  }
  @Test void whenTheEntryOfThePersonCanNotStartTheNextEntryOpensTheExtensionOnlyOffKde(){
    twoParents();
    Util.write(home("applications/x-first.desktop"), "[Desktop Entry]\nType=Application\nName=o\nExec=\""+rig.root.resolve("missing")+"\" %f\nMimeType=text/x-first;\n");
    assertTrue(openers().startsWith("[fassocone x-first, fassocthree x-first"), openers());
    rig.variables.put("KDE_SESSION_VERSION", "6");
    assertTrue(openers().startsWith("[fassocone missing, fassocthree missing"), openers());
    Util.write(home("applications/x-first.desktop"), "[Desktop Entry]\nType=Application\nName=o\nTryExec="+rig.root.resolve("missing")+"\nExec=\""+rig.program("editor")+"\" %f\nMimeType=text/x-first;\n");
    assertTrue(openers().startsWith("[fassocone x-first, fassocthree x-first"), openers());
  }
  @Test void onlyOnKdeAProgramForAnyFileOpensAnExtensionWithNoProgram(){
    twoParents();
    Util.write(rig.root.resolve("sys/mime/globs2"), "50:application/x-alone:*.fassocone\n");
    Util.write(rig.root.resolve("sys/applications/any.desktop"), "[Desktop Entry]\nType=Application\nName=o\nExec=\""+rig.program("any")+"\" %f\nMimeType=application/octet-stream;\n");
    assertEquals("[]", openers());
    rig.variables.put("KDE_SESSION_VERSION", "6");
    assertEquals("[fassocone any]", openers());
  }
  @Test void onlyOnKdeAnEntryForOtherDesksDoesNotOpenAnExtension(){
    twoParents();
    var entry= rig.root.resolve("sys/applications/x-first.desktop");
    Util.write(entry, read(entry)+"OnlyShowIn=XFCE;\n");
    rig.variables.put("XDG_CURRENT_DESKTOP", "KDE");
    assertEquals("[fassocone x-first, fassocthree x-first, fassoctwo x-second]", openers());
    rig.variables.put("KDE_SESSION_VERSION", "6");
    assertEquals("[fassocthree x-second, fassoctwo x-second]", openers());
  }
  @Test void twoTypesThatShareTheirProgramsAreOneGroup(){
    children("text/x-child", "text/x-parent");
    Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-parent:*.fassocone\n50:text/x-child:*.fassoctwo\n");
    Util.write(rig.root.resolve("sys/mime/aliases"), "text/x-parent text/x-child\n");
    Util.write(rig.root.resolve("sys/mime/subclasses"), "");
    var before= rig.snapshot();
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 1);
    assertEquals("NotAble fassoctest [] [fassocone]", refused(() -> rig.fa(true).setExtensions(familyId, List.of(o1), List.of())));
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    assertEquals(Rig.kept(o1, o2), Rig.inEffect(familyId));
    assertEquals("NotAble fassoctest [] [fassoctwo]", refused(() -> rig.fa(true).releaseExtensions(familyId, List.of(two))));
    rig.fa(true).releaseExtensions(familyId, List.of(one, two));
    assertEquals(before, rig.snapshot());
  }
  @Test void aChosenEntryThatThePersonHidesWithAFileThatIsNoEntryOpensItsExtension(){
    children("text/x-parent", "text/x-other");
    Util.write(rig.root.resolve("config/mimeapps.list"), "[Default Applications]\ntext/x-parent=x-other.desktop\n");
    Util.write(home("applications/x-other.desktop"), "[Desktop Entry]\nHidden=true\n");
    assertEquals("[fassocone x-other, fassocthree x-other, fassoctwo x-other, tar.fassocone x-other]", openers());
    rig.variables.put("KDE_SESSION_VERSION", "6");
    assertEquals("[fassocone x-other, fassocthree x-other, fassoctwo x-other, tar.fassocone x-other]", openers());
  }
  @Test void onKdeAHiddenFileOfThePersonIsNotThereAndTheNextFileOpensTheExtension(){
    children("text/x-parent");
    for (var l : List.of("", "Type=Application\n", "Type=Application\nName=o\nExec=\""+rig.program("editor")+"\" %f\nMimeType=text/x-parent;\n")){
      Util.write(home("applications/x-parent.desktop"), "[Desktop Entry]\n"+l+"Hidden=true\n");
      rig.variables.remove("KDE_SESSION_VERSION");
      assertEquals("[]", openers());
      rig.variables.put("KDE_SESSION_VERSION", "6");
      assertEquals("[fassocone x-parent, fassocthree x-parent, fassoctwo x-parent, tar.fassocone x-parent]", openers());
    }
  }
  @Test void aChoiceWrittenForAnInheritingTypeLeavesAlsoWhenThatTypeListsAProgramThatIsMissing(){
    children("text/x-parent");
    Util.write(rig.root.resolve("sys/applications/missing.desktop"), "[Desktop Entry]\nType=Application\nName=o\nExec=\""+rig.root.resolve("missing")+"\" %f\nMimeType=text/x-child;\n");
    var before= rig.snapshot();
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(before, rig.snapshot());
  }
  private String openers(){ return rig.fa(true).associations().stream().filter(a -> a.program().isPresent()).collect(java.util.stream.Collectors.toMap(a -> a.extension().name(), a -> a.extension()+" "+a.program().get().javaPath().getFileName(), (a, _) -> a, java.util.TreeMap::new)).values().toString(); }
  @Test void anExtensionWhoseTypeInheritsFromTheTypeOfTheSetExtensionKeepsItsProgram(){
    children("text/x-parent");
    var before= rig.snapshot();
    assertEquals("[fassocone x-parent, fassocthree x-parent, fassoctwo x-parent, tar.fassocone x-parent]", openers());
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals("[fassocone editor, fassocthree x-parent, fassoctwo x-parent, tar.fassocone editor]", openers());
    assertEquals(Rig.kept(o), Rig.inEffect(familyId));
    var other= rig.objective(one, "viewer", 2);
    rig.fa(true).setExtensions(Rig.otherFamilyId, List.of(other), List.of());
    assertEquals("[fassocone viewer, fassocthree x-parent, fassoctwo x-parent, tar.fassocone viewer]", openers());
    rig.fa(true).eradicateAll(Rig.otherFamilyId);
    assertEquals("[fassocone editor, fassocthree x-parent, fassoctwo x-parent, tar.fassocone editor]", openers());
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(before, rig.snapshot());
  }
  @Test void eradicateAllAfterAnotherProgramWroteItsPackageAgainLeavesTheDeskAsBefore(){
    Runnable installed= () -> {
      Util.write(home("mime/packages/person.xml"), "<?xml version=\"1.0\"?>\n<mime-info xmlns=\"http://www.freedesktop.org/standards/shared-mime-info\"><mime-type type=\"text/x-person\"><glob pattern=\"*.fassoctwo\"/><glob pattern=\"*.fassocthree\"/></mime-type></mime-info>\n");
      Util.req(List.of("update-mime-database", home("mime").toString()));
    };
    installed.run();
    Util.write(home("applications/otherprogram.desktop"), "[Desktop Entry]\nType=Application\nName=o\nExec=\""+rig.program("otherprogram")+"\" %f\nMimeType=text/x-person;\n");
    var calls= List.<Runnable>of(() -> rig.fa(true).eradicateAll(familyId), () -> rig.fa(true).releaseExtensions(familyId, List.of(two)));
    calls.forEach(Runnable::run);
    var before= rig.snapshot();
    for (var call : calls){
      rig.fa(true).setExtensions(familyId, List.of(rig.objective(two, "editor", 1)), List.of());
      installed.run();
      call.run();
      assertEquals(before, rig.snapshot());
    }
  }
  @Test void aFamilyIdOfAnyBytesThatAssociationsGivesWorksLikeAnyFamilyId(){
    for (var kde : List.of(false, true)){
      if (kde){ rig.variables.put("KDE_SESSION_VERSION", "6"); }
      for (var name : Util.push(List.of("a\u00ff", "\u00c3\u00a9", "a\"b", "[a]", "a&<b>", "a_b.c-0041", "A"), kde ? List.of("a;b", " a") : List.of())){
        var program= rig.program("otherprogram");
        var entry= LinuxData.child(home("applications"), name+".desktop");
        Util.write(entry, "[Desktop Entry]\nType=Application\nName=o\nExec=\""+program+"\" %f\nMimeType=text/x-fassocone;\n");
        var f= rig.fa(true).associations().stream().filter(a -> a.program().equals(Optional.of(FileAssociations.path(program)))).findFirst().orElseThrow().familyId();
        var kept= rig.given(f);
        var o= rig.objective(two, "editor", 1);
        rig.fa(true).setExtensions(f, List.of(o), List.of());
        assertTrue(rig.associated(f, o), name);
        assertEquals(Util.push(kept, List.of(Kept.of(o))), rig.given(f), name);
        rig.fa(true).releaseExtensions(f, List.of(two));
        assertEquals(kept, rig.given(f), name);
        rig.fa(true).setExtensions(f, List.of(o), List.of());
        rig.fa(true).eradicateAll(f);
        assertEquals(List.of(), rig.given(f), name);
        assertFalse(Files.exists(entry), name);
      }
    }
  }
  @Test void aReleaseGivesAnExtensionThatTheProgramOpensThroughAMoreGeneralTypeToTheNextProgram(){
    Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-fassocone:*.fassocone\n50:text/x-two:*.fassoctwo\n");
    Util.write(rig.root.resolve("sys/mime/subclasses"), "text/x-fassocone text/x-two\n");
    Util.of(() -> Files.deleteIfExists(rig.root.resolve("sys/applications/viewer.desktop")));
    var entry= home("applications/otherprogram.desktop");
    Util.write(entry, "[Desktop Entry]\nType=Application\nName=o\nExec=\""+rig.program("otherprogram")+"\" %f\nMimeType=text/x-two;\n");
    var f= given("otherprogram.desktop");
    var other= Kept.of(rig.objective(two, "otherprogram", 1));
    assertEquals(List.of("otherprogram"), programsOfOne());
    assertEquals("NotAble otherprogram.desktop [] [fassocone]", assertThrows(IllegalStateException.class, () -> rig.fa(true).releaseExtensions(f, List.of(one))).getMessage());
    Util.write(rig.root.resolve("sys/applications/editor.desktop"), "[Desktop Entry]\nType=Application\nName=e\nExec=\""+rig.program("editor")+"\" %f\nMimeType=text/x-two;\n");
    Rig.withReadOnly(entry, () -> assertThrows(IllegalStateException.class, () -> rig.fa(true).releaseExtensions(f, List.of(one))));
    rig.fa(true).releaseExtensions(f, List.of(one));
    assertEquals(List.of("editor"), programsOfOne());
    assertEquals(List.of(other), rig.given(f));
    rig.fa(true).eradicateAll(f);
    assertFalse(Files.exists(rig.root.resolve("config/mimeapps.list")));
  }
  @Test void aSetOfAnExtensionThatTwoPackagesGiveToOneTypeHolds(){
    for (var pack : List.of("first", "second")){ Util.write(home("mime/packages/"+pack+".xml"), "<?xml version=\"1.0\"?>\n<mime-info xmlns=\"http://www.freedesktop.org/standards/shared-mime-info\"><mime-type type=\"text/x-person\"><glob pattern=\"*.fassoctwo\"/><glob pattern=\"*.fassocthree\"/></mime-type></mime-info>\n"); }
    Util.req(List.of("update-mime-database", home("mime").toString()));
    var o= rig.objective(two, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertTrue(rig.associated(familyId, o));
  }
  @Test void eradicateAllLeavesNoTypeOfTheFamilyIdInThePackagesOfOtherFamilyIds(){
    var families= List.of(new FamilyId("fassocthird"), Rig.otherFamilyId, familyId);
    var os= List.of(rig.objective(two, "viewer", 2), rig.objective(two, "editor", 1), rig.objective(two, "editor", 3));
    for (var i : List.of(2, 0, 1)){ rig.fa(true).setExtensions(families.get(i), List.of(os.get(i)), List.of()); }
    for (var i : List.of(2, 1, 0)){
      rig.fa(true).eradicateAll(families.get(i));
      assertEquals(List.of(), rig.snapshot().lines().filter(l -> l.contains(families.get(i).name())).toList());
      if (i > 0){ assertTrue(rig.associated(families.get(i - 1), os.get(i - 1))); }
    }
  }
  private void person(String globs){
    Util.write(home("mime/packages/person.xml"), "<?xml version=\"1.0\"?>\n<mime-info xmlns=\"http://www.freedesktop.org/standards/shared-mime-info\"><mime-type type=\"text/x-person\">"+globs+"</mime-type></mime-info>\n");
    Util.req(List.of("update-mime-database", home("mime").toString()));
  }
  @Test void aPictureThatAnotherTypeOfTheFamilyIdStillShowsStays(){
    var both= "<glob pattern=\"*.fassoctwo\"/><glob pattern=\"*.fassocthree\"/>";
    person(both);
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(three, "editor", 1), rig.objective(two, "viewer", 2)), List.of());
    person(both);
    var os= List.of(rig.objective(three, "viewer", 2), rig.objective(two, "editor", 1));
    rig.fa(true).setExtensions(familyId, os, List.of());
    os.forEach(o -> assertTrue(rig.shows(familyId, o)));
    var others= List.of(rig.objective(three, "editor", 1), rig.objective(two, "viewer", 2));
    person(both);
    rig.fa(true).setExtensions(familyId, others, List.of());
    others.forEach(o -> assertTrue(rig.shows(familyId, o)));
  }
  @Test void aProgramOfTheFamilyIdThatThePersonChoseForAnotherExtensionStaysInEffectAfterASet(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    var config= rig.root.resolve("config/mimeapps.list");
    Util.write(config, read(config).replace(entry(o2), entry(o1)+";"+entry(o2)));
    var chosen= rig.objective(two, "editor", 2);
    assertTrue(rig.shows(familyId, chosen));
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "viewer", 3)), List.of());
    assertTrue(rig.shows(familyId, chosen));
    assertEquals(Optional.of(chosen.program().javaPath()), rig.opener(two));
  }
  @Test void aTypeWithCapitalLettersKeepsThem(){
    Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-Fassocone:*.fassocone\n50:text/x-two:*.fassoctwo\n");
    Util.write(rig.root.resolve("sys/mime/subclasses"), "text/x-two text/x-Fassocone\n");
    for (var type : List.of("text/x-fassocone", "text/x-Fassocone")){
      Util.write(rig.root.resolve("sys/applications/other.desktop"), "[Desktop Entry]\nType=Application\nName=o\nExec=\""+rig.program("otherprogram")+"\" %f\nMimeType="+type+";\n");
      assertEquals(type.equals("text/x-Fassocone") ? List.of("fassocone", "fassoctwo") : List.of(), rig.fa(true).associations().stream().filter(a -> a.program().isPresent()).map(a -> a.extension().name()).toList());
    }
    var before= rig.snapshot();
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    assertEquals("[Default Applications]\ntext/x-two=other.desktop\ntext/x-Fassocone="+entry(rig.objective(one, "editor", 1))+"\n", read(rig.root.resolve("config/mimeapps.list")));
    Err.strCmp("[###]<mime-type type=\"text/x-Fassocone\"><icon [###]", read(pack()));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(before, rig.snapshot());
  }
  @Test void onKdeATypeWithCapitalLettersTakesNoProgramFromItsMoreGeneralType(){
    for (var type : List.of("text/x-Fassocone", "text/x-fassocone")){
      Util.write(rig.root.resolve("sys/mime/globs2"), "50:"+type+":*.fassocone\n");
      Util.write(rig.root.resolve("sys/mime/subclasses"), type+" text/plain\n");
      Util.write(rig.root.resolve("sys/applications/viewer.desktop"), "[Desktop Entry]\nType=Application\nName=v\nExec=\""+rig.program("viewer")+"\" %f\nMimeType=text/plain;\n");
      rig.variables.remove("KDE_SESSION_VERSION");
      assertEquals(List.of("viewer"), programsOfOne());
      rig.variables.put("KDE_SESSION_VERSION", "6");
      assertEquals(type.equals("text/x-Fassocone") ? List.of() : List.of("viewer"), programsOfOne());
    }
  }
  @Test void aReleaseThatChangesTheProgramOfAnotherExtensionIsNotAble(){
    person("<glob pattern=\"*.fassoctwo\"/>");
    var o= rig.objective(two, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Util.write(home("mime/packages/second.xml"), "<?xml version=\"1.0\"?>\n<mime-info xmlns=\"http://www.freedesktop.org/standards/shared-mime-info\"><mime-type type=\"text/x-second\"><glob pattern=\"*.fassocthree\"/><sub-class-of type=\"text/x-person\"/></mime-type></mime-info>\n");
    Util.req(List.of("update-mime-database", home("mime").toString()));
    var before= rig.snapshot();
    assertEquals(List.of(new Kept("fassocthree", o.program()), Kept.of(o)), rig.given(familyId));
    assertEquals("NotAble fassoctest [] [fassoctwo]", assertThrows(IllegalStateException.class, () -> rig.fa(true).releaseExtensions(familyId, List.of(two))).getMessage());
    assertEquals(before, rig.snapshot());
    rig.fa(true).releaseExtensions(familyId, List.of(two, three));
    assertEquals(List.of(), rig.given(familyId));
  }
  @Test void onKdeASetOpensTheExtensionAlsoWhenThePersonChoseAProgramOfThatTypeForAMoreGeneralType(){
    rig.variables.putAll(Map.of("KDE_SESSION_VERSION", "6", "XDG_CURRENT_DESKTOP", "KDE"));
    Util.write(rig.root.resolve("sys/applications/other.desktop"), "[Desktop Entry]\nType=Application\nName=o\nExec=\""+rig.program("otherprogram")+"\" %f\nMimeType=text/x-fassocone;\n");
    var o= rig.objective(one, "editor", 1);
    for (var name : List.of("mimeapps.list", "kde-mimeapps.list")){
      var file= rig.root.resolve("config/"+name);
      Util.write(file, "[Default Applications]\ntext/plain=other.desktop\n");
      var before= rig.snapshot();
      if (name.equals("mimeapps.list")){
        rig.fa(true).setExtensions(familyId, List.of(o), List.of());
        assertEquals("[Default Applications]\ntext/x-fassocone="+entry(o)+"\n", read(rig.root.resolve("config/kde-mimeapps.list")));
        assertEquals(familyId, rig.fa(true).associations().getFirst().familyId());
        rig.fa(true).releaseExtensions(familyId, List.of(one));
      }
      else{ assertEquals("NotAble fassoctest [] [fassocone]", assertThrows(IllegalStateException.class, () -> rig.fa(true).setExtensions(familyId, List.of(o), List.of())).getMessage()); }
      assertEquals(before, rig.snapshot());
      Util.ofV(() -> Files.delete(file));
    }
  }
  @Test void onlyTheLastValueOfAKeyInTheGroupOfTheEntryCounts(){
    var viewer= rig.program("viewer");
    var action= "[Desktop Action a]\nTryExec=/missing\nExec=/missing\nMimeType=text/x-other;\n";
    var entry= "[Desktop Entry]\nType=Application\nName=v\nTryExec=/missing\nTryExec="+viewer+"\nExec=/missing\n  Exec = \""+viewer+"\" %f\nMimeType=text/x-other;\nMimeType=text/x-fassocone;\n";
    for (var kde : List.of(false, true)){
      if (kde){ rig.variables.put("KDE_SESSION_VERSION", "6"); }
      Util.write(rig.root.resolve("sys/applications/other.desktop"), entry+action);
      assertEquals(List.of("viewer"), programsOfOne());
      Util.write(rig.root.resolve("sys/applications/other.desktop"), action+entry);
      assertEquals(kde ? List.of("viewer") : List.of(), programsOfOne());
    }
  }
  @Test void blanksAroundTheEqualSignOfAnEntryDoNotChangeWhichProgramOpensAnExtension(){
    Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-fassocone:*.fassocone\n50:text/x-child:*.fassoctwo\n");
    Util.write(rig.root.resolve("sys/mime/subclasses"), "text/x-child text/x-fassocone\n");
    var viewer= rig.program("viewer");
    Util.write(rig.root.resolve("sys/applications/viewer.desktop"), "[Desktop Entry]\nType=Application\nName=v\nExec=\""+viewer+"\" %f\nMimeType=text/x-fassocone;\n");
    for (var missing : List.of("TryExec=/missing\nExec=\""+viewer+"\"", "TryExec = /missing\nExec=\""+viewer+"\"", "Exec=/missing", "Exec = /missing")){
      Util.write(rig.root.resolve("sys/applications/other.desktop"), "[Desktop Entry]\nType=Application\nName=o\n"+missing+" %f\nMimeType=text/x-child;\n");
      rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
      Err.strCmp("[###]\ntext/x-child=viewer.desktop\n[###]", read(rig.root.resolve("config/mimeapps.list")));
      rig.fa(true).eradicateAll(familyId);
    }
  }
  @Test void anExtensionWithNoProgramWhoseTypeInheritsFromTheTypeOfTheExtensionMakesTheSetNotAble(){
    children("text/x-grandchild");
    var before= rig.snapshot();
    assertEquals("NotAble fassoctest [] [fassocone]", refused(() -> rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of())));
    assertEquals(before, rig.snapshot());
    children("text/x-child", "text/x-grandchild");
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    assertEquals("[fassocone editor, fassocthree x-grandchild, fassoctwo x-child, tar.fassocone editor]", openers());
  }
  @Test void aReleaseOfAParentTypeKeepsTheProgramOfTheInheritingExtensions(){
    children();
    Util.write(home("applications/person.desktop"), "[Desktop Entry]\nType=Application\nName=o\nExec=\""+rig.program("person")+"\" %f\nMimeType=text/x-parent;text/x-other;\n");
    assertEquals("[fassocone person, fassocthree person, fassoctwo person, tar.fassocone person]", openers());
    rig.fa(true).releaseExtensions(new FamilyId("person.desktop"), List.of(one));
    assertEquals("[fassocthree person, fassoctwo person]", openers());
  }
  @Test void aGlobOnlyForUppercaseIsNoTypeOfTheExtension(){
    Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-fassocone:*.fassocone\n50:text/x-upper:*.FASSOCONE:cs\n50:text/x-upper:*.FASSOCONE\n");
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(Rig.kept(o), Rig.inEffect(familyId));
  }
  @Test void aFolderOfTheSystemThatThePersonCanNotReadIsIgnored(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var hidden= rig.root.resolve("sys/applications");
    assertTrue(hidden.toFile().setReadable(false));
    try{ rig.fa(true).releaseExtensions(familyId, List.of(one)); }
    finally{ hidden.toFile().setReadable(true); }
    assertEquals(List.of(), rig.stored(familyId));
  }
  @Test void anEntryOfTheSystemThatThePersonCanNotReadIsIgnored(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var hidden= rig.root.resolve("sys/applications/fassoctest_0123456789abcdef.desktop");
    Util.write(hidden, "[Desktop Entry]\nType=Application\nName=hidden\nExec=\""+o.program().javaPath()+"\" %f\nMimeType=application/x-fassoctest.fassocone;\n");
    assertTrue(hidden.toFile().setReadable(false));
    try{ rig.fa(true).releaseExtensions(familyId, List.of(one)); }
    finally{ hidden.toFile().setReadable(true); }
    assertEquals(List.of(), rig.stored(familyId));
    Util.ofV(() -> Files.delete(hidden));
  }
  @Test void aGlobWithARangeOrADotMatchesAsTheDeskMatchesIt(){
    var globs= rig.root.resolve("sys/mime/globs2");
    var o= rig.objective(one, "editor", 1);
    for (var g : List.of("*.fassoc[n-p]ne", "*.fassocon[e]", "*.fassoc?ne")){
      Util.write(globs, "50:text/x-some:"+g+"\n50:text/x-dot:*.fass.c[o]ne\n");
      rig.fa(true).setExtensions(familyId, List.of(o), List.of());
      Err.strCmp("[###]<mime-type type=\"text/x-some\"><icon [###]", read(pack()));
      rig.fa(true).eradicateAll(familyId);
    }
    Util.write(globs, "50:text/x-some:*.fassoc[n-p]ne\n50:text/x-any:*.fassoc?ne\n");
    assertEquals("NotAble fassoctest [] [fassocone]", refused(() -> rig.fa(true).setExtensions(familyId, List.of(o), List.of())));
  }
  @Test void aCommentOrAShortLineOfTheGlobsIsIgnored(){
    Util.write(rig.root.resolve("sys/mime/globs2"), "#80:text/x-comment:*.fassocone\n80:text/x-short\n50:text/x-fassocone:*.fassocone\n");
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    Err.strCmp("[###]<mime-type type=\"text/x-fassocone\"><icon [###]", read(pack()));
  }
  @Test void theProgramThatOpensAnExtensionFollowsTheChoicesAndTheEntriesOfTheDesk(){
    var list= rig.root.resolve("config/mimeapps.list");
    assertEquals(Optional.of(Path.of("viewer")), rig.opener(one));
    Util.write(list, "[Removed Associations]\ntext/x-fassocone=viewer.desktop;\n");
    assertEquals(Optional.empty(), rig.opener(one));
    Util.write(rig.root.resolve("sys/applications/first.desktop"), "[Desktop Entry]\nType=Application\nName=first\nExec=first %f\n");
    Util.write(rig.root.resolve("sys/applications/second.desktop"), "[Desktop Entry]\nType=Application\nName=second\nExec=second %f\n");
    Util.write(list, "[Added Associations]\ntext/x-fassocone=first.desktop;\n[Default Applications]\ntext/x-fassocone=second.desktop\n");
    assertEquals(Optional.of(Path.of("second")), rig.opener(one));
    Util.write(list, "");
    Util.write(rig.root.resolve("sys/applications/viewer.desktop"), "[Desktop Entry]\nType=Application\nName=Viewer\nExec=viewer %f\nMimeType=Text/X-FassocOne;\n");
    assertEquals(Optional.of(Path.of("viewer")), rig.opener(one));
  }
  @Test void anIndexOfProgramsThatIsNotUtf8IsMadeAgain(){
    var before= rig.snapshot();
    var cache= home("applications/mimeinfo.cache");
    Util.write(cache, new byte[]{'[', 'A', ']', '\n', (byte)0xff, '\n'});
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Err.strCmp("[MIME Cache]\n[###]", read(cache));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(before, rig.snapshot());
  }
  @Test void aFileThatWouldGetTheSameBytesIsNotWritten(){
    var o1= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o1, rig.objective(two, "editor", 2)), List.of());
    var old= FileTime.fromMillis(946684800000L);
    var entry= home("applications/"+entry(o1));
    Util.ofV(() -> Files.setLastModifiedTime(entry, old));
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(two, "editor", 3)), List.of());
    assertEquals(old, Util.of(() -> Files.getLastModifiedTime(entry)));
  }
  @Test void eachChangeMakesTheFolderOfTheIconThemeNewer(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    var theme= home("icons/hicolor");
    var later= FileTime.fromMillis(System.currentTimeMillis() + 3_600_000);
    Util.ofV(() -> Files.setLastModifiedTime(theme, later));
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 2)), List.of());
    assertEquals(later.toMillis() + 1000, Util.of(() -> Files.getLastModifiedTime(theme)).toMillis());
  }
  @Test void aPackageWithoutTypesIsReplacedBySetExtensions(){
    Util.write(pack(), "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<mime-info xmlns=\"http://www.freedesktop.org/standards/shared-mime-info\"/>\n");
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(Rig.kept(o), rig.stored(familyId));
  }
  @Test void aFolderOfDataWithAPercentSignThatDidNotExistHoldsNothingOfTheFamilyIdAfterEradicateAll(){
    var data= rig.root.resolve("new/da%ta");
    rig.variables.put("XDG_DATA_HOME", data.toString());
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var e= data.resolve("applications/"+entry(o));
    Err.strCmp("[###]\nExec=\""+o.program().javaPath()+"\" %f\n[###]", read(e));
    assertEquals(List.of("[/tmp/a.fassocone]"), rig.launched(e, "/tmp/a.fassocone"));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(List.of(), Util.tree(data).stream().filter(p -> p.getFileName().toString().startsWith("fassoctest")).toList());
  }
  @Test void anEmptyListOfFoldersOfDataMeansTheFoldersOfTheSystem(){
    rig.variables.put("XDG_DATA_DIRS", "");
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(new Extension("csv"), "editor", 1)), List.of());
    Err.strCmp("[###]<mime-type type=\"text/csv\"><icon [###]", read(pack()));
  }
  @Test void aReleaseThatWouldRemoveAChoiceForATypeOfTheDeskOfAnotherExtensionIsNotAble(){
    Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-pair:*.fassocone\n50:text/x-pair:*.fassoctwo\n");
    var o= rig.objective(three, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Util.write(rig.root.resolve("config/mimeapps.list"), "[Default Applications]\ntext/x-pair="+entry(o)+"\n");
    var before= rig.snapshot();
    assertEquals("NotAble fassoctest [] [fassocone]", refused(() -> rig.fa(true).releaseExtensions(familyId, List.of(one))));
    assertEquals(before, rig.snapshot());
    Util.write(rig.root.resolve("config/mimeapps.list"), "");
  }
  @Test void aChangeKeepsTheChoicesOfThePersonForTheTypeOfAnotherFamilyId(){
    rig.fa(true).setExtensions(Rig.otherFamilyId, List.of(rig.objective(two, "viewer", 2)), List.of());
    var list= rig.root.resolve("config/mimeapps.list");
    var text= "[Added Associations]\napplication/x-fassocother.fassoctwo=viewer.desktop;\ntext/plain=viewer.desktop;\n";
    Util.write(list, text);
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(two, "editor", 1)), List.of());
    Err.strCmp(text+"[###]", read(list));
    rig.fa(true).releaseExtensions(familyId, List.of(two));
    assertEquals(text, read(list));
    Util.write(list, "");
  }
  @Test void anEmptyPackageOfTheFamilyIdIsDamagedDataOfTheFamilyId(){ damagedPart(false, _ -> ""); }
  @Test void aPackageOfTheFamilyIdWithNoTypeIsDamagedDataOfTheFamilyId(){ damagedPart(false, _ -> "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<mime-info xmlns=\"http://www.freedesktop.org/standards/shared-mime-info\">\n</mime-info>\n"); }
  @Test void aPackageOfTheFamilyIdWithAByteThatIsNotUtf8IsDamagedDataOfTheFamilyId(){ damagedPart(false, t -> t+"\u00ff"); }
  @Test void anEntryOfTheFamilyIdWithoutTheLineOfItsProgramIsDamagedDataOfTheFamilyId(){ damagedPart(true, t -> t.replaceFirst("Exec=.*\n", "")); }
  @Test void anEntryOfTheFamilyIdWithAByteThatIsNotUtf8IsDamagedDataOfTheFamilyId(){ damagedPart(true, t -> t+"\u00ff"); }
  @Test void eradicateAllRemovesTheTypeInUppercaseOfAnEarlierStateOfTheFamilyId(){
    var before= rig.snapshot();
    var o= rig.objective(two, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Util.write(pack(), read(pack()).replace("</mime-info>", "  <mime-type type=\"application/x-fassoctest.FASSOCONE\"><glob pattern=\"*.FASSOCONE\" weight=\"80\" case-sensitive=\"true\"/></mime-type>\n</mime-info>"));
    var e= home("applications/"+entry(o));
    Util.write(e, read(e).replace("MimeType=", "MimeType=application/x-fassoctest.FASSOCONE;"));
    Util.req(List.of("update-mime-database", home("mime").toString()));
    assertEquals(Optional.of(Path.of("viewer")), rig.opener(one));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(Optional.of(Path.of("viewer")), rig.opener(one));
    assertEquals(before, rig.snapshot());
  }
  @Test void aNewPictureIsWrittenOnlyUnderIconNamesOfTheFamilyId(){
    for (var icon : List.of("<icon name=\"text-plain\"/>", "")){
      rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
      Util.write(pack(), read(pack()).replaceFirst("<icon name=\"[^\"]*\"/>", icon));
      rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 2)), List.of());
      var icons= Util.tree(home("icons")).stream().filter(Files::isRegularFile).map(p -> p.getFileName().toString()).filter(n -> !n.startsWith("fassoctest_fassocone_")).toList();
      assertEquals(List.of(), icons, icon);
      rig.fa(true).eradicateAll(familyId);
    }
  }
  @Test void aLineOfTheChoicesForATypeOfTheFamilyIdLeavesFromEverySection(){
    for (var release : List.of(true, false)){
      var o= rig.objective(two, "editor", 1);
      rig.fa(true).setExtensions(familyId, List.of(o), List.of());
      var list= rig.root.resolve("config/mimeapps.list");
      Util.write(list, "[Removed Associations]\napplication/x-fassoctest.fassoctwo="+entry(o)+";\ntext/plain="+entry(o)+";other.desktop;\n");
      if (release){ rig.fa(true).releaseExtensions(familyId, List.of(two)); }
      else{ rig.fa(true).eradicateAll(familyId); }
      assertEquals("[Removed Associations]\ntext/plain="+(release ? entry(o)+";" : "")+"other.desktop;\n", read(list), "removed, release "+release);
      rig.fa(true).setExtensions(familyId, List.of(o), List.of());
      Util.write(list, "[Default Applications]\napplication/x-fassoctest.fassoctwo="+entry(o)+"\n");
      Util.ofV(() -> Files.delete(pack()));
      if (release){ rig.fa(true).releaseExtensions(familyId, List.of(two)); }
      else{ rig.fa(true).eradicateAll(familyId); }
      assertFalse(Files.exists(list), "default, release "+release);
      rig.fa(true).eradicateAll(familyId);
      Util.write(list, "");
    }
  }
  @Test void eradicateAllWithATypeOfTheDeskForTwoExtensionsEndsWithDone(){
    Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-pair:*.fassocone\n50:text/x-pair:*.fassoctwo\n");
    var o= rig.objective(three, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var list= rig.root.resolve("config/mimeapps.list");
    Util.write(list, "[Default Applications]\ntext/x-pair="+entry(o)+"\n");
    rig.fa(true).eradicateAll(familyId);
    assertFalse(Files.exists(list));
    assertEquals(List.of(), rig.stored(familyId));
    Util.write(list, "");
  }
  @Test void aReleaseOfAnExtensionWithNothingKeptChangesNoChoice(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    var list= rig.root.resolve("config/mimeapps.list");
    var text= "[Added Associations]\nimage/png=fassoctest_0123456789abcdef.desktop;\n";
    Util.write(list, text);
    var refreshes= rig.started.size();
    rig.fa(true).releaseExtensions(familyId, List.of(new Extension("zzz")));
    assertEquals(text, read(list));
    assertEquals(refreshes, rig.started.size());
    Util.write(list, "");
  }
  @Test void anotherFamilyIdKeepsItsObjectivesWithAProgramOfTheFamilyIdAndItsDamagedData(){
    var other= Rig.otherFamilyId;
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    var q= rig.objective(three, "viewer", 3);
    rig.fa(true).setExtensions(other, List.of(rig.objective(two, "editor", 2), q), List.of());
    var e= rig.entry(other, q);
    Util.write(e, read(e).replaceFirst("MimeType=.*", "MimeType=application/x-fassocother.zz;"));
    rig.fa(true).eradicateAll(familyId);
    assertTrue(Files.exists(e));
    Err.strCmp("[###]application/x-fassocother.fassocthree[###]", read(home("mime/packages/fassocother.xml")));
    Err.strCmp("[###]application/x-fassocother.fassoctwo[###]", read(home("mime/packages/fassocother.xml")));
  }
  @Test void onlyProgramsOfTheLoginSessionOfTheRefreshAreItsPrograms() throws Exception{
    var program= tmp.resolve("sessionprog");
    shell(program);
    var out= script("env DBUS_SESSION_BUS_ADDRESS=unix:path=/other '"+program+"' -c 'sleep 30; :' & a=$!; env DBUS_SESSION_BUS_ADDRESS=unix:path=/ours,guid=1 '"+program+"' -c 'sleep 30; :' & b=$!; sleep 0.5; [ \"$(mine -x sessionprog)\" = $b ] && echo ours; kill $a $b", "DBUS_SESSION_BUS_ADDRESS", "unix:path=/ours");
    assertEquals("ours\n", out);
  }
  @Test void aRefreshWithNoPlasmashellOfItsSessionDoesNotWaitForIt(){
    var out= script("exec 3>&1 >/dev/null; nudge(){ :; }; reopened(){ :; }; restarted(){ :; }; forget(){ :; }; mine(){ return 1; }; systemctl(){ echo \"systemctl $*\" >&3; [ \"$2\" = is-active ] && echo active; }; refresh x; echo returned >&3");
    assertEquals("systemctl --user is-active plasma-plasmashell.service\nreturned\n", out);
  }
  @Test void aPackageIsEditedTypeByType(){
    for (var shape : List.of("</mime-type><mime-type", ">\n<")){
      var o1= rig.objective(one, "editor", 1);
      var o2= rig.objective(two, "editor", 2);
      rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
      var text= read(pack());
      Util.write(pack(), shape.startsWith("<") ? text.replace("</mime-type>\n  <mime-type", shape) : text.replace("><", ">\n<"));
      rig.fa(true).releaseExtensions(familyId, List.of(one));
      assertEquals(Rig.kept(o2), rig.stored(familyId), shape);
      assertFalse(read(pack()).contains("fassocone"), shape);
      rig.fa(true).eradicateAll(familyId);
    }
  }
  @Test void theChoiceOfThePersonOfAProgramOfTheFamilyIdForATypeOfAnotherFamilyIdIsAnAssociationOfTheFamilyIdUntilItsRelease(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    rig.fa(true).setExtensions(Rig.otherFamilyId, List.of(rig.objective(two, "viewer", 2)), List.of());
    var list= rig.root.resolve("config/mimeapps.list");
    Util.write(list, "[Default Applications]\napplication/x-fassocother.fassoctwo="+entry(o)+"\n");
    assertEquals(Optional.of(o.program().javaPath()), rig.opener(two));
    assertEquals(List.of("fassoctest fassocone fassoctest "+o.program(), "fassoctest fassoctwo fassocother "+o.program(), "fassocother fassoctwo fassocother "+FileAssociations.path(rig.program("viewer"))), owned(_ -> true));
    rig.fa(true).releaseExtensions(familyId, List.of(two));
    assertFalse(Files.exists(list));
    assertEquals(List.of("fassoctest fassocone fassoctest "+o.program(), "fassocother fassoctwo fassocother "+FileAssociations.path(rig.program("viewer"))), owned(_ -> true));
    Util.write(list, "");
  }
  @Test void theChoiceOfThePersonOfAProgramOfTheFamilyIdForATypeOfAnotherFamilyIdStaysAfterTheEradicationOfTheOther(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    rig.fa(true).setExtensions(Rig.otherFamilyId, List.of(rig.objective(two, "viewer", 2)), List.of());
    Util.write(rig.root.resolve("config/mimeapps.list"), "[Default Applications]\napplication/x-fassocother.fassoctwo="+entry(o)+"\n");
    rig.fa(true).eradicateAll(Rig.otherFamilyId);
    assertEquals(Optional.of(o.program().javaPath()), rig.opener(two));
    assertEquals(List.of("fassoctest fassocone fassoctest "+o.program(), "fassoctest fassoctwo fassoctest "+o.program()), owned(_ -> true));
    rig.fa(true).eradicateAll(familyId);
    Util.write(rig.root.resolve("config/mimeapps.list"), "");
  }
  @Test void theChoiceOfThePersonOfAProgramOfTheFamilyIdStaysInEffectAfterTheReleaseOfTheOther(){
    var o= rig.objective(two, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    rig.fa(true).setExtensions(Rig.otherFamilyId, List.of(rig.objective(two, "viewer", 2)), List.of());
    Util.write(rig.root.resolve("config/mimeapps.list"), "[Default Applications]\napplication/x-fassoctest.fassoctwo="+entry(o)+"\n");
    assertEquals(Optional.of(o.program().javaPath()), rig.opener(two));
    rig.fa(true).releaseExtensions(Rig.otherFamilyId, List.of(two));
    assertTrue(rig.shows(familyId, o));
    rig.fa(true).eradicateAll(familyId);
  }
  @Test void theChoiceOfThePersonOfAProgramOfTheFamilyIdForATypeOfAnotherFamilyIdStaysAfterTheReleaseOfTheOther(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    rig.fa(true).setExtensions(Rig.otherFamilyId, List.of(rig.objective(two, "viewer", 2)), List.of());
    Util.write(rig.root.resolve("config/mimeapps.list"), "[Default Applications]\napplication/x-fassocother.fassoctwo="+entry(o)+"\n");
    rig.fa(true).releaseExtensions(Rig.otherFamilyId, List.of(two));
    assertEquals(Optional.of(o.program().javaPath()), rig.opener(two));
    assertEquals(List.of("fassoctest fassocone fassoctest "+o.program(), "fassoctest fassoctwo fassoctest "+o.program()), owned(_ -> true));
    rig.fa(true).eradicateAll(familyId);
    Util.write(rig.root.resolve("config/mimeapps.list"), "");
  }
  @Test void aReleaseOfAnExtensionTheFamilyIdNeverSetIsBlockedByAChoiceOfThePersonForATypeOfTwoExtensions(){
    Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-pair:*.fassoctwo\n50:text/x-pair:*.fassocthree\n");
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Util.write(rig.root.resolve("config/mimeapps.list"), "[Default Applications]\ntext/x-pair="+entry(o)+"\n");
    Err.strCmp("NotAble fassoctest [] [fassoctwo]", refused(() -> rig.fa(true).releaseExtensions(familyId, List.of(two))));
    Util.write(rig.root.resolve("config/mimeapps.list"), "");
  }
  @Test void aSubfolderThatCanNotBeReadIsLeftOutOfTheIndex(){
    var closed= home("applications/closed");
    Util.ofV(() -> Files.createDirectories(closed));
    assertTrue(closed.toFile().setReadable(false));
    try{
      rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
      assertEquals(1, rig.stored(familyId).size());
    }
    finally{ closed.toFile().setReadable(true); }
  }
  @Test void aReleaseLeavesTheEntriesAndTheChoicesOfOtherNamesThatRunAProgramOfTheFamilyId(){
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    rig.fa(true).setExtensions(Rig.otherFamilyId, List.of(rig.objective(two, "editor", 2)), List.of());
    var exec= "Exec=\""+o.program().javaPath()+"\" %f\n";
    Util.write(home("applications/userapp-editor-A1B2C3.desktop"), "[Desktop Entry]\nType=Application\nName=editor\n"+exec+"MimeType=text/x-fassocone;text/plain;\n");
    Util.write(home("applications/sub/editor.desktop"), "[Desktop Entry]\nType=Application\nName=editor\n"+exec+"MimeType=text/x-fassocone;\n");
    Util.write(rig.root.resolve("sys/applications/editor.desktop"), "[Desktop Entry]\nType=Application\nName=editor\n"+exec+"MimeType=text/x-fassocone;\n");
    Util.write(rig.root.resolve("config/mimeapps.list"), "[Default Applications]\ntext/x-fassocone=userapp-editor-A1B2C3.desktop;\ntext/plain=userapp-editor-A1B2C3.desktop;\napplication/x-fassocother.fassoctwo="+rig.entry(Rig.otherFamilyId, o).getFileName()+";\n");
    var before= rig.snapshot().lines().filter(l -> !l.contains("fassoctest") && !l.startsWith("home/mime/text")).toList();
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    rig.fa(true).eradicateAll(familyId);
    assertEquals(before, rig.snapshot().lines().filter(l -> !l.contains("fassoctest") && !l.startsWith("home/mime/text")).toList());
    Err.strCmp("[###]text/x-fassocone=sub-editor.desktop;userapp-editor-A1B2C3.desktop;\n", read(home("applications/mimeinfo.cache")));
    Util.write(rig.root.resolve("config/mimeapps.list"), "");
    Util.ofV(() -> Files.delete(rig.root.resolve("sys/applications/editor.desktop")));
  }
  @Test void theIndexOfProgramsNamesTheEntriesOfSubfoldersAsTheDeskDoes(){
    Util.write(home("applications/sub/x.desktop"), "[Desktop Entry]\nType=Application\nName=x\nExec=x %f\nMimeType=text/x-sub;\n");
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    Err.strCmp("[###]text/x-sub=sub-x.desktop;\n", read(home("applications/mimeinfo.cache")));
  }
  @Test void aSetKeepsTheBytesOfATypeOfAnotherNameInThePackageOfTheFamilyId(){
    var foreign= "  <mime-type type=\"text/x-fassocfour\"><comment>f\u00fcr</comment><glob pattern=\"*.fassocfour\"/></mime-type>\n";
    Util.write(pack(), "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<mime-info xmlns=\"http://www.freedesktop.org/standards/shared-mime-info\">\n"+foreign+"</mime-info>\n");
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    assertTrue(read(pack()).contains(foreign));
  }
  @Test void twoTypesOnOneLineOfThePackageAreReadEachOnItsOwn(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "editor", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    Util.write(pack(), read(pack()).replace("</mime-type>\n  <mime-type", "</mime-type><mime-type"));
    assertEquals(Rig.kept(o1, o2), rig.stored(familyId));
    rig.fa(true).setExtensions(Rig.otherFamilyId, List.of(rig.objective(three, "viewer", 3)), List.of());
    rig.fa(true).eradicateAll(familyId);
    assertEquals(List.of(), rig.stored(familyId));
  }
  @Test void anEntryNamedAfterTheFamilyIdLeavesWithEradicateAll(){
    var before= rig.snapshot();
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    Util.write(home("applications/fassoctest_0123456789abcdef.desktop"), "[Desktop Entry]\nType=Application\nName=other\nExec=other %f\n");
    rig.fa(true).eradicateAll(familyId);
    assertEquals(before, rig.snapshot());
  }
  private void damagedPart(boolean entry, java.util.function.UnaryOperator<String> damage){
    var before= rig.snapshot();
    for (var release : List.of(true, false)){
      var o1= rig.objective(one, "editor", 1);
      var o2= rig.objective(two, "editor", 1);
      rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
      var damaged= entry ? home("applications/"+entry(o1)) : pack();
      Util.write(damaged, damage.apply(new String(Util.content(damaged), StandardCharsets.ISO_8859_1)).getBytes(StandardCharsets.ISO_8859_1));
      if (!release){
        rig.fa(true).eradicateAll(familyId);
        assertEquals(before, rig.snapshot(), "eradicateAll");
        continue;
      }
      rig.fa(true).releaseExtensions(familyId, List.of(one));
      var left= rig.snapshot().lines().filter(l -> l.contains("fassoctest_")).toList();
      assertEquals(List.of(), left.stream().filter(l -> l.contains("fassocone")).toList(), "releaseExtensions");
      var text= new String(Util.content(home("applications/"+entry(o1))), StandardCharsets.ISO_8859_1);
      assertTrue(text.contains("fassoctwo") && !text.contains("fassocone"), text);
      assertFalse(new String(Util.content(pack()), StandardCharsets.ISO_8859_1).contains("fassocone"));
      rig.fa(true).eradicateAll(familyId);
    }
  }
  @Test void theRefreshIsStillTheLatestAfterItEndedAProgramAndReadItsSidePane(){
    var functions= LinuxAssociations.refreshScript.substring(LinuxAssociations.refreshScript.indexOf('\n') + 1, LinuxAssociations.refreshScript.indexOf("\nqueue="));
    var script= functions+"\nsleep 100 & p=$!\nqueue='"+rig.root.resolve("queue")+"'; ticket='1 2'; echo \"$ticket\" > \"$queue\"\nquitted $p '' 'kill $p'; tree thunar; latest && echo latest\n";
    var p= Util.of(new ProcessBuilder("sh", "-c", script).redirectError(java.lang.ProcessBuilder.Redirect.DISCARD)::start);
    assertEquals("latest\n", new String(Util.of(() -> p.getInputStream().readAllBytes())));
  }
  private String script(String body, String... env){
    var functions= LinuxAssociations.refreshScript.substring(LinuxAssociations.refreshScript.indexOf('\n') + 1, LinuxAssociations.refreshScript.indexOf("\nqueue="));
    var pb= new ProcessBuilder("sh", "-c", functions+"\n"+body).redirectError(java.lang.ProcessBuilder.Redirect.DISCARD);
    for (var i= 0; i < env.length; i += 2){ pb.environment().put(env[i], env[i + 1]); }
    var p= Util.of(pb::start);
    return new String(Util.of(() -> p.getInputStream().readAllBytes()));
  }
  @Test void theSearchForTheFoldersOfAWindowStartsFromTheResolvedHome() throws Exception{
    var real= Files.createDirectories(tmp.resolve("realhome"));
    var link= Files.createSymbolicLink(tmp.resolve("linkhome"), real);
    var sub= Files.createDirectories(real.resolve("work/sub"));
    var bin= Files.createDirectories(tmp.resolve("bin"));
    Util.write(bin.resolve("find"), "#!/bin/sh\necho \"$1\" >> '"+tmp.resolve("searched")+"'\nexec /usr/bin/find \"$@\"\n");
    Files.setPosixFilePermissions(bin.resolve("find"), java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
    try (var w= real.getFileSystem().newWatchService()){
      real.register(w, java.nio.file.StandardWatchEventKinds.ENTRY_CREATE);
      sub.register(w, java.nio.file.StandardWatchEventKinds.ENTRY_CREATE);
      var out= script("folders "+ProcessHandle.current().pid(), "HOME", link.toString(), "XDG_CONFIG_HOME", tmp.resolve("config").toString(), "PATH", bin+":"+System.getenv("PATH"));
      assertEquals(sub.toRealPath()+"\n", out);
    }
    assertEquals(real.toRealPath()+"\n", read(tmp.resolve("searched")));
  }
  @Test void theSidePaneOfPcmanfmShowsATreeOfFoldersInAnyProfile(){
    var config= tmp.resolve("config");
    Util.write(config.resolve("pcmanfm/LXDE/pcmanfm.conf"), "[ui]\nside_pane_mode=places\n");
    assertEquals("places\n", script("tree pcmanfm && echo tree || echo places", "XDG_CONFIG_HOME", config.toString()));
    Util.write(config.resolve("pcmanfm/default/pcmanfm.conf"), "[ui]\nside_pane_mode=dirtree\n");
    assertEquals("tree\n", script("tree pcmanfm && echo tree || echo places", "XDG_CONFIG_HOME", config.toString()));
  }
  @Test void theFoldersOfAWindowAreFoundWithOnlyTheToolsOfBusybox() throws Exception{
    org.junit.jupiter.api.Assumptions.assumeTrue(Files.exists(Path.of("/usr/bin/busybox")));
    var sub= Files.createDirectories(tmp.resolve("home/work/sub"));
    var bin= Files.createDirectories(tmp.resolve("busybox"));
    for (var tool : List.of("sh", "find", "realpath", "stat", "awk", "sed", "sort", "grep", "readlink", "timeout", "cat", "tr", "id")){ Files.createSymbolicLink(bin.resolve(tool), Path.of("/usr/bin/busybox")); }
    var functions= LinuxAssociations.refreshScript.substring(LinuxAssociations.refreshScript.indexOf('\n') + 1, LinuxAssociations.refreshScript.indexOf("\nqueue="));
    var pb= new ProcessBuilder("/usr/bin/busybox", "sh", "-c", functions+"\nfolders "+ProcessHandle.current().pid()).redirectError(java.lang.ProcessBuilder.Redirect.DISCARD);
    pb.environment().putAll(java.util.Map.of("HOME", tmp.resolve("home").toString(), "XDG_CONFIG_HOME", tmp.resolve("config").toString(), "PATH", bin.toString()));
    try (var w= sub.getFileSystem().newWatchService()){
      sub.register(w, java.nio.file.StandardWatchEventKinds.ENTRY_CREATE);
      var p= Util.of(pb::start);
      assertEquals(sub.toRealPath()+"\n", new String(Util.of(() -> p.getInputStream().readAllBytes())));
    }
  }
  @Test void aSetWhoseFilesAreInPlaceButNotInEffectIsAppliedAgain(){
    var o= rig.objective(two, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var globs= home("mime/globs2");
    var built= read(globs);
    Util.write(globs, "");
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(built, read(globs));
  }
  @Test void aRefreshEndsOnlyWhenTheFileManagerShowsItsFoldersAgain(){
    var out= script("exec 3>&1 >/dev/null; c=$(mktemp); echo 0 > $c; mine(){ echo 1; }; environ(){ echo HOME=/h; }; arguments(){ :; }; quitted(){ :; }; started(){ echo \"started $3\" >&3; }; folders(){ k=$(cat $c); echo $((k+1)) > $c; case $k in 1|2) ;; *) echo /some/folder;; esac; }; reopened thunar org.xfce.Thunar 'thunar --quit'; echo \"asked $(cat $c)\" >&3; rm $c");
    assertEquals("started /some/folder\nasked 4\n", out);
  }
  @Test void eachWindowOfAFileManagerOpensAgainOnlyAfterEachOfItsProcessesEndedThroughItsCommandToQuit() throws Exception{
    var program= tmp.resolve("fakefm");
    shell(program);
    var out= script("for w in /one /two; do '"+program+"' -c 'while :; do sleep 1; done' $w & sleep 0.2; done; folders(){ arguments $1 | tail -n 1; }; started(){ mine -x fakefm >/dev/null && echo \"$1 started while running\" || echo \"$1 started $3\"; }; quit(){ echo quit; (sleep 6; kill $p) & }; reopened fakefm '' quit");
    assertEquals("quit\nquit\nfakefm started -c\nwhile :; do sleep 1; done\nfakefm started /one\n/two\n", out);
  }
  @Test void aProgramThatTheSessionAlreadyStartedAgainIsNotStartedTwice() throws Exception{
    var program= tmp.resolve("fakedesk");
    shell(program);
    var out= script("exec 3>&1 >/dev/null; d(){ '"+program+"' -c 'while :; do sleep 1; done' & }; d; started(){ echo started >&3; }; bySession(){ d; sleep 0.5; kill $p; }; alone(){ kill $p; }; restarted fakedesk '' bySession; echo next >&3; restarted fakedesk '' alone");
    assertEquals("next\nstarted\n", out);
  }
  @Test void aProgramThatStartsAgainStartsInTheHomeFolder() throws Exception{
    assertEquals(Path.of(System.getenv("HOME")).toRealPath()+"\n", script("started sh \"PATH=$PATH\" '-c\npwd -P'; wait"));
  }
  private String nudged(String owner) throws Exception{
    var bin= Files.createDirectories(tmp.resolve("bin"));
    var log= tmp.resolve("gdbus.log");
    var fakes= Map.of("gdbus", "echo \"$1 $8\" >> '"+log+"'; [ \"$1\" = introspect ] && echo '  node 1 {'; [ \"$8\" = org.gtk.Actions.List ] && echo \"(['reload'],)\"; :",
      "dbus-send", "case \"$*\" in *GetConnectionUnixProcessID*) [ -n '"+owner+"' ] && echo '   uint32 "+owner+"';; esac; :", "gsettings", ":", "dconf", ":");
    for (var f : fakes.entrySet()){
      Util.write(bin.resolve(f.getKey()), "#!/bin/sh\n"+f.getValue()+"\n");
      Files.setPosixFilePermissions(bin.resolve(f.getKey()), java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
    }
    script("nudge", "PATH", bin+":"+System.getenv("PATH"));
    return Files.exists(log) ? Files.readString(log) : "";
  }
  @Test void theRefreshDoesNotStartGnomeFiles() throws Exception{ assertEquals("", nudged("")); }
  @Test void theRefreshReloadsEachWindowOfGnomeFilesAndListsTheWindowsOnce() throws Exception{
    assertEquals("introspect \ncall org.gtk.Actions.List\ncall org.gtk.Actions.Activate\n", nudged("4242"));
  }
  private String quitting(String body) throws Exception{
    var program= tmp.resolve("fakeprog");
    shell(program);
    var bin= Files.createDirectories(tmp.resolve("bin"));
    Util.write(bin.resolve("dbus-send"), "#!/bin/sh\necho \"   uint32 $(cat '"+tmp.resolve("owner")+"' 2>/dev/null)\"\n");
    Files.setPosixFilePermissions(bin.resolve("dbus-send"), java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
    return script("d='"+tmp+"'; '"+program+"' -c 'while :; do sleep 1; done' & p=$!\n"+body+"\nquitted $p org.example.Fake quit; cat \"$d/log\"", "PATH", bin+":"+System.getenv("PATH"));
  }
  @Test void aQuitIsSentOnlyOnceTheProgramOwnsItsBusName() throws Exception{
    var out= quitting("echo 0 > $d/step; quit(){ echo \"quit $(cat $d/step)\" >> $d/log; kill $p; }; (sleep 1; echo 1 > $d/step; echo $p > $d/owner) &");
    assertEquals("quit 1\n", out);
  }
  @Test void aQuitThatFailsIsSentAgainOnlyOnceTheProgramOwnsItsBusNameAgain() throws Exception{
    var out= quitting("echo $p > $d/owner; n=0; quit(){ n=$((n+1)); echo \"quit $n, owner $(cat $d/owner)\" >> $d/log; [ $n = 1 ] || { kill $p; return 0; }; : > $d/owner; (sleep 1; echo $p > $d/owner) & return 1; }");
    Err.strCmp("quit 1, owner [###]\nquit 2, owner [###]\n", out);
  }
  private String plasma(String monitor, String shell) throws Exception{
    var bin= Files.createDirectories(tmp.resolve("bin"));
    Util.write(bin.resolve("dbus-monitor"), "#!/bin/sh\necho ready\n"+monitor+"\nexec sleep 100\n");
    Files.setPosixFilePermissions(bin.resolve("dbus-monitor"), java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
    return script("exec 3>&1 >/dev/null; nudge(){ :; }; reopened(){ :; }; restarted(){ :; }; forget(){ :; }; mine(){ [ \"$2\" = plasmashell ] && echo 4242; }; quitted(){ echo \"quit $1 $2\" >&3; }; "+shell+" 3>&- & q=$!; systemctl(){ echo \"systemctl $*\" >&3; [ \"$2\" = is-active ] && echo active; [ \"$2\" = show ] && echo $q; }; refresh x; kill $q; echo returned >&3", "PATH", bin+":"+System.getenv("PATH"), "XDG_RUNTIME_DIR", tmp.toString());
  }
  @Test void plasmashellStartsAgainAlsoAfterManyRefreshesCloseTogether() throws Exception{
    var out= plasma("echo 'method call member=setStage'", "sleep 100");
    assertEquals("systemctl --user is-active plasma-plasmashell.service\nquit 4242 org.kde.plasmashell\nsystemctl --user reset-failed plasma-plasmashell.service\nsystemctl --user start plasma-plasmashell.service\nsystemctl --user show -p MainPID --value plasma-plasmashell.service\nreturned\n", out);
  }
  @Test void theRefreshEndsOnlyOncePlasmashellCompletedItsStart() throws Exception{
    var out= plasma("sleep 1; echo stage >> '"+tmp.resolve("log")+"'; echo 'method call member=setStage'", "sleep 100");
    assertTrue(out.endsWith("returned\n"));
    assertEquals("stage\n", Files.readString(tmp.resolve("log")));
  }
  @Test void theRefreshEndsWhenPlasmashellEndsBeforeCompletingItsStart() throws Exception{
    var out= plasma("", "sleep 1");
    assertTrue(out.endsWith("returned\n"));
  }
  @Test void onlyTheDeepestWatchedFoldersOpenAgain() throws Exception{
    var home= Files.createDirectories(tmp.resolve("home"));
    var outer= Files.createDirectories(home.resolve("fa"));
    var middle= Files.createDirectories(outer.resolve("sub"));
    var deepest= Files.createDirectories(middle.resolve("subsub"));
    var other= Files.createDirectories(home.resolve("fb"));
    try (var w= home.getFileSystem().newWatchService()){
      for (var d : List.of(outer, middle, deepest, other)){ d.register(w, java.nio.file.StandardWatchEventKinds.ENTRY_CREATE); }
      var out= script("folders "+ProcessHandle.current().pid(), "HOME", home.toString(), "XDG_CONFIG_HOME", tmp.resolve("config").toString());
      assertEquals(List.of(deepest.toRealPath().toString(), other.toRealPath().toString()), out.lines().sorted().toList());
    }
  }
  @Test void noPlaceOfTheSidePaneNoHiddenFolderAndNoTrashOpenAgain() throws Exception{
    var home= Files.createDirectories(tmp.resolve("home"));
    var config= Files.createDirectories(tmp.resolve("config"));
    Util.write(config.resolve("user-dirs.dirs"), "XDG_MUSIC_DIR=\"$HOME/Music\"\n");
    Util.write(config.resolve("gtk-3.0/bookmarks"), home.toUri()+"bm%20x Bookmark\n");
    var places= List.of("Desktop", "Music", "bm x", ".hidden/x", ".local/share/Trash/files", "fb");
    try (var w= home.getFileSystem().newWatchService()){
      home.register(w, java.nio.file.StandardWatchEventKinds.ENTRY_CREATE);
      for (var d : places){ Files.createDirectories(home.resolve(d)).register(w, java.nio.file.StandardWatchEventKinds.ENTRY_CREATE); }
      var out= script("folders "+ProcessHandle.current().pid(), "HOME", home.toString(), "XDG_CONFIG_HOME", config.toString());
      assertEquals(home.resolve("fb").toRealPath()+"\n", out);
    }
  }
  @Test void forPcmanfmQtTheFoldersOfThePersonOtherThanTheDesktopOpenAgain() throws Exception{
    var home= Files.createDirectories(tmp.resolve("home"));
    var config= Files.createDirectories(tmp.resolve("config"));
    Util.write(config.resolve("user-dirs.dirs"), "XDG_MUSIC_DIR=\"$HOME/Music\"\nXDG_DESKTOP_DIR=\"$HOME/Bureau\"\n");
    try (var w= home.getFileSystem().newWatchService()){
      for (var d : List.of("Music", "Bureau")){ Files.createDirectories(home.resolve(d)).register(w, java.nio.file.StandardWatchEventKinds.ENTRY_CREATE); }
      var pid= ProcessHandle.current().pid();
      assertEquals(home.resolve("Music").toRealPath()+"\n", script("folders "+pid+" pcmanfm-qt", "HOME", home.toString(), "XDG_CONFIG_HOME", config.toString()));
      assertEquals("", script("folders "+pid+" thunar", "HOME", home.toString(), "XDG_CONFIG_HOME", config.toString()));
    }
  }
  @Test void aFolderNamedDesktopOtherThanTheFolderOfTheDesktopOpensAgain() throws Exception{
    var home= Files.createDirectories(tmp.resolve("home"));
    var config= Files.createDirectories(tmp.resolve("config"));
    Util.write(config.resolve("user-dirs.dirs"), "XDG_DESKTOP_DIR=\"$HOME/Bureau\"\n");
    try (var w= home.getFileSystem().newWatchService()){
      for (var d : List.of("Desktop", "Bureau")){ Files.createDirectories(home.resolve(d)).register(w, java.nio.file.StandardWatchEventKinds.ENTRY_CREATE); }
      var pid= ProcessHandle.current().pid();
      assertEquals(home.resolve("Desktop").toRealPath()+"\n", script("folders "+pid+" thunar", "HOME", home.toString(), "XDG_CONFIG_HOME", config.toString()));
      Files.delete(config.resolve("user-dirs.dirs"));
      assertEquals(home.resolve("Bureau").toRealPath()+"\n", script("folders "+pid+" thunar", "HOME", home.toString(), "XDG_CONFIG_HOME", config.toString()));
    }
  }
  @Test void aFolderThePersonDoesNotOwnDoesNotOpenAgain() throws Exception{
    var home= Files.createDirectories(tmp.resolve("home"));
    try (var w= home.getFileSystem().newWatchService()){
      Files.createDirectories(home.resolve("fb")).register(w, java.nio.file.StandardWatchEventKinds.ENTRY_CREATE);
      assertEquals(home.resolve("fb").toRealPath()+"\n", script("folders "+ProcessHandle.current().pid(), "HOME", home.toString(), "XDG_CONFIG_HOME", tmp.resolve("config").toString()));
      assertEquals("", script("me=0; folders "+ProcessHandle.current().pid(), "HOME", home.toString(), "XDG_CONFIG_HOME", tmp.resolve("config").toString()));
    }
  }
  @Test void noFolderOpensAgainWhenTheSidePaneShowsATree() throws Exception{
    var bin= Files.createDirectories(tmp.resolve("bin"));
    var fakes= Map.of("xfconf-query", "echo ThunarTreePane", "gsettings", "case \"$3\" in start-with-sidebar) echo true;; *) echo \"'tree'\";; esac");
    for (var f : fakes.entrySet()){
      Util.write(bin.resolve(f.getKey()), "#!/bin/sh\n"+f.getValue()+"\n");
      Files.setPosixFilePermissions(bin.resolve(f.getKey()), java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
    }
    var out= script("tree thunar && echo thunar; tree nemo && echo nemo; tree caja || echo caja", "PATH", bin+":"+System.getenv("PATH"));
    assertEquals("thunar\nnemo\ncaja\n", out);
    var reopen= "mine(){ echo 1; }; environ(){ echo HOME=/h; }; arguments(){ :; }; folders(){ echo /some/folder; }; quitted(){ :; }; started(){ echo \"started $3\"; }; reopened thunar org.xfce.Thunar 'thunar --quit'";
    assertEquals("", script(reopen, "PATH", bin+":"+System.getenv("PATH")));
    Util.write(bin.resolve("xfconf-query"), "#!/bin/sh\necho ThunarShortcutsPane\n");
    assertEquals("started /some/folder\n", script(reopen, "PATH", bin+":"+System.getenv("PATH")));
  }
  @Test void theRefreshLocksItsRuntimeFolder() throws Exception{
    var first= LinuxAssociations.refreshScript.substring(0, LinuxAssociations.refreshScript.indexOf('\n') + 1);
    var pb= new ProcessBuilder("sh", "-c", first+"flock 9 && touch '"+tmp.resolve("locked")+"'\n");
    pb.environment().put("XDG_RUNTIME_DIR", tmp.toString());
    Util.of(pb::start).waitFor();
    assertTrue(Files.exists(tmp.resolve("locked")));
  }
  @Test void theRefreshReloadsTheDesktopOfXfceAlsoInItsSecondPass() throws Exception{
    var bin= Files.createDirectories(tmp.resolve("bin"));
    var log= tmp.resolve("xfdesktop.log");
    var fakes= Map.of("xfdesktop", "[ \"$1\" = --version ] && echo 'This is xfdesktop version 4.20.1, running on Xfce 4.20.' || echo \"$*\" >> '"+log+"'", "dbus-send", ":", "gdbus", ":", "gsettings", ":", "systemctl", ":");
    for (var f : fakes.entrySet()){
      Util.write(bin.resolve(f.getKey()), "#!/bin/sh\n"+f.getValue()+"\n");
      Files.setPosixFilePermissions(bin.resolve(f.getKey()), java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
    }
    var stubbed= LinuxAssociations.refreshScript.replace("\nqueue=", "\nsleep(){ :; }; reopened(){ :; }; restarted(){ :; }; forget(){ :; }; mine(){ [ \"$2\" = xfdesktop ]; }\nqueue=");
    var pb= new ProcessBuilder("sh", "-c", stubbed, "sh", "");
    pb.environment().put("XDG_RUNTIME_DIR", Files.createDirectories(tmp.resolve("runtime")).toString());
    pb.environment().put("PATH", bin+":"+System.getenv("PATH"));
    assertEquals(0, Util.of(pb::start).waitFor());
    assertEquals("--reload\n--reload\n", Files.readString(log));
  }
  @Test void theRefreshesOfTwoCallsLeaveNoFileInTheRuntimeFolder() throws Exception{
    var stubbed= LinuxAssociations.refreshScript.replace("\nqueue=", "\nrefresh(){ :; }; nudge(){ :; }; forget(){ :; }; sleep(){ :; }\nqueue=");
    var runtime= Files.createDirectories(tmp.resolve("runtime"));
    var refreshes= new ArrayList<Process>();
    for (var deleted : List.of("", "a.desktop")){
      var pb= new ProcessBuilder("sh", "-c", stubbed, "sh", deleted);
      pb.environment().put("XDG_RUNTIME_DIR", runtime.toString());
      refreshes.add(Util.of(pb::start));
    }
    for (var p : refreshes){ assertEquals(0, p.waitFor()); }
    assertEquals(List.of(), Util.entries(runtime));
  }
  @Test void theSearchStopsOnceEveryFolderIsFound() throws Exception{
    var root= Files.createDirectories(tmp.resolve("root/a/b"));
    var bin= Files.createDirectories(tmp.resolve("bin"));
    var inode= Files.getAttribute(root, "unix:ino").toString();
    var dev= Util.of(() -> new ProcessBuilder("stat", "-c", "%d", tmp.resolve("root").toString()).start().inputReader().readLine());
    Util.write(bin.resolve("find"), "#!/bin/sh\necho '"+inode+" "+dev+" "+root+"'\nexec sleep 100\n");
    Files.setPosixFilePermissions(bin.resolve("find"), java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
    var t0= System.nanoTime();
    var out= script("me=$(id -u); found '"+tmp.resolve("root")+"' x "+inode, "PATH", bin+":"+System.getenv("PATH"));
    assertEquals(inode+" "+dev+" "+root+"\n", out);
    assertTrue(System.nanoTime() - t0 < 30_000_000_000L);
  }
  @Test void eachSettingThatANudgeFlipsEndsAtTheValueOfThePerson(){
    var functions= LinuxAssociations.refreshScript.substring(LinuxAssociations.refreshScript.indexOf('\n') + 1, LinuxAssociations.refreshScript.indexOf("\nqueue="));
    var fakes= """
      D='%s'
      path(){ case "$1" in org.gtk.gtk4.Settings.FileChooser) echo /org/gtk/gtk4/settings/file-chooser/;; org.gtk.Settings.FileChooser) echo /org/gtk/settings/file-chooser/;; org.mate.caja.preferences) echo /org/mate/caja/preferences/;; org.gnome.shell.extensions.ding) echo /org/gnome/shell/extensions/ding/;; io.elementary.files.preferences) echo /io/elementary/files/preferences/;; *) return 1;; esac; }
      fallback(){ case "$1 $2" in "io.elementary.files.preferences show-local-thumbnails") echo true;; *" show-hidden"|*" show-backup-files"|*" show-link-emblem") echo false;; *) return 1;; esac; }
      stored(){ echo "$D/$(echo "$1" | tr / _)"; }
      gsettings(){
        case "$1" in
          list-schemas) for s in org.gtk.gtk4.Settings.FileChooser org.gtk.Settings.FileChooser org.mate.caja.preferences org.gnome.shell.extensions.ding io.elementary.files.preferences; do echo "$s $(path $s)"; done;;
          get) fallback "$2" "$3" >/dev/null || return 1; f=$(stored "$(path "$2")$3"); if [ -f "$f" ]; then cat "$f"; else fallback "$2" "$3"; fi;;
          set) echo "$4" > "$(stored "$(path "$2")$3")"; echo "set $2 $3" >> "$D/written";;
          reset) rm -f "$(stored "$(path "$2")$3")";;
        esac
      }
      dconf(){ f=$(stored "$2"); [ -f "$f" ] && cat "$f"; }
      sleep(){ :; }
      mkdir "$D/bin"; printf '#!/bin/sh\necho "   uint32 1"\n' > "$D/bin/dbus-send"; chmod +x "$D/bin/dbus-send"; PATH="$D/bin:$PATH"
      gdbus(){ case "$1" in introspect) printf 'node /org/gnome/Nautilus/window {\n  node 1 {\n  };\n  node 3 {\n  };\n};\n';; call) echo "$*" >> "$D/written"; case "$*" in *Actions.List*) [ -n "$noreload" ] || echo "(['close', 'reload'],)";; *Actions.Activate*) [ -z "$writeback" ] || gsettings set org.mate.caja.preferences show-backup-files true;; esac;; esac; }
      """;
    var keys= List.of("org.gtk.gtk4.Settings.FileChooser show-hidden", "org.gtk.Settings.FileChooser show-hidden", "org.mate.caja.preferences show-backup-files", "org.gnome.shell.extensions.ding show-link-emblem", "io.elementary.files.preferences show-local-thumbnails");
    var report= String.join("", keys.stream().map(k -> "set -- "+k+"; echo \"$(gsettings get $1 $2) $([ -f \"$(stored \"$(path $1)$2\")\" ] && echo set || echo unset)\"\n").toList());
    for (var start: List.of("", "gsettings set org.gtk.gtk4.Settings.FileChooser show-hidden true; gsettings set org.gtk.Settings.FileChooser show-hidden true; gsettings set org.mate.caja.preferences show-backup-files true; gsettings set org.gnome.shell.extensions.ding show-link-emblem true; gsettings set io.elementary.files.preferences show-local-thumbnails false\n",
        "gsettings set org.gtk.gtk4.Settings.FileChooser show-hidden false; gsettings set org.gtk.Settings.FileChooser show-hidden false; gsettings set org.mate.caja.preferences show-backup-files false; gsettings set org.gnome.shell.extensions.ding show-link-emblem false; gsettings set io.elementary.files.preferences show-local-thumbnails true\n",
        "writeback=1\n", "noreload=1\n")){
      var dir= Util.of(() -> Files.createTempDirectory(rig.root, "dconf"));
      var script= functions+"\n"+fakes.formatted(dir)+start+report+"rm -f \"$D/written\"; nudge >/dev/null\n"+report+"cat \"$D/written\"\n";
      var p= Util.of(new ProcessBuilder("sh", "-c", script).redirectError(java.lang.ProcessBuilder.Redirect.DISCARD)::start);
      var lines= new String(Util.of(() -> p.getInputStream().readAllBytes())).lines().toList();
      assertEquals(lines.subList(0, 5), lines.subList(5, 10));
      var written= lines.subList(10, lines.size());
      var reload= !start.startsWith("noreload");
      assertEquals(reload ? List.of() : List.of("set org.gtk.gtk4.Settings.FileChooser show-hidden"), written.stream().filter(l -> l.contains("show-hidden")).toList());
      assertEquals(reload ? List.of(1, 3) : List.of(), written.stream().filter(l -> l.contains("org.gtk.Actions.Activate reload")).map(l -> Integer.parseInt(l.replaceAll(".*/window/([0-9]+) .*", "$1"))).toList());
    }
  }
  @Test void typeNamesThatDifferInCapitalLettersAreDifferentTypes(){
    Util.write(rig.root.resolve("sys/mime/globs2"), "50:Text/X-FassocOne:*.fassocone\n");
    var list= rig.root.resolve("config/mimeapps.list");
    Util.write(list, "[Default Applications]\nText/X-Fassocone=viewer.desktop;\ntext/plain=viewer.desktop;\n");
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals("[Default Applications]\nText/X-FassocOne="+entry(o)+"\nText/X-Fassocone=viewer.desktop;\ntext/plain=viewer.desktop;\n", read(list));
    assertEquals(Rig.kept(o), Rig.inEffect(familyId));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals("[Default Applications]\nText/X-Fassocone=viewer.desktop;\ntext/plain=viewer.desktop;\n", read(list));
    Util.write(list, "");
  }
  @Test void spacesAroundTheEqualSignOfAChoiceAreTheSameChoice(){
    var list= rig.root.resolve("config/mimeapps.list");
    Util.write(list, "[Default Applications]\ntext/x-fassocone = viewer.desktop;\n");
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals("[Default Applications]\ntext/x-fassocone="+entry(o)+";viewer.desktop;\n", read(list));
    Util.write(list, "[Default Applications]\ntext/x-fassocone = "+entry(o)+"\ntext/plain = "+entry(o)+";\n");
    assertEquals(List.of(Kept.of(o), new Kept("txt", o.program())), rig.given(familyId));
    rig.fa(true).eradicateAll(familyId);
    assertFalse(Files.exists(list));
  }
  @Test void anEntryOfAnotherNameForTheTypeOfTheFamilyIdLosesToTheChoiceOfTheFamilyId(){
    var o= rig.objective(two, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Util.write(home("applications/aaa.desktop"), "[Desktop Entry]\nType=Application\nName=a\nExec=\""+rig.program("a")+"\" %f\nMimeType=application/x-fassoctest.fassoctwo;\n");
    assertEquals(Rig.kept(o), Rig.inEffect(familyId));
    var list= rig.root.resolve("config/mimeapps.list");
    var added= "[Added Associations]\napplication/x-fassoctest.fassoctwo=aaa.desktop;\n";
    Util.write(list, added);
    assertEquals(List.of(), Rig.inEffect(familyId));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(added+"[Default Applications]\napplication/x-fassoctest.fassoctwo="+entry(o)+"\n", read(list));
    assertEquals(Rig.kept(o), Rig.inEffect(familyId));
    rig.fa(true).releaseExtensions(familyId, List.of(two));
    assertEquals(Optional.of(rig.program("a")), rig.opener(two));
    Util.write(list, "");
    Util.ofV(() -> Files.delete(home("applications/aaa.desktop")));
  }
  @Test void setExtensionsAfterAnEntryOfAnotherNameWinsTheExtensionAndReleaseExtensionsGivesTheExtensionBack(){
    var o= rig.objective(two, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var other= rig.program("otherprogram");
    Util.write(home("applications/aaa.desktop"), "[Desktop Entry]\nType=Application\nName=a\nExec=\""+other+"\" %f\nMimeType=application/x-fassoctest.fassoctwo;\n");
    Util.write(rig.root.resolve("config/mimeapps.list"), "[Default Applications]\napplication/x-fassoctest.fassoctwo=aaa.desktop;\n");
    var given= rig.fa(true).associations().stream().filter(a -> a.familyId().name().equals("aaa.desktop")).map(Rig::kept).toList();
    assertEquals(List.of(new Kept(two.name(), FileAssociations.path(other))), given);
    assertEquals(List.of(), Rig.inEffect(familyId));
    assertEquals(Optional.of(other), rig.opener(two));
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(Optional.of(o.program().javaPath()), rig.opener(two));
    assertEquals(List.of(Kept.of(o)), rig.given(familyId));
    rig.fa(true).releaseExtensions(familyId, List.of(two));
    assertEquals(given, rig.fa(true).associations().stream().filter(a -> a.familyId().name().equals("aaa.desktop")).map(Rig::kept).toList());
    assertEquals(Optional.of(other), rig.opener(two));
    Util.write(rig.root.resolve("config/mimeapps.list"), "");
    Util.ofV(() -> Files.delete(home("applications/aaa.desktop")));
  }
  @Test void theIconOfAnAssociationShowsAsTheNameOfTheIconOfItsType(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    assertEquals(List.of("fassoctest_fassocone_"+Util.hash(Rig.png(1, 256))), rig.fa(true).associations().stream().filter(a -> a.familyId().equals(familyId)).map(a -> a.icon().toString()).toList());
  }
  @Test void anEntryOfAnotherNameWhoseFileNameIsNotUtf8IsWrittenInTheIndexByteForByte(){
    var hand= rig.raw("home/applications/caf%E9.desktop");
    Util.write(hand, "[Desktop Entry]\nType=Application\nName=c\nExec=c %f\nMimeType=text/x-cafe;\n");
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    Err.strCmp("[###]text/x-cafe=caf\u00e9.desktop;[###]", new String(Util.content(home("applications/mimeinfo.cache")), java.nio.charset.StandardCharsets.ISO_8859_1));
    Util.ofV(() -> Files.delete(hand));
  }
  @Test void anEntryOfAnotherNameWithBlanksAroundTheEqualSignOfItsTypesStaysInTheIndex(){
    Util.write(home("applications/hand.desktop"), "[Desktop Entry]\nType=Application\nName=h\nExec=h %f\nMimeType = text/x-hand;\n");
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    Err.strCmp("[###]text/x-hand=hand.desktop;[###]", read(home("applications/mimeinfo.cache")));
  }
  @Test void aListOfChoicesNamedAfterTheDeskIsEdited(){
    rig.variables.put("XDG_CURRENT_DESKTOP", "X-Test");
    var list= rig.root.resolve("config/x-test-mimeapps.list");
    var text= "[Added Associations]\ntext/x-fassocone=viewer.desktop;\n";
    Util.write(list, text);
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(text+"[Default Applications]\ntext/x-fassocone="+entry(o)+"\n", read(list));
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    assertEquals(text, read(list));
    Util.write(list, "");
  }
  @Test void aProgramNamedLikeTheLauncherOfAnotherProgramIsTheProgramOfItsEntry(){
    var o= rig.objective(one, "fassoctest_0123456789abcdef", 1);
    rig.fa(true).setExtensions(familyId, List.of(), List.of(o));
    rig.fa(true).setExtensions(familyId, List.of(), List.of(o));
    assertEquals(List.of(List.of(o)), rig.asked);
    assertEquals(List.of(Kept.of(o)), rig.given(familyId));
  }
  @Test void theIconsOfAnotherFamilyIdStayWhenTheFamilyIdLosesAnotherExtension(){
    rig.fa(true).setExtensions(Rig.otherFamilyId, List.of(rig.objective(one, "viewer", 2), rig.objective(two, "viewer", 3)), List.of());
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1), rig.objective(two, "editor", 4)), List.of());
    rig.fa(true).releaseExtensions(familyId, List.of(one));
    for (var kept : List.of("fassocother_fassocone_"+Util.hash(Rig.png(2, 256)), "fassocother_fassoctwo_"+Util.hash(Rig.png(3, 256)))){ assertTrue(Files.isRegularFile(home("icons/hicolor/256x256/mimetypes/"+kept+".png")), kept); }
  }
  @Test void aPackageOfThePersonKeepsTheDatabaseOfTypesAfterTheLastFamilyIdLeft(){
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(one, "editor", 1)), List.of());
    Util.write(home("mime/packages/person.xml"), "<?xml version=\"1.0\"?>\n<mime-info xmlns=\"http://www.freedesktop.org/standards/shared-mime-info\"><mime-type type=\"text/x-person\"><glob pattern=\"*.person\"/></mime-type></mime-info>\n");
    rig.fa(true).eradicateAll(familyId);
    assertTrue(Files.isRegularFile(home("mime/globs2")));
  }
  @Test void aChoiceOfAnEntryOfTheFamilyIdThatIsNotInEffectLeavesWithEradicateAll(){
    var o1= rig.objective(one, "editor", 1);
    var o2= rig.objective(two, "viewer", 2);
    rig.fa(true).setExtensions(familyId, List.of(o1, o2), List.of());
    var e= home("applications/"+entry(o2));
    Util.write(e, read(e)+"Comment=x\n");
    var list= rig.root.resolve("config/mimeapps.list");
    Util.write(list, "[Added Associations]\ntext/plain="+entry(o2)+";\n");
    rig.fa(true).eradicateAll(familyId);
    assertEquals("[Added Associations]\n", read(list));
  }
  @Test void aFamilyIdOfAnEntryInAFolderOfDataOfTheSystemIsNotAble(){
    var system= rig.root.resolve("sys/applications/otherprogram.desktop");
    Util.write(system, "[Desktop Entry]\nType=Application\nName=o\nExec=\""+rig.program("otherprogram")+"\" %f\nMimeType=text/x-fassocone;\n");
    var given= rig.fa(true).associations();
    assertEquals(List.of("otherprogram.desktop"), given.stream().map(a -> a.familyId().name()).toList());
    var f= given.getFirst().familyId();
    var before= rig.snapshot();
    Rig.withReadOnly(system, () -> {
      assertEquals("NotAble otherprogram.desktop ["+system+"] []", refused(() -> rig.fa(true).releaseExtensions(f, List.of(one))));
      assertEquals("NotAble otherprogram.desktop ["+system+"] []", refused(() -> rig.fa(true).eradicateAll(f)));
    });
    assertEquals(before, rig.snapshot());
    assertEquals(given.stream().map(Rig::kept).toList(), rig.fa(true).associations().stream().map(Rig::kept).toList());
  }
  @Test void aFamilyIdOfAnEntryOfTheDeskReleasesTheTypesOfItsEntryAndItsChoices(){
    Util.write(rig.root.resolve("sys/mime/globs2"), "50:text/x-fassocone:*.fassocone\n50:text/x-pair:*.fassoctwo\n50:text/x-pair:*.fassocthree\n");
    var e= home("applications/otherprogram.desktop");
    Util.write(e, "[Desktop Entry]\nType=Application\nName=o\nExec=\""+rig.program("otherprogram")+"\" %f\nMimeType=text/x-fassocone;text/x-pair;\n");
    var list= rig.root.resolve("config/mimeapps.list");
    Util.write(list, "[Added Associations]\ntext/x-fassocone=otherprogram.desktop;viewer.desktop;\n");
    var given= rig.fa(true).associations();
    assertEquals(List.of("fassocone", "fassocthree", "fassoctwo"), given.stream().map(a -> a.extension().name()).toList());
    var f= given.getFirst().familyId();
    assertEquals("otherprogram.desktop", f.name());
    assertEquals("NotAble otherprogram.desktop [] [fassoctwo]", refused(() -> rig.fa(true).releaseExtensions(f, List.of(two))));
    rig.fa(true).releaseExtensions(f, List.of(one));
    assertEquals("[Added Associations]\ntext/x-fassocone=viewer.desktop;\n", read(list));
    Err.strCmp("[###]\nMimeType=text/x-pair;", read(e));
    assertEquals(given.subList(1, 3).stream().map(Rig::kept).toList(), rig.given(f));
    rig.fa(true).eradicateAll(f);
    assertFalse(Files.exists(e));
    assertEquals(List.of(), rig.given(f));
  }
  @Test void anAssociationIsOwnedByTheNameThatDeclaresItsTypeOrElseByItsFamilyId(){
    Util.write(home("applications/otherprogram.desktop"), "[Desktop Entry]\nType=Application\nName=o\nExec=\""+rig.program("otherprogram")+"\" %f\nMimeType=text/x-fassocone;\n");
    Util.write(home("mime/packages/person.xml"), "<?xml version=\"1.0\"?>\n<mime-info xmlns=\"http://www.freedesktop.org/standards/shared-mime-info\"><mime-type type=\"text/plain\"><glob pattern=\"*.fassoctwo\"/></mime-type></mime-info>\n");
    Util.req(List.of("update-mime-database", home("mime").toString()));
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(two, "editor", 1)), List.of());
    assertEquals(List.of("otherprogram.desktop fassocone otherprogram.desktop", "fassoctest fassoctwo person", "person fassoctwo person"), rig.fa(true).associations().stream().map(a -> a.familyId()+" "+a.extension()+" "+a.owner()).toList());
  }
  @Test void theProgramOfAnEntryThatNamesItWithNoFolderIsInTheFirstFolderOfThePathThatHoldsItOrElseInTheFirstFolderOfThePath(){
    var dirs= List.of("sbin", "bin", "usrbin").stream().map(n -> rig.root.resolve("path").resolve(n)).toList();
    rig.variables.put("PATH", String.join(":", dirs.stream().map(Path::toString).toList()));
    dirs.forEach(d -> Util.ofV(() -> Files.createDirectories(d)));
    var program= rig.executable(dirs.get(2).resolve("otherprogram"));
    Util.write(home("applications/otherprogram.desktop"), "[Desktop Entry]\nType=Application\nName=o\nExec=otherprogram %f\nMimeType=text/x-fassocone;\n");
    Predicate<IconAssociation> named= a -> a.familyId().name().equals("otherprogram.desktop");
    assertEquals(List.of("fassocone "+program), rig.fa(true).associations().stream().filter(named).map(a -> a.extension()+" "+a.program().orElseThrow().javaPath()).toList());
    Util.ofV(() -> Files.delete(program));
    assertEquals(List.of("fassocone "+dirs.get(0).resolve("otherprogram")), rig.fa(true).associations().stream().filter(named).map(a -> a.extension()+" "+a.program().orElseThrow().javaPath()).toList());
  }
  public static void main(String[] args){
    System.out.print(FileAssociations.desk.call(Map.of("PATH", args[0]), () -> LinuxData.programOf(List.of("[Desktop Entry]", "Exec=otherprogram %f"))).orElseThrow().javaPath());
  }
  @Test void theProgramOfAnEntryThatNamesItWithNoFolderIsFoundOnThePathOfTheProgramThatOpensAFileNotOnThePathOfTheCallingProgram(){
    var calling= rig.executable(rig.root.resolve("path/optx/otherprogram"));
    var opening= rig.executable(rig.root.resolve("path/usrbin/otherprogram"));
    var java= Path.of(System.getProperty("java.home"), "bin", "java").toString();
    var pb= new ProcessBuilder(java, "-ea", "-cp", System.getProperty("java.class.path"), LinuxTest.class.getName(), opening.getParent().toString()).redirectErrorStream(true);
    pb.environment().put("PATH", calling.getParent()+":"+opening.getParent());
    var p= Util.of(pb::start);
    assertEquals(opening.toString(), new String(Util.of(() -> p.getInputStream().readAllBytes()), StandardCharsets.UTF_8));
    assertEquals(0, p.onExit().join().exitValue());
  }
  @Test void eachCallReadsTheVariablesOfTheProgramThatOpensAFile(){
    var first= rig.executable(rig.root.resolve("path/first/otherprogram"));
    var second= rig.executable(rig.root.resolve("path/second/otherprogram"));
    Util.write(home("applications/otherprogram.desktop"), "[Desktop Entry]\nType=Application\nName=o\nExec=otherprogram %f\nMimeType=text/x-fassocone;\n");
    Predicate<IconAssociation> named= a -> a.familyId().name().equals("otherprogram.desktop");
    var fa= rig.fa(true);
    rig.variables.put("PATH", first.getParent().toString());
    assertEquals(List.of(first), fa.associations().stream().filter(named).map(a -> a.program().orElseThrow().javaPath()).toList());
    rig.variables.put("PATH", second.getParent().toString());
    assertEquals(List.of(second), fa.associations().stream().filter(named).map(a -> a.program().orElseThrow().javaPath()).toList());
  }
  private static void shell(Path named){
    org.junit.jupiter.api.Assumptions.assumeFalse(Util.of(Path.of("/bin/sh")::toRealPath).endsWith("busybox"));
    Util.of(() -> Files.copy(Path.of("/bin/sh"), named));
  }
  private Process running(String name, String... args){
    var program= tmp.resolve(name);
    shell(program);
    var pb= new ProcessBuilder(Util.push(List.of(program.toString()), List.of(args)));
    pb.environment().put("FASSOCVARIABLE", name);
    return Util.of(pb::start);
  }
  @Test void aFileManagerOrAProgramOfTheIconsOfTheDesktopOfThisPersonOpensAFileAndTheLibraryReadsItsVariables(){
    Util.write(tmp.resolve("app/ding.js"), "sleep 30\n");
    var all= List.of(running("Thunar", "-c", "sleep 30; :"), running("gjs", tmp.resolve("app/ding.js").toString()), running("editor", "-c", "sleep 30; :"));
    try{
      assertEquals(List.of(true, true, false), all.stream().map(p -> LinuxAssociations.opens(p.info())).toList());
      assertEquals(List.of("Thunar", "gjs", "editor"), all.stream().map(p -> LinuxAssociations.environ(p.pid()).orElseThrow().get("FASSOCVARIABLE")).toList());
    }
    finally{ all.forEach(Process::destroy); }
  }
  @Test void aProgramThatTheLibraryStartsAndItsScopeAreFoundOnThePathOfTheProgramThatOpensAFileAndRunWithItsVariables(){
    var probe= rig.executable(rig.root.resolve("bin/fassocprobe"));
    Util.write(probe, "#!/bin/sh\necho \"$FASSOCVARIABLE $PATH\"\n");
    Util.write(rig.executable(probe.resolveSibling("systemd-run")), "#!/bin/sh\n[ \"$1\" = --version ] && { echo 'systemd 255'; exit; }\nwhile [ \"$1\" != -- ]; do shift; done; shift\necho \"scope $FASSOCVARIABLE\"\nexec \"$@\"\n");
    var variables= Map.of("PATH", probe.getParent().toString(), "FASSOCVARIABLE", "opener");
    var out= Util.req(FileAssociations.desk.call(variables, () -> LinuxAssociations.process(List.of("fassocprobe"))));
    var scope= Files.isDirectory(Path.of("/run/systemd/system")) ? "scope opener\n" : "";
    assertEquals(scope+"opener "+probe.getParent()+"\n", new String(out, StandardCharsets.UTF_8));
  }
  static final class Probe{
    public static void main(String[] args){
      var variables= LinuxAssociations.environ(ProcessHandle.current().pid()).orElseThrow();
      var out= Util.req(FileAssociations.desk.call(variables, () -> LinuxAssociations.process(List.of("fassocprobe"))));
      var program= FileAssociations.desk.call(variables, () -> LinuxData.programOf(List.of("[Desktop Entry]", "Exec=fassocprobe %f"))).orElseThrow();
      System.out.writeBytes((new String(out, StandardCharsets.ISO_8859_1)+" "+program.base16()).getBytes(StandardCharsets.ISO_8859_1));
      System.out.flush();
    }
  }
  @Test void aProgramThatOpensFilesIsFoundAlsoWhenAnUpdateReplacedItsFile() throws Exception{
    var copy= tmp.resolve("nautilus");
    shell(copy);
    Files.setPosixFilePermissions(copy, java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));
    var p= new ProcessBuilder(copy.toString(), "-c", "read x").start();
    try{
      Files.delete(copy);
      assertTrue(LinuxAssociations.opens(p.info()));
    }
    finally{ p.destroy(); }
  }
  @Test void theVariablesOfTheProgramThatOpensAFileKeepTheirBytesWithAnyLocaleOfTheCallingProgram(){
    var dir= rig.root.resolve("caf\u00e9");
    var probe= rig.executable(dir.resolve("fassocprobe"));
    Util.write(probe, "#!/bin/sh\nprintf '%s|%s' \"$FASSOCVARIABLE\" \"$0\"\n");
    Util.write(rig.executable(dir.resolve("systemd-run")), "#!/bin/sh\n[ \"$1\" = --version ] && { echo 'systemd 255'; exit; }\nwhile [ \"$1\" != -- ]; do shift; done; shift\nexec \"$@\"\n");
    var bytes= new String(Util.bytes(probe), StandardCharsets.ISO_8859_1);
    var expected= new String(Util.utf8("\u00e9 \u00ff|"), StandardCharsets.ISO_8859_1)+bytes+" "+FileAssociations.path(probe).base16();
    for (var locale : List.of("C", "C.UTF-8")){
      var java= Path.of(System.getProperty("java.home"), "bin", "java").toString();
      var pb= new ProcessBuilder(java, "-ea", "-cp", System.getProperty("java.class.path"), Probe.class.getName()).redirectErrorStream(true);
      pb.environment().clear();
      pb.environment().putAll(Map.of("PATH", dir.toString(), "FASSOCVARIABLE", "\u00e9 \u00ff", "LC_ALL", locale));
      var p= Util.of(pb::start);
      assertEquals(expected, new String(Util.of(() -> p.getInputStream().readAllBytes()), StandardCharsets.ISO_8859_1), locale);
      assertEquals(0, p.onExit().join().exitValue());
    }
  }
  private Path chosenForTheTypeOfTheFamilyId(Objective o){
    var program= rig.program("otherprogram");
    Util.write(home("applications/otherprogram.desktop"), "[Desktop Entry]\nType=Application\nName=o\nExec=\""+program+"\" %f\n");
    Util.write(rig.root.resolve("config/mimeapps.list"), "[Default Applications]\napplication/x-fassoctest.fassoctwo=otherprogram.desktop\n[Added Associations]\napplication/x-fassoctest.fassoctwo=otherprogram.desktop;"+entry(o)+";\n");
    return program;
  }
  private List<String> owners(){ return rig.fa(true).associations().stream().map(a -> a.familyId()+" "+a.extension()+" "+a.owner()).toList(); }
  @Test void eradicateAllMovesTheTypeOfTheFamilyIdThatAnEntryOfAnotherNameUsesUnderThatName(){
    var o= rig.objective(two, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var other= chosenForTheTypeOfTheFamilyId(o);
    assertEquals(List.of("otherprogram.desktop fassoctwo fassoctest", "fassoctest fassoctwo fassoctest"), owners());
    rig.fa(true).eradicateAll(familyId);
    assertEquals(List.of("otherprogram.desktop fassoctwo otherprogram.desktop"), owners());
    assertEquals(Optional.of(other), rig.opener(two));
    assertEquals(List.of(), rig.snapshot().lines().filter(l -> l.contains("fassoctest")).toList());
    assertEquals("[Default Applications]\napplication/x-otherprogram-002edesktop.fassoctwo=otherprogram.desktop\n[Added Associations]\n", read(rig.root.resolve("config/mimeapps.list")));
    var icon= "otherprogram-002edesktop_fassoctwo_"+Util.hash(Rig.png(1, 256));
    Err.strCmp("[###]\n  <mime-type type=\"application/x-otherprogram-002edesktop.fassoctwo\"><glob pattern=\"*.fassoctwo\"/><icon name=\""+icon+"\"/><generic-icon name=\""+icon+"\"/></mime-type>\n</mime-info>\n", read(home("mime/packages/otherprogram.desktop.xml")));
    LinuxData.sizes.forEach(s -> assertArrayEquals(Rig.png(1, s), Util.content(home("icons/hicolor/"+s+"x"+s+"/mimetypes/"+icon+".png"))));
    rig.fa(true).eradicateAll(rig.fa(true).associations().getFirst().familyId());
    assertEquals(List.of(), owners());
    assertEquals(List.of(), rig.snapshot().lines().filter(l -> l.contains("otherprogram.desktop")).toList());
    Util.write(rig.root.resolve("config/mimeapps.list"), "");
  }
  @Test void setExtensionsOfTheNameThatReceivedATypeKeepsThatType(){
    var o= rig.objective(two, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var other= chosenForTheTypeOfTheFamilyId(o);
    rig.fa(true).eradicateAll(familyId);
    var g= rig.fa(true).associations().getFirst().familyId();
    var icons= icons();
    rig.fa(true).setExtensions(g, List.of(Rig.objective(one, other, rig.picture(2))), List.of());
    assertEquals(List.of("otherprogram.desktop fassocone otherprogram.desktop", "otherprogram.desktop fassoctwo otherprogram.desktop"), owners());
    assertTrue(icons().containsAll(icons));
    rig.fa(true).releaseExtensions(g, List.of(one));
    assertEquals(List.of("otherprogram.desktop fassoctwo otherprogram.desktop"), owners());
    assertEquals(icons, icons());
    Util.write(rig.root.resolve("config/mimeapps.list"), "");
  }
  @Test void releaseExtensionsMovesTheTypeOfTheFamilyIdThatAnEntryOfAnotherNameUsesUnderThatName(){
    var o= rig.objective(two, "editor", 1);
    var o2= rig.objective(one, "editor", 2);
    rig.fa(true).setExtensions(familyId, List.of(o, o2), List.of());
    var other= chosenForTheTypeOfTheFamilyId(o);
    assertEquals(List.of("fassoctest fassocone fassoctest", "otherprogram.desktop fassoctwo fassoctest", "fassoctest fassoctwo fassoctest"), owners());
    rig.fa(true).releaseExtensions(familyId, List.of(two));
    assertEquals(List.of("fassoctest fassocone fassoctest", "otherprogram.desktop fassoctwo otherprogram.desktop"), owners());
    assertEquals(Rig.kept(o2), rig.stored(familyId));
    assertEquals(Optional.of(other), rig.opener(two));
    var icon= "otherprogram-002edesktop_fassoctwo_"+Util.hash(Rig.png(1, 256));
    LinuxData.sizes.forEach(s -> assertArrayEquals(Rig.png(1, s), Util.content(home("icons/hicolor/"+s+"x"+s+"/mimetypes/"+icon+".png"))));
    Util.write(rig.root.resolve("config/mimeapps.list"), "");
  }
  @Test void setExtensionsMovesTheTypeOfTheFamilyIdThatAnEntryOfAnotherNameUsesUnderThatNameAndReleaseExtensionsGivesTheExtensionBack(){
    var o= rig.objective(two, "editor", 1);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    var other= chosenForTheTypeOfTheFamilyId(o);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    assertEquals(List.of("fassoctest fassoctwo fassoctest", "otherprogram.desktop fassoctwo fassoctest"), owners());
    assertEquals(Optional.of(o.program().javaPath()), rig.opener(two));
    rig.fa(true).releaseExtensions(familyId, List.of(two));
    assertEquals(List.of("otherprogram.desktop fassoctwo otherprogram.desktop"), owners());
    assertEquals(Optional.of(other), rig.opener(two));
    Util.write(rig.root.resolve("config/mimeapps.list"), "");
  }
  @Test void eradicateAllKeepsThePictureOfTheIconOfAMovedTypeFromAFolderOfDataOfTheSystem(){
    declared(home("mime/packages/person.xml"), "text/x-person", two);
    LinuxData.sizes.forEach(s -> Util.write(rig.root.resolve("sys/icons/hicolor/"+s+"x"+s+"/mimetypes/text-x-person.png"), Rig.png(3, s)));
    var program= FileAssociations.path(rig.program("otherprogram"));
    Util.write(home("applications/otherprogram.desktop"), "[Desktop Entry]\nType=Application\nName=o\nExec=\""+program.javaPath()+"\" %f\nMimeType=text/x-person;\n");
    assertEquals(List.of("otherprogram.desktop fassoctwo person "+program, "person fassoctwo person none"), owned(a -> a.extension().equals(two)));
    rig.fa(true).eradicateAll(given("person"));
    assertEquals(List.of("otherprogram.desktop fassoctwo otherprogram.desktop "+program), owned(a -> a.extension().equals(two)));
    var icon= "otherprogram-002edesktop_fassoctwo_"+Util.hash(Rig.png(3, 256));
    LinuxData.sizes.forEach(s -> assertArrayEquals(Rig.png(3, s), Util.content(home("icons/hicolor/"+s+"x"+s+"/mimetypes/"+icon+".png"))));
  }
  @Test void aProgramOfAnEntryOfTheDeskIsFoundOnThePath(){
    var program= rig.program("otherprogram");
    rig.variables.put("PATH", "relative:"+program.getParent());
    Util.write(home("applications/otherprogram.desktop"), "[Desktop Entry]\nType=Application\nName=o\nExec=otherprogram --new %U\nMimeType=text/x-fassocone;\n");
    assertEquals(List.of(Optional.of(FileAssociations.path(program)), Optional.of(FileAssociations.path(program.resolveSibling("viewer")))), rig.fa(true).associations().stream().map(IconAssociation::program).toList());
  }
  @Test void theIconsOfANameThatStartsWithTheFamilyIdAndAnUnderscoreStayWithEachChangeOfTheFamilyId(){
    declared(home("mime/packages/fassoctest_person.xml"), "text/x-person", two);
    var person= given("fassoctest_person");
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(person, List.of(o), List.of());
    rig.fa(true).setExtensions(familyId, List.of(rig.objective(three, "viewer", 2)), List.of());
    assertTrue(rig.shows(person, o));
    rig.fa(true).eradicateAll(familyId);
    assertTrue(rig.shows(person, o));
    rig.fa(true).eradicateAll(person);
  }
  @Test void theTypesOfANameThatStartsWithTheFamilyIdAndADotAreNotTypesOfTheFamilyId(){
    Util.write(home("applications/fassoctest.desktop"), "[Desktop Entry]\nType=Application\nName=o\nExec=\""+rig.program("otherprogram")+"\" %f\nMimeType=text/x-fassocone;\n");
    rig.fa(true).setExtensions(given("fassoctest.desktop"), List.of(rig.objective(two, "editor", 1)), List.of());
    var o= rig.objective(two, "viewer", 2);
    rig.fa(true).setExtensions(familyId, List.of(o), List.of());
    Err.strCmp("[###]<mime-type type=\"application/x-fassoctest-002edesktop.fassoctwo\"><icon [###]", read(pack()));
    assertTrue(rig.shows(familyId, o));
    rig.fa(true).eradicateAll(familyId);
    assertTrue(rig.shows(given("fassoctest.desktop"), rig.objective(two, "editor", 1)));
    rig.fa(true).eradicateAll(given("fassoctest.desktop"));
  }
  private void declared(Path file, String type, Extension e){
    Util.write(file, "<?xml version=\"1.0\"?>\n<mime-info xmlns=\"http://www.freedesktop.org/standards/shared-mime-info\"><mime-type type=\""+type+"\"><glob pattern=\"*."+e.name()+"\"/></mime-type></mime-info>\n");
    Util.ofV(() -> Files.createDirectories(home("mime/packages")));
    Util.req(List.of("update-mime-database", home("mime").toString()));
  }
  private List<String> owned(Predicate<IconAssociation> which){ return rig.fa(true).associations().stream().filter(which).map(a -> a.familyId()+" "+a.extension()+" "+a.owner()+" "+a.program().map(FilePath::toString).orElse("none")).toList(); }
  private FamilyId given(String name){ return rig.fa(true).associations().stream().map(IconAssociation::familyId).filter(f -> f.name().equals(name)).findFirst().orElseThrow(); }
  @Test void aNameThatOnlyStoresAPatternWorksLikeAnyFamilyId(){
    declared(home("mime/packages/person.xml"), "text/x-person", two);
    var person= given("person");
    var o= rig.objective(one, "editor", 1);
    rig.fa(true).setExtensions(person, List.of(o), List.of());
    assertEquals(List.of("person fassocone person "+o.program(), "person fassoctwo person none"), owned(a -> a.familyId().equals(person)));
    assertEquals(Optional.of(o.program().javaPath()), rig.opener(one));
    rig.fa(true).releaseExtensions(person, List.of(two));
    assertEquals(List.of("person fassocone person "+o.program()), owned(a -> a.familyId().equals(person)));
    assertFalse(read(home("mime/packages/person.xml")).contains("text/x-person"));
    rig.fa(true).eradicateAll(person);
    assertEquals(List.of(), owned(a -> a.familyId().equals(person)));
    assertFalse(Files.exists(home("mime/packages/person.xml")));
  }
  @Test void aPatternOfANameInAFolderOfDataOfTheSystemIsOwnedByThatNameAndCanNotBeReleased(){
    var system= rig.root.resolve("sys/mime/packages/shared.xml");
    declared(system, "text/x-shared", two);
    var globs= rig.root.resolve("sys/mime/globs2");
    Util.write(globs, read(globs)+"50:text/x-shared:*.fassoctwo\n");
    var program= rig.program("sharedviewer");
    Util.write(rig.root.resolve("sys/applications/sharedviewer.desktop"), "[Desktop Entry]\nType=Application\nName=s\nExec=\""+program+"\" %f\nMimeType=text/x-shared;\n");
    assertEquals(List.of("sharedviewer.desktop fassoctwo shared "+FileAssociations.path(program), "shared fassoctwo shared none"), owned(a -> a.extension().equals(two)));
    var before= rig.snapshot();
    Rig.withReadOnly(system, () -> Err.strCmp("NotAble shared [[###]"+system+"[###]] []", refused(() -> rig.fa(true).releaseExtensions(given("shared"), List.of(two)))));
    rig.fa(true).releaseExtensions(given("shared"), List.of(one));
    assertEquals(before, rig.snapshot());
  }
}
