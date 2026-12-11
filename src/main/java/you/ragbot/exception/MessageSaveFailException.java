package you.ragbot.exception;

public class MessageSaveFailException extends RuntimeException {
    public MessageSaveFailException(String message, Throwable cause) {
        super(message, cause);
    }
}
