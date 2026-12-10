package net.thevpc.gaming.atom.examples.kombla.main.shared.dal;

import net.thevpc.gaming.atom.examples.kombla.main.shared.model.DynamicGameModel;

import java.rmi.Remote;
import java.rmi.RemoteException;

/** Lives in the CLIENT JVM. Crosses as a stub (reference); the model it carries crosses as a copy. */
public interface GameClientCallback extends Remote {
    void onModelChanged(DynamicGameModel model) throws RemoteException;
}
