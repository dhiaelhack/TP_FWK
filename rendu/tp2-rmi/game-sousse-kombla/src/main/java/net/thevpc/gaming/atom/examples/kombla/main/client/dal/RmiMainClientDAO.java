package net.thevpc.gaming.atom.examples.kombla.main.client.dal;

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

/** RMI client side: no reader thread, the server calls us back. */
public class RmiMainClientDAO implements MainClientDAO {
    private MainClientDAOListener listener;
    private AppConfig cfg;
    private GameServer server;
    private int playerId = -1;
    // fields: the callback object and its stub must stay reachable (distributed GC)
    private CallbackImpl callback;
    private GameClientCallback callbackStub;

    @Override
    public void start(MainClientDAOListener listener, AppConfig properties) {
        this.listener = listener;
        this.cfg = properties;
    }

    @Override
    public StartGameInfo connect() {
        try {
            String name = cfg.getPlayerName();
            if (name == null || name.trim().isEmpty()) {
                name = "player";
            }
            Registry registry = LocateRegistry.getRegistry(cfg.getServerAddress(), cfg.getServerPort());
            server = (GameServer) registry.lookup(RmiConstants.SERVER_NAME);
            callback = new CallbackImpl();
            callbackStub = (GameClientCallback) UnicastRemoteObject.exportObject(callback, 0);
            StartGameInfo info = server.join(name, callbackStub);
            playerId = info.getPlayerId();
            return info;
        } catch (Exception e) {
            throw new RuntimeException("cannot connect to game: " + e.getMessage(), e);
        }
    }

    /** runs on an RMI pool thread; the engine moves the work with invokeLater */
    private class CallbackImpl implements GameClientCallback {
        @Override
        public void onModelChanged(DynamicGameModel model) {
            listener.onModelChanged(model);
        }
    }

    @Override public void sendMoveLeft()  { call(0); }
    @Override public void sendMoveRight() { call(1); }
    @Override public void sendMoveUp()    { call(2); }
    @Override public void sendMoveDown()  { call(3); }
    @Override public void sendFire()      { call(4); }

    private void call(int command) {
        if (server == null) {
            return;
        }
        try {
            switch (command) {
                case 0: server.moveLeft(playerId); break;
                case 1: server.moveRight(playerId); break;
                case 2: server.moveUp(playerId); break;
                case 3: server.moveDown(playerId); break;
                default: server.fire(playerId); break;
            }
        } catch (RemoteException e) {
            // outcome unknown: a RemoteException does not say whether the call ran
            System.out.println("command failed: " + e.getMessage());
        }
    }
}
