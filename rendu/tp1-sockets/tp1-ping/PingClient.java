import java.io.*;
import java.net.*;

public class PingClient {
    public static void main(String[] args) throws IOException {
        // dial the server
        try (
            Socket s = new Socket("localhost", 7070);
            DataInputStream in = new DataInputStream(s.getInputStream());
            DataOutputStream out = new DataOutputStream(s.getOutputStream())
        ) {
            out.writeUTF("ada");
            out.flush();   // do not forget: without it the server waits forever
            System.out.println(in.readUTF());
        }
    }
}
