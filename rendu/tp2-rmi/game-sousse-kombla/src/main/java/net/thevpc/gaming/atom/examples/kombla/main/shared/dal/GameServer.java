package net.thevpc.gaming.atom.examples.kombla.main.shared.dal;

import net.thevpc.gaming.atom.examples.kombla.main.shared.model.StartGameInfo;

import java.rmi.Remote;
import java.rmi.RemoteException;

/** Lives in the SERVER JVM, bound in the registry. The callback is handed over inside join(). */
public interface GameServer extends Remote {
    StartGameInfo join(String name, GameClientCallback callback) throws RemoteException;

    void moveLeft(int playerId) throws RemoteException;

    void moveRight(int playerId) throws RemoteException;

    void moveUp(int playerId) throws RemoteException;

    void moveDown(int playerId) throws RemoteException;

    void fire(int playerId) throws RemoteException;
}
