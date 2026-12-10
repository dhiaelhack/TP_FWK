import java.rmi.Remote;
import java.rmi.RemoteException;

/** The remote contract. Every method declares RemoteException. */
public interface ChatServer extends Remote {
    void send(Message m) throws RemoteException;

    /** returns the next waiting message, or null when there is none */
    Message read() throws RemoteException;

    String name() throws RemoteException;
}
