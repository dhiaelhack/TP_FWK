package net.thevpc.gaming.atom.examples.kombla.main.server.dal;

import net.thevpc.gaming.atom.examples.kombla.main.shared.dal.ProtocolCodec;
import net.thevpc.gaming.atom.examples.kombla.main.shared.dal.ProtocolConstants;
import net.thevpc.gaming.atom.examples.kombla.main.shared.engine.AppConfig;
import net.thevpc.gaming.atom.examples.kombla.main.shared.model.DynamicGameModel;
import net.thevpc.gaming.atom.examples.kombla.main.shared.model.StartGameInfo;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * TCP server side of the data access layer.
 * Threads: "kombla-acceptor" accepts connections, "kombla-worker-N" reads the
 * commands of one client each, the engine thread calls sendModelChanged.
 */
public class SocketMainServerDAO implements MainServerDAO {
    /** run with -Dkombla.debug=true to log the frames */
    private static final boolean DEBUG = Boolean.getBoolean("kombla.debug");
    private static final int MAX_PLAYERS = 4;

    private MainServerDAOListener listener;
    private ServerSocket serverSocket;
    private ExecutorService workers;
    private volatile boolean running;

    /** playerId -> session; only fully connected players are in the table */
    private final Map<Integer, ClientSession> sessions = new ConcurrentHashMap<Integer, ClientSession>();
    /** serializes "check the limit + create the player + register" */
    private final Object joinLock = new Object();

    // counters for the bandwidth figure (frames x bytes x 25 Hz x players)
    private final AtomicLong framesSent = new AtomicLong();
    private final AtomicLong bytesSent = new AtomicLong();
    private final AtomicLong broadcasts = new AtomicLong();

    /** everything the server knows about one connected client */
    private static final class ClientSession {
        final Socket socket;
        final DataInputStream in;
        final DataOutputStream out;
        /** one writer at a time on this client's output stream */
        final Object writeLock = new Object();
        final AtomicBoolean closed = new AtomicBoolean();
        volatile int playerId = -1;

        ClientSession(Socket socket) throws IOException {
            this.socket = socket;
            this.in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
            this.out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
        }
    }

    /** non blocking: bind the port, start the acceptor, nothing else */
    @Override
    public void start(MainServerDAOListener listener, AppConfig properties) {
        this.listener = listener;
        try {
            serverSocket = new ServerSocket(properties.getServerPort());
        } catch (IOException e) {
            throw new RuntimeException("cannot listen on port " + properties.getServerPort()
                    + ": " + e.getMessage(), e);
        }
        running = true;
        workers = Executors.newCachedThreadPool(new ThreadFactory() {
            private final AtomicInteger n = new AtomicInteger();

            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "kombla-worker-" + n.incrementAndGet());
                t.setDaemon(true);
                return t;
            }
        });
        Thread acceptor = new Thread(this::acceptLoop, "kombla-acceptor");
        acceptor.setDaemon(true);
        acceptor.start();
        System.out.println("kombla server listening on port " + serverSocket.getLocalPort());
    }

    // ------------------------------------------------------------ accept
    private void acceptLoop() {
        while (running) {
            try {
                Socket socket = serverSocket.accept();            // blocks
                socket.setTcpNoDelay(true);
                final ClientSession session = new ClientSession(socket);
                workers.execute(() -> processClient(session));
            } catch (IOException e) {
                if (serverSocket.isClosed()) {
                    break;
                }
                System.out.println("accept failed: " + e);
            }
        }
    }

    // ------------------------------------------------------------ one worker per client
    private void processClient(ClientSession s) {
        try {
            if (!handleConnect(s)) {
                return;                                           // refused: the finally closes it
            }
            while (running && !s.closed.get()) {
                int code = s.in.readInt();                        // blocks
                switch (code) {
                    case ProtocolConstants.LEFT:
                        listener.onReceiveMoveLeft(s.playerId);
                        break;
                    case ProtocolConstants.RIGHT:
                        listener.onReceiveMoveRight(s.playerId);
                        break;
                    case ProtocolConstants.UP:
                        listener.onReceiveMoveUp(s.playerId);
                        break;
                    case ProtocolConstants.DOWN:
                        listener.onReceiveMoveDown(s.playerId);
                        break;
                    case ProtocolConstants.FIRE:
                        listener.onReceiveReleaseBomb(s.playerId);
                        break;
                    default:
                        throw new IOException("unknown code " + code);
                }
            }
        } catch (EOFException | SocketException e) {
            // normal end of the conversation: the client left
        } catch (IOException | RuntimeException e) {
            System.out.println("closing connection (" + describe(s) + "): " + e);
        } finally {
            removeSession(s);
        }
    }

    /** CONNECT + version + name -> OK + start info, or KO + reason. Returns false if refused. */
    private boolean handleConnect(ClientSession s) throws IOException {
        int code = s.in.readInt();
        if (code != ProtocolConstants.CONNECT) {
            throw new IOException("first frame must be CONNECT, got " + code);
        }
        int version = s.in.readInt();
        String name = s.in.readUTF();
        if (version != ProtocolCodec.PROTOCOL_VERSION) {
            refuse(s, "bad protocol version " + version);
            return false;
        }
        synchronized (joinLock) {
            if (sessions.size() >= MAX_PLAYERS) {
                refuse(s, "game full");
                return false;
            }
            StartGameInfo info = listener.onReceivePlayerJoined(name);
            s.playerId = info.getPlayerId();
            synchronized (s.writeLock) {
                s.out.writeInt(ProtocolConstants.OK);
                ProtocolCodec.writeStartGameInfo(s.out, info);
                s.out.flush();
            }
            // registered only after the handshake bytes are written: the broadcast
            // can never put a snapshot in the middle of the handshake
            sessions.put(s.playerId, s);
        }
        System.out.println("player " + s.playerId + " (" + name + ") connected from "
                + s.socket.getRemoteSocketAddress());
        return true;
    }

    private void refuse(ClientSession s, String reason) throws IOException {
        synchronized (s.writeLock) {
            s.out.writeInt(ProtocolConstants.KO);
            s.out.writeUTF(reason);
            s.out.flush();
        }
        System.out.println("connection refused: " + reason);
    }

    // ------------------------------------------------------------ broadcast (engine thread)
    @Override
    public void sendModelChanged(DynamicGameModel model) {
        if (sessions.isEmpty()) {
            return;
        }
        // encode once, send the same bytes to everybody
        byte[] frame;
        try {
            ByteArrayOutputStream bs = new ByteArrayOutputStream(1024);
            DataOutputStream d = new DataOutputStream(bs);
            d.writeInt(ProtocolConstants.OK);
            ProtocolCodec.writeModel(d, model);
            d.flush();
            frame = bs.toByteArray();
        } catch (IOException | RuntimeException e) {
            System.out.println("cannot encode snapshot, frame skipped: " + e);
            return;
        }
        int clients = 0;
        for (ClientSession s : sessions.values()) {
            try {
                synchronized (s.writeLock) {
                    s.out.write(frame);
                    s.out.flush();
                }
                framesSent.incrementAndGet();
                bytesSent.addAndGet(frame.length);
                clients++;
            } catch (IOException e) {
                removeSession(s);               // one bad peer kills nobody else
            }
        }
        if (DEBUG && broadcasts.incrementAndGet() % 100 == 0) {
            System.out.println("DEBUG snapshot frame=" + model.getFrame() + " " + frame.length
                    + " bytes x " + clients + " clients, total frames=" + framesSent.get()
                    + " bytes=" + bytesSent.get());
        }
    }

    // ------------------------------------------------------------ cleanup
    /** idempotent: the worker and the broadcast may both notice a dead client */
    private void removeSession(ClientSession s) {
        if (!s.closed.compareAndSet(false, true)) {
            return;
        }
        if (s.playerId >= 0) {
            sessions.remove(s.playerId, s);
            System.out.println("player " + s.playerId + " disconnected (" + sessions.size() + " left)");
        }
        try {
            s.socket.close();
        } catch (IOException ignored) {
        }
    }

    private static String describe(ClientSession s) {
        return s.playerId >= 0 ? "player " + s.playerId : "not connected yet";
    }

    // ------------------------------------------------------------ observation
    public int getLocalPort() {
        return serverSocket.getLocalPort();
    }

    public int getSessionCount() {
        return sessions.size();
    }

    public long getFramesSent() {
        return framesSent.get();
    }

    public long getBytesSent() {
        return bytesSent.get();
    }

    public void close() {
        running = false;
        try {
            serverSocket.close();
        } catch (IOException ignored) {
        }
        for (ClientSession s : sessions.values()) {
            removeSession(s);
        }
        workers.shutdownNow();
    }
}
