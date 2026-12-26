package fileassociations;

record Kept(String extension, FilePath program){
  static Kept of(Objective o){ return new Kept(o.extension().name(), o.program()); }
}
