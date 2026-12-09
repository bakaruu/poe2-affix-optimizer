package dev.bakaru.affixoptimizer.pob;

/** PoB could not do what was asked: the process failed, timed out, or rejected the input. */
public class PobException extends RuntimeException {

    public PobException(String message) {
        super(message);
    }

    public PobException(String message, Throwable cause) {
        super(message, cause);
    }
}
