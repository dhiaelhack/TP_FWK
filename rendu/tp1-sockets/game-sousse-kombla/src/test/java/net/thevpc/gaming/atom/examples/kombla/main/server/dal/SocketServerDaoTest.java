package net.thevpc.gaming.atom.examples.kombla.main.server.dal;

import net.thevpc.gaming.atom.examples.kombla.main.shared.dal.ProtocolCodec;
import net.thevpc.gaming.atom.examples.kombla.main.shared.dal.ProtocolConstants;
import net.thevpc.gaming.atom.examples.kombla.main.shared.engine.AppConfig;
import net.thevpc.gaming.atom.examples.kombla.main.shared.model.DynamicGameModel;
import net.thevpc.gaming.atom.examples.kombla.main.shared.model.StartGameInfo;
import net.thevpc.gaming.atom.model.Player;
import net.thevpc.gaming.atom.model.Sprite;

import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.Socket;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Tests SocketMainServerDAO with a fake engine (listener) and fake clients. */
public class SocketServerDaoTest {

    /** plays the engine: hands out player ids and records every call */
    static class FakeListener implements MainServerDAOListener {
        final AtomicInteger nextId = new AtomicInteger(1);
        final BlockingQueue<String> events = new LinkedBlockingQueue<String>();

        public StartGameInfo onReceivePlayerJoined(String name) {
            int id = nextId.getAndIncrement();
            events.add("joined " + id + " " + name);
            return new StartGameInfo(id, new int[12][12]);
        }

        public void onReceiveMoveLeft(int id) { events.add("left " + id); }
        public void onReceiveMoveRight(int id) { events.add("right " + id); }
        public void onReceiveMoveUp(int id) { events.add("up " + id); }
        public void onReceiveMoveDown(int id) { events.add("down " + id); }
        public void onReceiveReleaseBomb(int id) { events.add("bomb " + id); }

        void expect(String expected) throws Exception {
            String got = events.poll(3, TimeUnit.SECONDS);
            check(expected.equals(got), "listener event '" + expected + "' (got " + got + ")");
        }
    }

    /** a raw client that speaks the protocol by hand */
    static class FakeClient {
        final Socket socket;
        final DataInputStream in;
        final DataOutputStream out;
        String refusal;

        FakeClient(int port) throws IOException {
            socket = new Socket("localhost", port);
            socket.setSoTimeout(3000);           // a hang becomes a failure, not a freeze
            socket.setTcpNoDelay(true);
            in = new DataInputStream(socket.getInputStream());
            out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
        }

        /** returns the player id, or -1 if refused (the reason is in 'refusal') */
        int connect(String name, int version) throws IOException {
            out.writeInt(ProtocolConstants.CONNECT);
            out.writeInt(version);
            out.writeUTF(name);
            out.flush();
            int code = in.readInt();
            if (code == ProtocolConstants.OK) {
                return ProtocolCodec.readStartGameInfo(in).getPlayerId();
            }
            if (code == ProtocolConstants.KO) {
                refusal = in.readUTF();
                return -1;
            }
            throw new IOException("unexpected frame " + code);
        }

        long readFrame() throws IOException {
            int code = in.readInt();
            check(code == ProtocolConstants.OK, "snapshot starts with OK");
            return ProtocolCodec.readModel(in).getFrame();
        }

        void send(int code) throws IOException {
            out.writeInt(code);
            out.flush();
        }

        void close() throws IOException {
            socket.close();
        }
    }

    static DynamicGameModel model(long frame) {
        return new DynamicGameModel(frame, new ArrayList<Sprite>(), new ArrayList<Player>());
    }

    public static void main(String[] args) throws Exception {
        FakeListener l = new FakeListener();
        SocketMainServerDAO dao = new SocketMainServerDAO();
        AppConfig cfg = new AppConfig();
        cfg.setServerPort(0);                    // any free port
        dao.start(l, cfg);
        int port = dao.getLocalPort();
        int version = ProtocolCodec.PROTOCOL_VERSION;

        // 1. connect, snapshot, the five commands
        FakeClient a = new FakeClient(port);
        check(a.connect("ada", version) == 1, "ada gets player id 1");
        l.expect("joined 1 ada");
        dao.sendModelChanged(model(7));
        check(a.readFrame() == 7, "ada receives frame 7");
        a.send(ProtocolConstants.LEFT);  l.expect("left 1");
        a.send(ProtocolConstants.RIGHT); l.expect("right 1");
        a.send(ProtocolConstants.UP);    l.expect("up 1");
        a.send(ProtocolConstants.DOWN);  l.expect("down 1");
        a.send(ProtocolConstants.FIRE);  l.expect("bomb 1");
        System.out.println("connect + snapshot + 5 commands OK");

        // 2. a second client receives the same snapshots
        FakeClient b = new FakeClient(port);
        check(b.connect("bob", version) == 2, "bob gets player id 2");
        l.expect("joined 2 bob");
        dao.sendModelChanged(model(8));
        check(a.readFrame() == 8 && b.readFrame() == 8, "both receive frame 8");
        System.out.println("two clients OK");

        // 3. refusals
        FakeClient bad = new FakeClient(port);
        check(bad.connect("x", 99) == -1, "wrong version refused");
        check(bad.refusal.contains("protocol version"), "reason mentions the version");
        bad.close();
        FakeClient wrong = new FakeClient(port);
        wrong.send(ProtocolConstants.LEFT);      // first frame is not CONNECT
        try {
            wrong.in.readInt();
            throw new AssertionError("FAILED: server must close a connection that does not start with CONNECT");
        } catch (EOFException | SocketException expected) {
            // closed by the server
        }
        wrong.close();
        System.out.println("refusals OK");

        // 4. the limit of four players
        FakeClient c = new FakeClient(port);
        check(c.connect("cy", version) == 3, "third player");
        FakeClient d = new FakeClient(port);
        check(d.connect("di", version) == 4, "fourth player");
        FakeClient e = new FakeClient(port);
        check(e.connect("ed", version) == -1, "fifth player refused");
        check("game full".equals(e.refusal), "reason is 'game full'");
        e.close();
        check(dao.getSessionCount() == 4, "four sessions registered");
        System.out.println("player limit OK");

        // 5. one client leaves: the others keep receiving, nothing crashes
        a.close();
        long deadline = System.currentTimeMillis() + 3000;
        while (dao.getSessionCount() != 3 && System.currentTimeMillis() < deadline) {
            Thread.sleep(20);
        }
        check(dao.getSessionCount() == 3, "ada's session removed");
        dao.sendModelChanged(model(9));
        check(b.readFrame() == 9, "bob still receives after ada left");
        System.out.println("disconnection OK");

        System.out.println("frames sent=" + dao.getFramesSent() + " bytes sent=" + dao.getBytesSent());
        dao.close();
        System.out.println("ALL SERVER DAO TESTS PASSED");
    }

    static void check(boolean condition, String what) {
        if (!condition) {
            throw new AssertionError("FAILED: " + what);
        }
    }
}
