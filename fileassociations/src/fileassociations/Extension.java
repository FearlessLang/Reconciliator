package fileassociations;

import java.util.Optional;

public record Extension(String name){
  private static final String rule= "[a-z0-9]{1,14}";
  public Extension{ Util.check(name.matches(rule)); }
  static Optional<Extension> read(String desk){ return Optional.of(Util.lower(desk)).filter(n -> n.matches(rule)).map(Extension::new); }
}
