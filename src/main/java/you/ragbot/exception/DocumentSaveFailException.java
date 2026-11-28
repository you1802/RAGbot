package you.ragbot.exception;

public class DocumentSaveFailException extends RuntimeException {
    public DocumentSaveFailException(String message) {
        super(message);
    }
}