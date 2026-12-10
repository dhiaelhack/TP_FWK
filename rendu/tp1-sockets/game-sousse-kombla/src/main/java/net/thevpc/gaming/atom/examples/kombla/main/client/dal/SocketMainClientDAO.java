package net.thevpc.gaming.atom.examples.kombla.main.client.dal;

import net.thevpc.gaming.atom.examples.kombla.main.shared.dal.ProtocolCodec;
import net.thevpc.gaming.atom.examples.kombla.main.shared.dal.ProtocolConstants;
import net.thevpc.gaming.atom.examples.kombla.main.shared.engine.AppConfig;
import net.thevpc.gaming.atom.examples.kombla.main.shared.model.DynamicGameModel;
import net.thevpc.gaming.atom.examples.kombla.main.shared.model.StartGameInfo;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.Socket;
import java.net.SocketException;

/**
 * TCP client side of the data access layer.
 * Threads: the engine thread calls start/connect/send*, one daemon thread
 * ("kombla-reader") reads snapshots and calls the listener.
 */
public class SocketMainClientDAO implements MainClientDAO {
    private MainClientDAOListener listener;
    private AppConfig cfg;
    private Socket socket;
    private DataInputStream in;
    private DataOutputStream out;
    /** one writer at a time on the output stream */
    private final Object writeLock = new Object();
    private volatile boolean closed;

    /** non blocking: store the listener and the config, open nothing */
    @Override
    public void start(MainClientDAOListener listener, AppConfig properties) {
        this.listener = listener;
        this.cfg = properties;
    }

    /** blocking: socket, handshake, then the reader thread */
    @Override
    public StartGameInfo connect() {
        try {
            socket = new Socket(cfg.getServerAddress(), cfg.getServerPort());
            socket.setTcpNoDelay(true);
            in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
            out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
            StartGameInfo info = handshake();
            // the reader starts only after the handshake succeeded
            Thread reader = new Thread(this::onLoopReceiveModelChanged, "kombla-reader");
            reader.setDaemon(true);
            reader.start();
            return info;
        } catch (IOException e) {
            closeQuietly();
            throw new RuntimeException("cannot connect to game: " + e.getMessage(), e);
        } catch (RuntimeException e) {
            closeQuietly();
            throw e;
        }
    }

    // CONNECT + version + name  ->  OK + start info   or   KO + reason
    private StartGameInfo handshake() throws IOException {
        String name = cfg.getPlayerName();
        if (name == null || name.trim().isEmpty()) {
            name = "player";
        }
        synchronized (writeLock) {
            out.writeInt(ProtocolConstants.CONNECT);
            out.writeInt(ProtocolCodec.PROTOCOL_VERSION);
            out.writeUTF(name);
            out.flush();
        }
        int code = in.readInt();
        if (code == ProtocolConstants.OK) {
            return ProtocolCodec.readStartGameInfo(in);
        }
        if (code == ProtocolConstants.KO) {
            throw new RuntimeException("server refused the connection: " + in.readUTF());
        }
        throw new IOException("unexpected frame " + code);
    }

    @Override
    public void sendMoveLeft() {
        sendCommand(ProtocolConstants.LEFT);
    }

    @Override
    public void sendMoveRight() {
        sendCommand(ProtocolConstants.RIGHT);
    }

    @Override
    public void sendMoveUp() {
        sendCommand(ProtocolConstants.UP);
    }

    @Override
    public void sendMoveDown() {
        sendCommand(ProtocolConstants.DOWN);
    }

    @Override
    public void sendFire() {
        sendCommand(ProtocolConstants.FIRE);
    }

    // fire and forget: one int, flushed, no reply expected
    private void sendCommand(int code) {
        if (closed || out == null) {
            return;
        }
        try {
            synchronized (writeLock) {
                out.writeInt(code);
                out.flush();
            }
        } catch (IOException e) {
            System.out.println("cannot send command, closing: " + e.getMessage());
            closeQuietly();
        }
    }

    // reader thread: OK + model, forever, until the connection ends
    private void onLoopReceiveModelChanged() {
        try {
            while (!closed) {
                int code = in.readInt();                       // blocks
                if (code != ProtocolConstants.OK) {
                    throw new IOException("unexpected frame " + code);
                }
                DynamicGameModel model = ProtocolCodec.readModel(in);
                listener.onModelChanged(model);                // last action of the loop
            }
        } catch (EOFException | SocketException e) {
            if (!closed) {
                System.out.println("server gone: " + e);
            }
        } catch (IOException | RuntimeException e) {
            if (!closed) {
                e.printStackTrace();
            }
        } finally {
            closeQuietly();
        }
    }

    private void closeQuietly() {
        closed = true;
        try {
            if (socket != null) {
                socket.close();
            }
        } catch (IOException ignored) {
        }
    }
}
