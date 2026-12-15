# fileassociations: user guide

fileassociations is a small Java library.
The 'calling program' is a program that calls the library.
The calling program calls the library to change two things on the computer of a person:
which program starts when the person double clicks a file, and which icon the screen shows for that file.
Other calls release those changes.

A 'desk' is an operating system with its file systems, its screen and its mouse: Windows, macOS, or Linux with one of its desktops.
An 'extension' is the end of a file name after the last dot, written in lowercase letters and digits, with no dot: `csv` for `table.csv`.

The library needs Java 22 or newer and the module `java.desktop`.
It has no other Java dependency.
On Linux the library needs the variable `XDG_RUNTIME_DIR`, which the login manager of the desk sets.
On Windows and macOS the library calls the system directly; start the calling program with the Java option `--enable-native-access=fileassociations`, or Java prints a warning.

## What a person sees

After a calling program has set the extension `csv`:

- every file whose name ends with `.csv` shows the icon that the calling program chose, on the desktop and in the file manager;
- a file whose name ends with `.CSV` or `.Csv` shows the same icon;
- a double click on a file whose name ends with `.csv`, `.CSV` or `.Csv` starts the program that the calling program chose.

After the calling program has released `csv`, the files show the icon they had before where the desk gives the earlier association back: on Linux; on Windows `setExtensions` has deleted the choice that the person made by hand for that extension, and the icon of before when the person had made none is to be checked; on macOS this is to be checked. "Releasing" says which program a double click starts then.

The desk asks the person no question about these changes, except on Windows after a release when the person had chosen a program by hand, see "Releasing"; whether Windows asks the first time a file is opened is to be checked; on macOS this is to be checked.
The library asks the person through the calling program, at most once for each call; see "The question".

## Adding the library to a calling program

The library is the one file `fileassociations.jar`, a Java module named `fileassociations`.

```java
module csv_example{
  requires fileassociations;
  requires com.github.weisj.jsvg;
  requires java.desktop;
  exports csvexample;
}
```

The lines with `jsvg` and `exports` are only for the example program of this repository, which draws its pictures from SVG files.

## The words of the library

- A `FamilyId` is a name under which the desk keeps the changes. The calling program makes a `FamilyId` with `FileAssociations.familyId(name)`, where the name is 1 to 24 lowercase letters from `a` to `z`, or receives one from `associations`. A calling program may act for any program: for example, an uninstaller calls `eradicateAll` with the `FamilyId` that an installer used. The example uses `FileAssociations.familyId("csvexample")`. Choose a name that no other program uses: the library takes all that the desk keeps under that name as data of that `FamilyId`, whoever wrote it. On Linux some programs already keep data under the name `vnd`.
- An `Extension` is an extension as above: 1 to 14 lowercase letters and digits. `new Extension("csv")`.
- An `Objective` is one wish made of an `Extension`, the path of a program and the path of a picture: for the files with the extension, a double click starts the program, and the screen shows an icon made from the picture. Both paths are absolute. On Linux a path can hold bytes that are not valid Unicode text; on Windows and macOS such paths are to be checked.

An Objective 'holds' when a double click on a file with its extension starts its program and the screen shows its icon for that file.
The desk 'keeps' an Objective of a `FamilyId` while the desk stores that Objective under the name `FamilyId`: also after its program was deleted or is not executable any more, after its picture was deleted or replaced, and while another program wins the double click.
The 'programs of a `FamilyId`' are the programs of the Objectives that the desk keeps for that `FamilyId`.
To 'set' an extension is to make an Objective for that extension hold.
To 'release' an extension is to make the desk keep nothing under the name `FamilyId` for that extension.
An 'entry' of a `FamilyId` is a name of one of these shapes: on Windows a ProgId `<FamilyId>.<text>`, on macOS a bundle identifier `<FamilyId>.<16 hex digits>`, on Linux a file `<FamilyId>_<16 hex digits>.desktop`.
A 'change' is a call of `setExtensions`, `releaseExtensions` or `eradicateAll` that writes to the desk.

A wrong name for `FileAssociations.familyId`, a wrong `Extension`, such as `new Extension("CSV")`, or an `Objective` with a path that is not absolute throws an `IllegalArgumentException` at once.

## Making a `FileAssociations`

A `FileAssociations` object keeps what the library needs from the calling program: five functions that make the exceptions of the five errors, one function that converts pictures, and the question to the person.
This is the one of the example program:

```java
static FileAssociations fileAssociations(){
  return new FileAssociations(
    (_, objectives) -> new CanNotOpen("CSV Example does not open "+described(objectives)+": the permission was refused."),
    (_, objectives, notWritable, blocked) -> new CanNotOpen(notAble(objectives, notWritable, blocked)),
    (_, o) -> new CanNotOpen("CSV Example can not open "+described(List.of(o))+": the extension "+o.extension().name()+" is reserved."),
    (_, o) -> new CanNotOpen("CSV Example can not open "+described(List.of(o))+": there is no program at "+o.program()),
    (_, o, wrong) -> new CanNotOpen("CSV Example can not open "+described(List.of(o))+": the picture "+o.picture()+" "+wrong+"."),
    Icons::svgToPng, Main::allowed);
}
private static String notAble(List<Objective> objectives, List<Path> notWritable, List<String> blocked){
  var places= notWritable.stream().map(p -> "\n"+p+" can not be written.").collect(Collectors.joining());
  var settings= blocked.stream().map(e -> "\nThe desk does not let CSV Example change the setting for the files ending with ."+e+".").collect(Collectors.joining());
  return "The desk does not let CSV Example open "+described(objectives)+"."+places+settings;
}
private static String described(List<Objective> objectives){ return objectives.stream().map(o -> "the files ending with ."+o.extension().name()).collect(Collectors.joining(" and ")); }
```

The library makes no exception class of its own.
Each error function returns the exception that the library throws.
Each error function receives the `FamilyId` of the call first.

| Error | The call ends with this error when | What the function receives after the `FamilyId` |
|---|---|---|
| Refused | the person answered no to the question | the Objectives of the question |
| NotAble | the desk does not let the library make the change | the Objectives of the change, the files and folders that can not be written, and the extensions whose setting the desk does not let the library change, as `String`s in lowercase that may not be `Extension`s, such as `tar.gz` |
| ReservedExtension | an Objective names an extension that the library never sets: `http`, `https`, `htm`, `html`, `pdf`, `doc`, `docx`, `xls`, `xlsx`, `ppt`, `pptx`, `app`, `pkg`, `mpkg`, `desktop`, `sh`, `run`, `appimage`, `deb`, `rpm`, `snap`, `flatpak`, `flatpakref` | that Objective |
| NoProgram | no program file is at the path of the program of an Objective, or that file is not executable | that Objective |
| NoPicture | the picture of an Objective is not a file, can not be read, is neither an SVG file nor a PNG file, is a PNG file that can not be read or is not square, or can not be turned into an icon because a conversion of the calling program returned an empty `Optional` | that Objective, and what is wrong with the picture, as words that follow the path of the picture in a sentence |

After any of these errors the desk is as it was before the call.

The `FileAssociations` constructor throws an `Error` when the Java runtime has no screen: the library is for programs with windows.

## The question

The last function of the constructor is the question to the person.
It receives the Objectives that the library asks about, and returns `true` for yes.
The calling program draws the question itself:

```java
static boolean allowed(List<Objective> objectives){
  var question= "Do you allow CSV Example to open "+described(objectives)+" when you double click them, and to show them with its icon?";
  return JOptionPane.showConfirmDialog(null, question, "CSV Example", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION;
}
```

## Setting: `setExtensions`

```java
static void register(){
  var launcher= Path.of(System.getProperty("jpackage.app-path"));
  var picture= Path.of(System.getProperty("csvexample.pictures"), "database.svg");
  fileAssociations().setExtensions(familyId, List.of(), List.of(new Objective(new Extension("csv"), launcher, picture)));
}
```

`setExtensions(familyId, silent, asked)` takes two lists of Objectives.
An extension is in at most one Objective of the two lists; otherwise the call throws an `IllegalArgumentException`.
The call goes in this order:

1. The call ends with ReservedExtension, NoProgram or NoPicture when an Objective of either list has that problem.
2. The call ends, with no change, when every Objective already holds.
3. The call ends with NotAble when the desk does not let the library make the Objectives that do not hold yet hold.
4. The person is asked one question about the Objectives of the list `asked` that do not hold yet. When the answer is no, the call ends with Refused, with no change.
5. The call checks the desk again: it ends, with no change, with NotAble when the desk changed so that the library can not make the change any more.
6. The library makes every Objective of both lists that does not hold yet hold, and the desk shows the new icons.

While the person is asked, other calls of the library do not wait.
A calling program can call `setExtensions` at every start: after a yes, later calls change nothing and ask nothing; after a no, the next call asks again.
An Objective of the list `silent` is made to hold with no question.
On Windows a choice that the person made by hand in a window of Windows wins over the setting of a program, so `setExtensions` deletes that choice for each extension that it sets; a later release does not bring that choice back.

One calling program can set several extensions, and one `FamilyId` can set several programs, one for each extension.
When a `FamilyId` F2 sets for an extension an Objective that differs from the Objective that another `FamilyId` F1 had set for that extension, the Objective of F2 holds, and the desk still keeps the Objective of F1, which no longer holds.
A later release of that extension by F2 makes the Objective of F1 hold again on Linux; on Windows and macOS this is to be checked.
On Linux the library declares the extension with a pattern of a weight from 0 to 100, and the pattern of the highest weight gives the type of a file: the pattern of F2 weighs one more than the highest weight of the patterns that other names keep for that extension, and `setExtensions` ends with NotAble for that extension when one of those patterns has the weight 100.
On Linux `setExtensions` also ends with NotAble for an extension when a `.desktop` file of another name in `~/.local/share/applications` lists the type of the `FamilyId` for that extension and its path sorts before the entry of the `FamilyId`, unless a choice of the person for that type is under [Default Applications] or [Added Associations] and names only the entry of the `FamilyId` for the program of that Objective.
On Linux `setExtensions` deletes each line of the choices of the person for the type of the `FamilyId` of an extension that it sets, unless that line is under [Default Applications] or [Added Associations] and names only the entry of the `FamilyId` for the program of that Objective; a later release does not bring that line back.
When F2 sets exactly the Objective that the desk keeps for F1, the desk keeps it for both, and it holds for both.

On macOS the library makes for each program a 'bundle', a folder that macOS starts as one program: `~/Library/Application Support/fileassociations/<FamilyId>_<16 hex digits>.app`. The file `Contents/Resources/objectives.txt` of the bundle lists the Objectives of that program, and the file `Contents/Info.plist` of the bundle is where macOS reads the extensions that the bundle declares.
On macOS one setting can cover several extensions, for example `jpg` and `jpeg`.
There a call that sets only one of these extensions ends with NotAble, unless the other extensions of that setting already start the same program with the same picture; a call that sets all of these extensions to the same program and the same picture works.
On Linux and on Windows a call can set one of them alone: on Windows each extension has a setting of its own.
On macOS a call ends with NotAble for its extensions when a bundle that it must rewrite declares in its `Info.plist` an extension that the file `objectives.txt` of that bundle does not name and that the call does not set: the rewrite would drop that extension.

## Pictures

A picture is an SVG file or a square PNG file.
The library makes from it each icon file in each size that the desk uses.
Java can not read SVG by itself, so the calling program gives one conversion to the library:

```java
public static Optional<byte[]> svgToPng(Path svg, int size){ return loaded(url(svg)).map(d -> png(drawn(d, size))); }
```

- `svgToPng` returns a PNG image of `size` by `size` pixels.
- It returns an empty `Optional` when it can not convert that file; then `setExtensions` ends with NoPicture.

The library asks for the sizes it needs.
The example draws SVG files with the small library JSVG.
The library writes the icon files of each desk itself.

Two rules hold for the pictures:

- A conversion of the same picture gives the same bytes each time; otherwise each `setExtensions` finds a different icon and changes the desk again.
- The picture stays where it is, with the same content, while the extension is set.

Only `setExtensions` reads the picture again: it checks whether an Objective holds by making the icon again from the picture and comparing it with the icon that the desk keeps.
When the picture moved or changed, the Objective does not hold for `setExtensions`, which makes it hold again with the new icon, after the question when the Objective is in the list `asked`.
`associations`, `releaseExtensions` and `eradicateAll` read neither the picture nor the program: they work with the Objectives that the desk keeps.
The example keeps its picture in the folder of its application.

## Being started with a file

On Windows and on Linux the desk starts the program of the Objective with the path of the file as its one argument.

On macOS the desk starts the program of the Objective with the one argument `FileAssociations.openedByDesk`, and hands over the files a moment later.
The example covers the three desks in its `main`:

```java
public static void main(String[] args){
  try{ register(); }
  catch (CanNotOpen e){ JOptionPane.showMessageDialog(null, e.getMessage(), "CSV Example", JOptionPane.WARNING_MESSAGE); }
  if (args.length == 1 && args[0].equals(FileAssociations.openedByDesk)){
    var arrived= new CountDownLatch(1);
    Desktop.getDesktop().setOpenFileHandler(e -> opened(e.getFiles(), arrived));
    try{ arrived.await(10, TimeUnit.SECONDS); }
    catch (InterruptedException e){ throw new AssertionError(e); }
    return;
  }
  var file= Optional.of(args).filter(a -> a.length == 1).map(a -> Path.of(a[0]).toAbsolutePath());
  EventQueue.invokeLater(() -> new Editor(file));
}
private static void opened(List<File> files, CountDownLatch arrived){
  files.forEach(f -> EventQueue.invokeLater(() -> new Editor(Optional.of(f.toPath()))));
  arrived.countDown();
}
```

## Releasing: `releaseExtensions` and `eradicateAll`

`releaseExtensions(familyId, extensions)` releases the extensions in the list.
Afterwards the desk keeps nothing under the name `FamilyId` only for those extensions; what still serves another extension, such as the launcher of a program, stays.
`eradicateAll(familyId)` releases every extension that the desk keeps under the name `FamilyId`.
Afterwards the desk keeps nothing under the name `FamilyId`.
The button "Unregister" of the example calls `eradicateAll`:

```java
static void unregister(){ fileAssociations().eradicateAll(familyId); }
```

For each extension that `releaseExtensions` or `eradicateAll` releases, the call also deletes each choice that the person made by hand for that extension that names an entry of the `FamilyId`.
What the desk keeps under another name stays, also when it names a program of the `FamilyId`.
On Linux a double click then starts the program that the desk keeps for the extension under the other names, such as the program that opened those files before the `FamilyId` set the extension.
On Windows, when the person had chosen a program by hand before, the desk asks the person which program to start instead.
On macOS this is to be checked.
`eradicateAll` ends with no change when the desk keeps nothing under the name `FamilyId`.
`releaseExtensions` ends with no change when the desk keeps nothing under the name `FamilyId` for an extension of the list, and no choice of the person for an extension of the list names an entry of the `FamilyId`.
The two calls end with NotAble, with no change, in these cases:

- a file or folder that they must change can not be written;
- the desk does not let a program delete a choice the person made by hand;
- one setting of the desk holds data of the `FamilyId` both for a released extension and for an extension that the call does not release: on macOS, an extension that the `FamilyId` keeps with the same type; on Linux, a choice of the person of a program of the `FamilyId` for a type of the desk; `eradicateAll` never meets this case;
- on macOS, the list of handlers of the desk is damaged and the `FamilyId` keeps data for a released extension: NotAble receives the file of that list among the files that can not be written;
- on macOS, a bundle that the call must rewrite declares in its `Info.plist` an extension that the file `objectives.txt` of that bundle does not name and that the call does not release;
- on Linux, a folder of data of the system (a folder of `XDG_DATA_DIRS`, such as `/usr/share`) holds a file under the name `FamilyId` for a released extension: the library does not change those folders, and NotAble receives that file among the files that can not be written;
- on Windows, the machine part of the registry (`HKEY_LOCAL_MACHINE`) holds data under the name `FamilyId` for a released extension: the library does not change that part.

## Reading: `associations`

`associations()` gives one `IconAssociation` for each association that is in effect on the desk: its `FamilyId`, its extension, its program and its icon, ordered by `FamilyId` and then by extension.
An association is in effect when the desk keeps it under the name of its `FamilyId`, a double click on a file with its extension starts its program, and the screen shows its icon for that file.
The result holds the associations that the desk keeps in the form that the library writes: those that the library wrote, and those that another program wrote in that form.
The extension is a `String`: the extension that the desk keeps, in lowercase; it may be an extension that is not an `Extension`, such as `tar.gz`, when another program wrote it.
The icon is an `AbstractIcon`: two `AbstractIcon`s are equal when they are the same icon.
A `FamilyId` of the result can be passed to `setExtensions`, `releaseExtensions` and `eradicateAll`; it may be a name that `FileAssociations.familyId` does not accept, such as a name of more than 24 letters.

## While the desk shows a change

A call that is not a change does not change the screen.

| Desk | What the person notices |
|---|---|
| Linux with GNOME Files (GNOME, Ubuntu, Files on Hyprland) or Caja (MATE) | The open windows of the file manager show nothing for a moment, then draw their icons again; they do not close. With GNOME Files 46 each window keeps its place in the folder and its selection; with other versions and with Caja each window shows the top of the folder with no file selected. With Caja, the icons of the desktop also disappear for a moment and then come back. |
| Linux with Pantheon | The open windows of the file manager show nothing for a moment, then show a placeholder in place of each icon for a moment, then draw their icons again; they do not close. |
| Linux with Thunar (Xfce, Sway, i3), Nemo (Cinnamon), PCManFM-Qt (LXQt) or COSMIC Files | The file manager quits through its own command to quit (COSMIC Files has no command to quit: it ends at once), then starts again, and each folder that was open opens again, in a window or in a tab. A copy that Thunar, Nemo or PCManFM-Qt runs when it quits stops; a copy, move or delete that COSMIC Files runs stops, and files can be lost. When a copy of Thunar waits for an answer of the person, Thunar quits only after the person answers, and that copy does not finish: the file keeps its earlier content and a hidden partial file stays. When a copy of Nemo waits for an answer of the person, Nemo closes its windows, or nemo-desktop removes the icons of the desktop, and the question stays alone on the screen. PCManFM-Qt closes the question and stops the copy. A folder does not open again when it is the home folder, a folder of the side pane (Desktop, Documents, Downloads, Music, Pictures, Videos, Templates, Public, the bookmarks, the roots of mounted removable volumes), a hidden folder, a folder that the person does not own, the Trash, or a folder that holds another folder that was open, directly or inside other folders; no folder opens again when the side pane of the file manager shows a tree of folders. A window may open at another position. With Nemo, PCManFM-Qt and COSMIC Files, the icons of the desktop disappear for up to about 2 seconds and then come back. With PCManFM-Qt, the whole screen goes black for a moment. With Xfce the icons on the desktop change in place. |
| Linux with KDE Plasma 5 or 6 | The picture of the desktop, the panels and the icons of the desktop disappear for a few seconds and then come back. With Plasma 6, a copy onto the desktop goes on for up to about 30 seconds, then stops, and its partial file is deleted. When a copy waits for an answer of the person, the question closes and the copy stops. The open windows of Dolphin draw their icons again without closing. The menu of programs marks no program of the change as new: the programs that the library sets are not in that menu. |
| Windows | To be checked: the icons on the desktop and in the open windows of the file manager are drawn again, and the screen flickers while they are. |
| macOS | To be checked: the icons in the open windows of the Finder are drawn again, and the screen flickers while they are. |

Bugs of other programs break some of these promises on some desks:

- KDE Frameworks 5.103 (Plasma 5.27.5): a plasmashell that starts can rebuild the database of programs of KDE while a program is added; then a double click on a file of that type asks the person which program to start, until a later change of the folders of programs. Two calls a few seconds apart can meet this, since the refresh starts plasmashell again.
- GNOME Files 48.3: after a refresh, hidden files can show for about 1.5 seconds, and a Ctrl+H that the person presses then is lost.
- GTK 3.24 and GTK 4.14: an open window to pick a file keeps the earlier icon until the person opens another folder in that window, or closes that window and opens it again.
- elementary Files 7.2.0: when two views show the same folder, a placeholder can stay in place of each icon of that folder.

The seconds until the screen shows the new icons, measured after the first `setExtensions` of an extension and after a change of its picture:

| Desk | First set | Changed picture |
|---|---|---|
| Debian 12 with Xfce 4.18 | 8 | 6 |
| Xubuntu with Xfce 4.20 | 4.5 | 3.5 |
| Thunar on Sway | 3.5 | 3.5 |
| Thunar on i3 | 3 | 3 |
| Debian with Cinnamon | 4 | 4 |
| Linux Mint with Cinnamon | 9.5 | 6.5 |
| Lubuntu with LXQt | 5.5 | 5.5 |
| Kubuntu with Plasma 6 | 6.5 | 6.5 |
| Fedora Kinoite with Plasma 6 | 9.5 | 5.5 |
| Debian 12 with Plasma 5 | 5 | 1 |
| openSUSE with Plasma 6 | 4.5 | 4.5 |
| Fedora with COSMIC | 4.5 | 3.5 |
| Ubuntu 24.04 with GNOME | 2.5 | 12.5 |
| Ubuntu 22.04 with GNOME | 3 | 3 |
| Fedora with GNOME | 3.5 | 13.5 |
| Debian with GNOME on X11 | 3 | 13 |
| Debian with MATE | 1 | 1 |
| elementary OS with Pantheon | 3 | 3 |
| Files on Hyprland | 3.5 | 14.5 |
| Ubuntu 26.04 with GNOME | 4 | 3.5 |

On Linux, for up to about 15 seconds after `setExtensions`, the screen can show any icon for a file with that extension, in a window of the file manager or on the desktop: the generic icon of a file, or the earlier icon.
On Linux each of these changes of the screen can happen a second time, from about 6 to about 15 seconds later.
On Linux, a double click in a window of the file manager that was open before the call, or on the desktop, can still start the program that opened the file before the call: for about 2 seconds after a call of `setExtensions`.
When that call of `setExtensions` comes about 8 seconds after a call of `eradicateAll`, the earlier program can start for up to about 15 seconds.

Two programs can call the library at the same moment: the calls run one after the other.

## The example program

`csv_example` is a window with a table and the buttons "Open", "Save", "Add row", "Add column" and "Unregister".
At its first start it asks the person to open the files ending with `.csv`.
"Unregister" releases the extension `csv` and ends the other processes started from the same launcher of the example.
On Linux it also puts back the folder `.java/fonts` in the home folder of the person as it was before the first start of the example: the Java runtime of a program with windows writes a small file about fonts there.

To build the library, run its tests, and build the example, from the top folder of the repository:

```
java build/TestAll.java
java build/DeployExample.java
```

The first command writes `fileassociations.jar`.
On Windows the tests write the registry of the person running them (`HKEY_CURRENT_USER`) and the folder `%LOCALAPPDATA%\fileassociations`; on macOS they use a home folder of their own.
On Windows and macOS each test that ends with a failure "check on Windows" or "check on macOS" is a check left for a person at that desk.
The second writes a program that runs on the machine it was built on with no Java installed: the folder `out/csv_example` on Linux and Windows, the bundle `out/csv_example.app` on macOS; its launcher is inside.
