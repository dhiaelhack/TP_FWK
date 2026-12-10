import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;
import java.util.ArrayDeque;
import java.util.Queue;

/** The servant. Extending UnicastRemoteObject exports it as soon as it is built. */
public class ChatServerImpl extends UnicastRemoteObject implements ChatServer {
    private final Queue<Message> box = new ArrayDeque<Message>();
    private final String name;

    public ChatServerImpl(String name) throws RemoteException {
        this.name = name;
    }

    // RMI calls arrive on pool threads: the queue is guarded by one lock
    @Override
    public void send(Message m) {
        synchronized (box) {
            box.add(m);
        }
        System.out.println("received " + m);
    }

    @Override
    public Message read() {
        synchronized (box) {
            return box.poll();      // null when empty
        }
    }

    @Override
    public String name() {
        return name;
    }
}
