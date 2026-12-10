package net.thevpc.gaming.atom.examples.kombla.main.server.dal;

import net.thevpc.gaming.atom.examples.kombla.main.shared.dal.GameClientCallback;
import net.thevpc.gaming.atom.examples.kombla.main.shared.dal.GameServer;
import net.thevpc.gaming.atom.examples.kombla.main.shared.dal.RmiConstants;
import net.thevpc.gaming.atom.examples.kombla.main.shared.engine.AppConfig;
import net.thevpc.gaming.atom.examples.kombla.main.shared.model.DynamicGameModel;
import net.thevpc.gaming.atom.examples.kombla.main.shared.model.StartGameInfo;

import java.rmi.RemoteException;
import java.rmi.registry.LocateRegistry;
import java.rmi.registry.Registry;
import java.rmi.server.UnicastRemoteObject;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** RMI server side. RMI pool threads call the servant; one "kombla-push-N" thread per client. */
public class RmiMainServerDAO implements MainServerDAO {
    private static final int MAX_PLAYERS = 4;

    private MainServerDAOListener listener;
    // fields, not locals: the registry and the servant must stay strongly reachable (distributed GC)
    private Registry registry;
    private Servant servant;
    private final Map<Integer, Pusher> pushers = new ConcurrentHashMap<Integer, Pusher>();
    private final Object joinLock = new Object();

    @Override
    public void start(MainServerDAOListener listener, AppConfig properties) {
        this.listener = listener;
        try {
            registry = LocateRegistry.createRegistry(properties.getServerPort());
            servant = new Servant();
            registry.rebind(RmiConstants.SERVER_NAME, servant);
        } catch (RemoteException e) {
            throw new RuntimeException("cannot start RMI server on port "
                    + properties.getServerPort() + ": " + e.getMessage(), e);
        }
        System.out.println("kombla RMI server bound as '" + RmiConstants.SERVER_NAME
                + "' on port " + properties.getServerPort());
    }

    /** engine thread: must never block, so it only hands the snapshot over */
    @Override
    public void sendModelChanged(DynamicGameModel model) {
        for (Pusher p : pushers.values()) {
            p.offer(model);
        }
    }

    private class Servant extends UnicastRemoteObject implements GameServer {
        Servant() throws RemoteException {
        }

        @Override
        public StartGameInfo join(String name, GameClientCallback callback) {
            synchronized (joinLock) {
                if (pushers.size() >= MAX_PLAYERS) {
                    throw new IllegalStateException("game full");
                }
                StartGameInfo info = listener.onReceivePlayerJoined(name);
                Pusher p = new Pusher(info.getPlayerId(), callback);
                pushers.put(info.getPlayerId(), p);
                Thread t = new Thread(p, "kombla-push-" + info.getPlayerId());
                t.setDaemon(true);
                t.start();
                System.out.println("player " + info.getPlayerId() + " (" + name + ") joined");
                return info;
            }
        }

        @Override public void moveLeft(int id)  { listener.onReceiveMoveLeft(id); }
        @Override public void moveRight(int id) { listener.onReceiveMoveRight(id); }
        @Override public void moveUp(int id)    { listener.onReceiveMoveUp(id); }
        @Override public void moveDown(int id)  { listener.onReceiveMoveDown(id); }
        @Override public void fire(int id)      { listener.onReceiveReleaseBomb(id); }
    }

    /** keeps only the NEWEST snapshot: a slow client skips frames, it never blocks the game */
    private class Pusher implements Runnable {
        final int playerId;
        final GameClientCallback callback;
        private DynamicGameModel latest;

        Pusher(int playerId, GameClientCallback callback) {
            this.playerId = playerId;
            this.callback = callback;
        }

        synchronized void offer(DynamicGameModel m) {
            latest = m;
            notifyAll();
        }

        @Override
        public void run() {
            try {
                while (true) {
                    DynamicGameModel m;
                    synchronized (this) {
                        while (latest == null) {
                            wait();
                        }
                        m = latest;
                        latest = null;
                    }
                    callback.onModelChanged(m);          // remote call: may block or fail
                }
            } catch (RemoteException e) {
                if (pushers.remove(playerId, this)) {
                    System.out.println("player " + playerId + " unreachable, removed");
                }
            } catch (InterruptedException e) {
                // stopped
            }
        }
    }
}
