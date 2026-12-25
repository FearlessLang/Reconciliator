package fileassociationmanager;

import java.util.List;

@SuppressWarnings("serial") final class Failed extends RuntimeException{
  final String error;
  final List<String> details;
  Failed(String error, String text, List<String> details){
    super(text);
    this.error = error;
    this.details = details;
  }
}
