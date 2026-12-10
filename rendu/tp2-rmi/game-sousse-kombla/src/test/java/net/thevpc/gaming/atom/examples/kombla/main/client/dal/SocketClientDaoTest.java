package net.thevpc.gaming.atom.examples.kombla.main.client.dal;

import net.thevpc.gaming.atom.examples.kombla.main.shared.dal.ProtocolCodec;
import net.thevpc.gaming.atom.examples.kombla.main.shared.dal.ProtocolConstants;
import net.thevpc.gaming.atom.examples.kombla.main.shared.engine.AppConfig;
import net.thevpc.gaming.atom.examples.kombla.main.shared.model.DynamicGameModel;
import net.thevpc.gaming.atom.examples.kombla.main.shared.model.StartGameInfo;
import net.thevpc.gaming.atom.model.Player;
import net.thevpc.gaming.atom.model.Sprite;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Tests SocketMainClientDAO against a fake server written in this file. */
public class SocketClientDaoTest {

    public static void main(String[] args) throws Exception {
        testHappyPath();
        testRefused();
        System.out.println("ALL CLIENT DAO TESTS PASSED");
    }

    static AppConfig cfg(int port) {
        AppConfig c = new AppConfig();
        c.setPlayerName("ada");
        c.setServerAddress("localhost");
        c.setServerPort(port);
        return c;
    }

    static void testHappyPath() throws Exception {
        try (ServerSocket ss = new ServerSocket(0)) {
            AtomicInteger command = new AtomicInteger(-1);
            CountDownLatch commandLatch = new CountDownLatch(1);
            Thread server = new Thread(() -> {
                try (Socket s = ss.accept()) {
                    DataInputStream in = new DataInputStream(s.getInputStream());
                    DataOutputStream out = new DataOutputStream(s.getOutputStream());
                    check(in.readInt() == ProtocolConstants.CONNECT, "server got CONNECT");
                    check(in.readInt() == ProtocolCodec.PROTOCOL_VERSION, "server got version");
                    check("ada".equals(in.readUTF()), "server got the name");
                    out.writeInt(ProtocolConstants.OK);
                    ProtocolCodec.writeStartGameInfo(out, new StartGameInfo(5, new int[12][12]));
                    out.flush();
                    for (long f = 1; f <= 3; f++) {
                        out.writeInt(ProtocolConstants.OK);
                        ProtocolCodec.writeModel(out, new DynamicGameModel(f, new ArrayList<Sprite>(), new ArrayList<Player>()));
                        out.flush();
                    }
                    command.set(in.readInt());      // the client presses LEFT
                    commandLatch.countDown();
                } catch (Throwable t) {
                    t.printStackTrace();
                }
            }, "fake-server");
            server.start();

            List<Long> frames = new CopyOnWriteArrayList<Long>();
            CountDownLatch framesLatch = new CountDownLatch(3);
            SocketMainClientDAO dao = new SocketMainClientDAO();
            dao.start(new MainClientDAOListener() {
                @Override
                public void onModelChanged(DynamicGameModel model) {
                    frames.add(model.getFrame());
                    framesLatch.countDown();
                }
            }, cfg(ss.getLocalPort()));
            StartGameInfo info = dao.connect();
            check(info.getPlayerId() == 5, "connect returns the player id");
            check(info.getMaze().length == 12, "connect returns the maze");
            check(framesLatch.await(3, TimeUnit.SECONDS), "3 snapshots received");
            check(frames.equals(java.util.Arrays.asList(1L, 2L, 3L)), "snapshots arrive in order");
            dao.sendMoveLeft();
            check(commandLatch.await(3, TimeUnit.SECONDS), "command reached the server");
            check(command.get() == ProtocolConstants.LEFT, "the command is LEFT");
            System.out.println("happy path OK");
            Thread.sleep(300);   // the fake server closes: the client should print one "server gone" line
        }
    }

    static void testRefused() throws Exception {
        try (ServerSocket ss = new ServerSocket(0)) {
            Thread server = new Thread(() -> {
                try (Socket s = ss.accept()) {
                    DataInputStream in = new DataInputStream(s.getInputStream());
                    DataOutputStream out = new DataOutputStream(s.getOutputStream());
                    in.readInt();
                    in.readInt();
                    in.readUTF();
                    out.writeInt(ProtocolConstants.KO);
                    out.writeUTF("game full");
                    out.flush();
                } catch (Throwable t) {
                    t.printStackTrace();
                }
            }, "fake-server-ko");
            server.start();
            SocketMainClientDAO dao = new SocketMainClientDAO();
            dao.start(null, cfg(ss.getLocalPort()));
            try {
                dao.connect();
                throw new AssertionError("connect must fail on KO");
            } catch (RuntimeException expected) {
                check(expected.getMessage().contains("game full"), "KO reason is in the exception");
                System.out.println("refusal OK: " + expected.getMessage());
            }
        }
    }

    static void check(boolean condition, String what) {
        if (!condition) {
            throw new AssertionError("FAILED: " + what);
        }
    }
}
