import java.io.*;
import java.net.*;

public class PingServer {
    public static void main(String[] args) throws IOException {
        // open the phone line: listen on port 7070
        try (ServerSocket ss = new ServerSocket(7070)) {
            System.out.println("listening on 7070");
            while (true) {
                // wait here until a client calls (blocking)
                Socket s = ss.accept();
                // give this client to its own thread, then go back to waiting
                new Thread(() -> handle(s)).start();
            }
        }
    }

    static void handle(Socket s) {
        try (
            DataInputStream in = new DataInputStream(s.getInputStream());
            DataOutputStream out = new DataOutputStream(s.getOutputStream())
        ) {
            // wait for the client's name (returns only after the client wrote AND flushed)
            String name = in.readUTF();
            System.out.println("hello from " + name);
            // answer, then push it out
            out.writeUTF("PONG " + name);
            out.flush();
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}
