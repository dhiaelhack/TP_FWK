import java.rmi.Naming;
import java.rmi.RemoteException;
import java.util.Scanner;

/** usage: java ChatClient rmi://localhost:1099/chat yourName */
public class ChatClient {
    public static void main(String[] args) throws Exception {
        String url = args[0];                              // registry URL from args[0]
        String me = args.length > 1 ? args[1] : "anonymous";
        final ChatServer api = (ChatServer) Naming.lookup(url);
        System.out.println("connected to '" + api.name() + "' as " + me);

        // naive polling: ask the server again and again
        Thread poller = new Thread(() -> {
            try {
                while (true) {
                    Message m = api.read();                // a round trip every time
                    if (m != null) {
                        System.out.println(m);
                    } else {
                        Thread.sleep(200);
                    }
                }
            } catch (RemoteException e) {
                System.out.println("server unreachable, bye.");
                System.exit(1);
            } catch (InterruptedException e) {
                // stopped
            }
        }, "poller");
        poller.setDaemon(true);
        poller.start();

        Scanner kb = new Scanner(System.in);
        try {
            while (kb.hasNextLine()) {
                api.send(new Message(me, kb.nextLine()));
            }
        } catch (RemoteException e) {
            System.out.println("server unreachable, bye.");
            System.exit(1);
        }
    }
}
