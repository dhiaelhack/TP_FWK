import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;

public class ProbeImpl extends UnicastRemoteObject implements Probe {
    Box held;

    public ProbeImpl() throws RemoteException {
    }

    public int bump(Box b) {
        b.n = 99;
        held = b;
        return b.n;
    }

    public Box last() {
        return held;
    }
}
