import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.util.Arrays;

public class ChatServerMain {
    // static fields keep the registry and the servant strongly reachable,
    // otherwise the distributed garbage collector may remove them
    private static Registry registry;
    private static ChatServerImpl servant;

    public static void main(String[] args) throws Exception {
        registry = LocateRegistry.createRegistry(1099);
        servant = new ChatServerImpl("chat");
        registry.rebind("chat", servant);
        System.out.println("bound: " + Arrays.toString(registry.list()));
        System.out.println("chat server ready on rmi://localhost:1099/chat");
        Thread.currentThread().join();   // keep the JVM alive
    }
}
