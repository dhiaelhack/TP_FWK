import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;

public class ProbeServerMain {
    private static Registry registry;   // fields, not locals: keep them reachable
    private static ProbeImpl servant;

    public static void main(String[] args) throws Exception {
        registry = LocateRegistry.createRegistry(1101);
        servant = new ProbeImpl();
        registry.rebind("probe", servant);
        System.out.println("probe ready on port 1101");
        Thread.currentThread().join();
    }
}
