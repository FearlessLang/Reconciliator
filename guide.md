# Reconciliator: user guide

Reconciliator is a small Java library.
A program calls it to tell the desk of the person two things:
which files the program opens, and which icon those files show.
A second call takes all of that away again, as if the program had never been on the machine.

In this guide the 'desk' is the graphical system the person works in: Windows, macOS, or one of the Linux desktops.
An 'extension' is the end of a file name with its dot, in lower case, for example `.csv`.

The library needs Java 22 or newer and the module `java.desktop`. It has no other dependency.

## What a person sees

After a program has called `reconcile` for the extension `.csv`:

- every file whose name ends in `.csv` shows the icon the program gave, on the desktop and in the file manager;
- a double click on such a file starts the program with that file;
- the program is listed, with its name and its icon, where the desk lists the programs that can open a file.

After the program has called `eradicateAll`, the files show the icon they had before, and a double click starts the program that opened them before.

Calling `reconcile` again with the same arguments changes nothing and starts nothing.
A program can call it at every start.

## Adding the library to a program

The library is the one file `reconciliator.jar`, a Java module named `reconciliator`.

```java
module csv_example{
  requires reconciliator;
  requires com.github.weisj.jsvg;
  requires java.desktop;
}
```

The second line is only for the example program of this repository, which reads its icons from SVG files; see "Icons" below.

## Registering: `Reconciliator.reconcile`

This is the whole registration of the example program `csv_example`, a small editor of CSV files:

```java
static void register(){
  var launcher= Path.of(System.getProperty("jpackage.app-path"));
  var icons= temporary();
  try{
    Reconciliator.reconcile(identity, "CSV Example", identity::equals, launcher, icons.resolve("spreadsheet.svg"),
      Map.of(".csv", icons.resolve("database.svg")), List.of(".csv"), Main::svg, _ -> {},
      found -> new Refused("More than one registration of CSV Example was found:\n"+found),
      held -> new Refused("Another program opens these files:\n"+held),
      locked -> new Refused("The desk does not let CSV Example open these files:\n"+locked),
      places -> new Refused("CSV Example can not write here:\n"+places),
      step -> new Refused("The registration of CSV Example stopped half way:\n"+step));
  }
  finally{ deleted(icons); }
}
```

The arguments, in order:

1. `identity`: the name under which the desk knows this registration. A letter followed by letters, digits and `_`. The example uses `"csv_example"`.
2. `name`: the name of the program as a person reads it, here `"CSV Example"`.
3. `belongsToFamily`: a test on identities. It holds for `identity`, and for every identity that an earlier version of the same program used. The library removes what those earlier versions registered. A program that never changes its identity passes `identity::equals`.
4. `command`: the file the desk starts. It must be a real program file, not a script line with arguments. The example passes its own launcher.
5. `programIcon`: the icon of the program, an SVG or a PNG file. On Windows the desk shows the icon stored inside the program file instead.
6. `icons`: for each extension, the icon of its files, an SVG or a PNG file. The extensions of this map are exactly the extensions the program has after the call: an extension of an earlier call that is missing here is given back.
7. `taken`: the extensions of the map that the program takes even when another program opens them now. An extension that another program opens and that is not in this list makes the call stop with `notOurs`.
8. `svg`: how to read an SVG file; see "Icons".
9. `replaced`: called with the command of an earlier registration of the family when that command is another file than `command`. A program that keeps a background process of an older copy can stop that copy here. The example does nothing.
10. to 14. Five functions, one for each way the call can stop. Each receives a text or a table and returns the exception that `reconcile` then throws. The program decides what the exception is and what happens to it; the example shows the text in a dialog and goes on.

| Function | The call stops because | What the function receives |
|---|---|---|
| `ambiguous` | two or more identities of the family are registered, so the library can not tell which one to continue | the identities, one for each line |
| `notOurs` | another program opens an extension of the map, and the extension is not in `taken` | for each such extension, the name of that program |
| `notTaken` | the desk does not allow a change for an extension in `taken` | for each such extension, what blocks the change |
| `notWritable` | a place the library must write is read only | the places, one for each line |
| `halfDone` | a step failed after the first change was made | the step and what the desk answered |

After `ambiguous`, `notOurs`, `notTaken` and `notWritable` nothing has changed.
After `halfDone` a later call of `reconcile` or of `eradicateAll` finishes or removes what is there.

Two programs can call the library at the same moment: the calls run one after the other.

## Icons

An icon is a square image, as an SVG file or as a PNG file.
The library turns it into what each desk needs; the program does not prepare other formats.

Java can not read SVG by itself, and SVG readers are large, so the library does not bring one.
The program gives the library a function that draws an SVG file as a square image of a given size in pixels.
The example uses the small library JSVG:

```java
static BufferedImage rendered(URL svg, int size){
  var document= new SVGLoader().load(svg);
  var image= new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
  var g= image.createGraphics();
  g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
  g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
  document.render((Component)null, g, new ViewBox(0, 0, size, size));
  g.dispose();
  return image;
}
```

```java
static BufferedImage svg(Path file, int size){
  try{ return rendered(file.toUri().toURL(), size); }
  catch (IOException e){ throw new UncheckedIOException(e); }
}
```

A program whose icons are all PNG files passes `(file, size) -> null`.

The same conversions are public, for a program that needs them elsewhere:

```java
byte[] png= Images.png(Path.of("icon.svg"), Main::svg);
byte[] ico= Images.ico(Path.of("icon.png"), Main::svg);
```

`Images.png` gives a PNG image of 256 by 256 pixels.
`Images.ico` gives a Windows icon with the sizes 16, 20, 24, 32, 40, 48, 64 and 256.

## Being started with a file

On Windows and on Linux the desk starts `command` with the path of the file as its one argument.

On macOS the desk starts `command` with the one argument `Reconciliator.openedByDesk`, and hands over the files a moment later.
The example covers the three desks in its `main`:

```java
public static void main(String[] args){
  try{ register(); }
  catch (Refused e){ JOptionPane.showMessageDialog(null, e.getMessage(), "CSV Example", JOptionPane.WARNING_MESSAGE); }
  if (args.length == 1 && args[0].equals(Reconciliator.openedByDesk)){
    Desktop.getDesktop().setOpenFileHandler(e -> e.getFiles().forEach(f -> EventQueue.invokeLater(() -> new Editor(Optional.of(f.toPath())))));
    return;
  }
  var file= Optional.of(args).filter(a -> a.length == 1).map(a -> Path.of(a[0]).toAbsolutePath());
  EventQueue.invokeLater(() -> new Editor(file));
}
```

## Unregistering: `Reconciliator.eradicateAll`

The button "Unregister" of the example removes everything and ends the program:

```java
static void unregister(){
  Reconciliator.eradicateAll(identity::equals,
    places -> new Refused("CSV Example can not write here:\n"+places),
    step -> new Refused("The removal of CSV Example stopped half way:\n"+step));
}
```

The first argument is the same test on identities as in `reconcile`: every identity of the family goes.
The two functions are `notWritable` and `halfDone`, as above.

## Asking the desk

```java
Map<String,String> who= Reconciliator.holders(List.of(".csv", ".txt"));
List<String> mine= Reconciliator.declared("csv_example");
List<String> versions= Reconciliator.identities(name -> name.startsWith("csv_example"));
Optional<Path> program= Reconciliator.commandOf("csv_example");
```

- `holders` gives, for each extension that a program opens, the name of that program. For a program registered through this library the name is its identity.
- `declared` gives the extensions an identity has.
- `identities` gives the registered identities of a family.
- `commandOf` gives the command of an identity.

A program that wants to ask the person before it takes an extension calls `holders` first, and puts the extension into `taken` only after a yes.

## What the person notices while the desk learns a change

A change is a call of `reconcile` that registers, changes an icon, adds or drops an extension, or a call of `eradicateAll`.
A call that changes nothing shows nothing.

| Desk | What the person notices |
|---|---|
| Linux with GNOME (also Ubuntu), Cinnamon, MATE, Xfce, LXQt, Pantheon; the file managers Files, Nemo, Caja, Thunar, PCManFM-Qt on any other Linux desk | Only the icons change, on the desktop and in open folder windows. Nothing closes, moves or flickers. |
| Linux with KDE Plasma 5 or 6 | The panel and the icons on the wallpaper disappear for about one second and come back. Open windows stay. Dolphin shows the new icons in the tab in front, and in another tab when the person brings that tab to the front. |
| Linux with COSMIC | The icons on the wallpaper disappear for a moment and come back. Each open folder window of the file manager closes and opens again, on the folder it was started with. |
| Windows | The desk draws its icons again. |
| macOS | The Finder shows the new icons. When the program takes an extension from another program, the system service that knows which program opens which file is started again. |

On Linux the desk is told twice, at once and six seconds later, because some desks look at new icons at most once in five seconds.
The new icons are on the screen within fifteen seconds of the call; on a slow machine that registers thousands of extensions, within a minute.

Limits on Linux:

- A file in a hidden folder, or outside the home folder of the person, that an open folder window shows while its program changes, keeps its old icon in that window until the person opens the folder again. This does not apply to KDE Plasma and COSMIC.
- The command `xdg-open` in a terminal chooses a program by the content of a file, not by its extension, on desks that the command does not know (seen on COSMIC, Sway, i3 and Hyprland). The file managers of those desks use the extension.
- A file manager that is not named in the table is not told. It shows the new icons when it starts again.

## What the library leaves on the machine

The numbers below are upper bounds.
`E` is the number of extensions of the program.
`T` is the number of those extensions that another program opened before.

| Desk | Files added | Existing files edited | Added files left after `eradicateAll` | Edited files not back in their earlier state after `eradicateAll` |
|---|---|---|---|---|
| Linux, every desk of the table above | at most 17 + 3 x E, in at most 9 new folders | at most 22 | 0 | 0 |
| Windows | at most E, in 1 new folder; and at most 3 + 6 x E entries in the settings of the desk | at most E entries in the settings of the desk | 0 | at most 2 x T entries |
| macOS | at most 5 + E, in at most 6 new folders | at most 1 | 0 | at most 1 |

Notes:

- "The earlier state" means the same content for the desk: the time of a file and the order of lines whose order has no meaning can differ.
- While a call runs, one more file exists; it is gone when the call returns.
- On Linux the count of added files is this high only on a machine where no program ever registered a file type for the person: then the desk writes 13 index files for the first time, and they go again with the last program that uses the library. On other machines those index files exist already: they are among the edited files, and 13 fewer files are added.
- On Linux the edited files are: those 13 index files; up to 6 files that hold the person's own choices of programs, touched only when they hold a line about this program; and up to 3 settings files of file managers, in which one value is changed and changed back so that the file manager draws its icons again.
- On Linux the files of the person that have one of the extensions are not edited: their content and their modification time stay. Each gets its times written again with the same values, which is what makes file managers look at it again.
- A program that changes the icon of an extension often never accumulates files: for each extension the library keeps the current image and at most the one before it.
- Windows: when the program takes an extension for which the person had chosen a program by hand, that choice is removed, and `eradicateAll` can not put it back: Windows does not let a program write such a choice. The program that opened the extension before the person chose is restored.
- macOS: when the program takes an extension, the person's file of chosen programs gets one entry for each taken extension. After `eradicateAll` those entries are still there and name a program that no longer exists, and an earlier choice of the person for such an extension is not put back.
- The Linux numbers are measured on 19 desks: Ubuntu 22.04 and 24.04, Fedora with GNOME, with KDE Plasma (the image-based Kinoite) and with COSMIC, Debian 12 and 13 with GNOME, KDE Plasma 5, Cinnamon, MATE and Xfce, Kubuntu, Xubuntu, Lubuntu, Linux Mint, openSUSE with KDE Plasma, elementary OS, Arch with Sway, Void with i3, and Omarchy with Hyprland. The Windows and macOS numbers come from reading the code and are not measured yet.

## The example program

`csv_example` is a window with a table, the buttons "Open", "Save", "Add row", "Add column" and "Unregister".
It registers itself at every start, takes `.csv`, and gives `.csv` back when the person presses "Unregister".
On Linux the Java runtime of a program with a window writes one small file about fonts into the home folder of the person; the example deletes that file too, when the example was the program that caused it.

To build the library, run its tests, and build the example, from the top folder of the repository:

```
java build/TestAll.java
java build/DeployExample.java
```

The first command writes `reconciliator.jar`.
The second writes the folder `out/csv_example`, a program that runs on the machine it was built on with no Java installed; its launcher is in that folder.
