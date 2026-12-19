package fileassociations;

import java.util.Optional;

record Kept(String extension, FilePath program){
  static Kept of(Objective o){ return new Kept(o.extension().name(), o.program()); }
  IconAssociation association(FamilyId familyId, String icon, FamilyId owner){ return new IconAssociation(familyId, extension, Optional.of(program), new AbstractIcon(icon), owner); }
}
