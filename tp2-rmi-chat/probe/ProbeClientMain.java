import java.rmi.Naming;

public class ProbeClientMain {
    public static void main(String[] args) throws Exception {
        Probe api = (Probe) Naming.lookup("rmi://localhost:1101/probe");
        Box b = new Box(1);
        int r = api.bump(b);
        System.out.println(r + " " + b.n);
        System.out.println(api.last() == api.last());
    }
}
