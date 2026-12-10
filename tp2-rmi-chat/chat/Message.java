import java.io.Serializable;

/** A chat message. Serializable: it crosses the network as a copy. */
public class Message implements Serializable {
    private static final long serialVersionUID = 1L;
    public final String from;
    public final String text;
    public final long timestamp;

    public Message(String from, String text) {
        this.from = from;
        this.text = text;
        this.timestamp = System.currentTimeMillis();
    }

    @Override
    public String toString() {
        return "[" + from + "] " + text;
    }
}
