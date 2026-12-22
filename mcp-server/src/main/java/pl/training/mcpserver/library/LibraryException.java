package pl.training.mcpserver.library;

/**
 * Business error. The message goes to the model as a tool error, so it should say what to do next.
 */
public class LibraryException extends RuntimeException {

    public LibraryException(String message) {
        super(message);
    }

}
