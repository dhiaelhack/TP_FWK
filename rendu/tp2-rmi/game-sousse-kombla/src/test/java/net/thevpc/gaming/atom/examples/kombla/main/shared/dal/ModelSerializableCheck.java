package net.thevpc.gaming.atom.examples.kombla.main.shared.dal;

import net.thevpc.gaming.atom.examples.kombla.main.shared.model.DynamicGameModel;
import net.thevpc.gaming.atom.model.DefaultPlayer;
import net.thevpc.gaming.atom.model.DefaultSprite;
import net.thevpc.gaming.atom.model.Player;
import net.thevpc.gaming.atom.model.Sprite;

import java.io.*;
import java.util.ArrayList;
import java.util.List;

/** Same thing RMI does when it copies a model: object -> bytes -> object, in memory. */
public class ModelSerializableCheck {
    public static void main(String[] args) throws Exception {
        List<Sprite> sprites = new ArrayList<Sprite>();
        Sprite s = new DefaultSprite();
        s.setId(1);
        s.setKind("Person");
        s.setLocation(2.5, 3.5);
        s.setProperty("explosionTime", 7);
        sprites.add(s);
        List<Player> players = new ArrayList<Player>();
        Player p = new DefaultPlayer();
        p.setId(1);
        p.setName("ada");
        players.add(p);
        DynamicGameModel m = new DynamicGameModel(5L, sprites, players);

        ByteArrayOutputStream bs = new ByteArrayOutputStream();
        try (ObjectOutputStream o = new ObjectOutputStream(bs)) {
            o.writeObject(m);
        }
        DynamicGameModel back;
        try (ObjectInputStream i = new ObjectInputStream(new ByteArrayInputStream(bs.toByteArray()))) {
            back = (DynamicGameModel) i.readObject();
        }
        System.out.println("serialized size = " + bs.size() + " bytes (socket codec: ~224 bytes for a similar model)");
        System.out.println("frame=" + back.getFrame() + " sprites=" + back.getSprites().size()
                + " player=" + back.getPlayers().get(0).getName()
                + " same object? " + (m == back));
        System.out.println("MODEL-SERIALIZABLE-OK");
    }
}
