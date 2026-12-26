package fileassociationmanager;

enum Os{
  windows("Windows", ".exe"), linux("Linux", ""), mac("macOS", "");
  final String title;
  final String end;
  Os(String title, String end){
    this.title = title;
    this.end = end;
  }
  static final Os here= System.getProperty("os.name").startsWith("Windows") ? windows : System.getProperty("os.name").startsWith("Mac") ? mac : linux;
}
