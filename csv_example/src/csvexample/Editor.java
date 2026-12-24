package csvexample;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import javax.swing.JButton;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.table.DefaultTableModel;

final class Editor{
  private final JFrame frame= new JFrame();
  private final DefaultTableModel cells= new DefaultTableModel();
  private final JTable table= new JTable(cells);
  private Optional<Path> file;
  Editor(Optional<Path> file){
    this.file = file;
    var buttons= new JPanel(new FlowLayout(FlowLayout.LEFT));
    buttons.add(button("open", this::open));
    buttons.add(button("save", this::save));
    buttons.add(button("addRow", () -> cells.addRow(new Object[cells.getColumnCount()])));
    buttons.add(button("addColumn", () -> cells.addColumn(name(cells.getColumnCount()))));
    buttons.add(button("eradicateAll", this::unregister));
    frame.add(buttons, BorderLayout.NORTH);
    frame.add(new JScrollPane(table), BorderLayout.CENTER);
    frame.setIconImage(Main.icon());
    frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
    frame.setSize(720, 480);
    frame.setLocationByPlatform(true);
    displayed(file.map(Editor::read).orElse(List.of(List.of("", "", ""))));
    frame.setVisible(true);
  }
  private static JButton button(String text, Runnable action){
    var res= new JButton(text);
    res.addActionListener(_ -> action.run());
    return res;
  }
  private static String name(int column){ return String.valueOf((char)('A' + column % 26)); }
  private void displayed(List<List<String>> rows){
    var width= rows.stream().mapToInt(List::size).max().orElse(1);
    cells.setDataVector(new Object[0][0], IntStream.range(0, width).mapToObj(Editor::name).toArray());
    rows.forEach(r -> cells.addRow(r.toArray()));
    frame.setTitle(file.map(f -> f.getFileName()+" - ").orElse("")+"CSV Example");
  }
  private void open(){
    var chooser= new JFileChooser();
    if (chooser.showOpenDialog(frame) != JFileChooser.APPROVE_OPTION){ return; }
    var chosen= chooser.getSelectedFile().toPath();
    var rows= read(chosen);
    file = Optional.of(chosen);
    displayed(rows);
  }
  private void save(){
    if (table.isEditing()){ table.getCellEditor().stopCellEditing(); }
    var chosen= file;
    if (chosen.isEmpty()){
      var chooser= new JFileChooser();
      if (chooser.showSaveDialog(frame) != JFileChooser.APPROVE_OPTION){ return; }
      chosen = Optional.of(chooser.getSelectedFile().toPath());
    }
    var rows= IntStream.range(0, cells.getRowCount()).mapToObj(this::row).toList();
    try{ Files.writeString(chosen.get(), String.join("\n", rows)+"\n"); }
    catch (IOException e){ throw new UncheckedIOException(e); }
    file = chosen;
    frame.setTitle(file.get().getFileName()+" - CSV Example");
  }
  private void unregister(){
    var asked= "Stop opening .csv files with CSV Example, and close every window of CSV Example?\nChanges that are not saved are lost.";
    if (JOptionPane.showConfirmDialog(frame, asked, "CSV Example", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION){ return; }
    try{ Main.unregister(); }
    catch (Main.CanNotOpen e){ JOptionPane.showMessageDialog(frame, Main.wrapped(e.getMessage()), "CSV Example", JOptionPane.WARNING_MESSAGE); return; }
    Main.withoutFonts();
    var launcher= ProcessHandle.current().info().command();
    var own= Stream.concat(Stream.of(ProcessHandle.current()), ProcessHandle.current().parent().stream()).toList();
    ProcessHandle.allProcesses().filter(p -> !own.contains(p) && p.info().command().equals(launcher)).forEach(ProcessHandle::destroy);
    System.exit(0);
  }
  private String row(int r){ return IntStream.range(0, cells.getColumnCount()).mapToObj(c -> quoted(Objects.requireNonNullElse(cells.getValueAt(r, c), "").toString())).collect(Collectors.joining(",")); }
  private static String quoted(String cell){
    if (cell.chars().noneMatch(c -> c == ',' || c == '"' || c == '\n')){ return cell; }
    return "\""+cell.replace("\"", "\"\"")+"\"";
  }
  static List<List<String>> read(Path file){
    String text;
    try{ text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8); }
    catch (IOException e){ throw new UncheckedIOException(e); }
    var rows= new ArrayList<List<String>>();
    var row= new ArrayList<String>();
    var cell= new StringBuilder();
    var inQuotes= false;
    for (var i= 0; i < text.length(); i += 1){
      var c= text.charAt(i);
      if (inQuotes && c == '"' && i + 1 < text.length() && text.charAt(i + 1) == '"'){ cell.append('"'); i += 1; continue; }
      if (c == '"'){ inQuotes = !inQuotes; continue; }
      if (inQuotes || c != ',' && c != '\n' && c != '\r'){ cell.append(c); continue; }
      if (c == '\r'){ continue; }
      row.add(cell.toString());
      cell.setLength(0);
      if (c == '\n'){ rows.add(List.copyOf(row)); row.clear(); }
    }
    if (cell.length() > 0 || !row.isEmpty()){ row.add(cell.toString()); rows.add(List.copyOf(row)); }
    return List.copyOf(rows);
  }
}
