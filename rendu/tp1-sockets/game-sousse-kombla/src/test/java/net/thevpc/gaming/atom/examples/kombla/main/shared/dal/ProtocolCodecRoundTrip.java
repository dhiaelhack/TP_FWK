package net.thevpc.gaming.atom.examples.kombla.main.shared.dal;

import net.thevpc.gaming.atom.examples.kombla.main.shared.model.DynamicGameModel;
import net.thevpc.gaming.atom.examples.kombla.main.shared.model.StartGameInfo;
import net.thevpc.gaming.atom.model.DefaultPlayer;
import net.thevpc.gaming.atom.model.DefaultSprite;
import net.thevpc.gaming.atom.model.ModelDimension;
import net.thevpc.gaming.atom.model.MovementStyles;
import net.thevpc.gaming.atom.model.Player;
import net.thevpc.gaming.atom.model.Sprite;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Round-trip test: object -> bytes in memory -> object. No socket, no network. */
public class ProtocolCodecRoundTrip {

    public static void main(String[] args) throws Exception {
        testStartGameInfo();
        testModel();
        testCorruptedCount();
        System.out.println("ALL ROUND-TRIP TESTS PASSED");
    }

    static void testStartGameInfo() throws IOException {
        int[][] maze = new int[12][12];
        for (int r = 0; r < 12; r++) {
            for (int c = 0; c < 12; c++) {
                maze[r][c] = (r * 12 + c) % 5;
            }
        }
        ByteArrayOutputStream bs = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bs);
        ProtocolCodec.writeStartGameInfo(out, new StartGameInfo(7, maze));
        out.flush();
        StartGameInfo back = ProtocolCodec.readStartGameInfo(
                new DataInputStream(new ByteArrayInputStream(bs.toByteArray())));
        check(back.getPlayerId() == 7, "playerId");
        check(back.getMaze().length == 12 && back.getMaze()[0].length == 12, "maze size");
        for (int r = 0; r < 12; r++) {
            for (int c = 0; c < 12; c++) {
                check(back.getMaze()[r][c] == maze[r][c], "maze cell " + r + "," + c);
            }
        }
        System.out.println("start info OK (" + bs.size() + " bytes)");
    }

    static void testModel() throws IOException {
        List<Player> players = new ArrayList<Player>();
        Player p1 = new DefaultPlayer();
        p1.setId(1);
        p1.setName("boss");
        players.add(p1);
        Player p2 = new DefaultPlayer();
        p2.setId(2);
        p2.setName("ada");
        players.add(p2);

        List<Sprite> sprites = new ArrayList<Sprite>();
        Sprite person = new DefaultSprite();
        person.setId(10);
        person.setKind("Person");
        person.setLocation(3.5, 4.25);
        person.setDirection(Math.PI / 2);
        person.setSpeed(0.5);
        person.setLife(3);
        person.setPlayerId(1);
        person.setMovementStyle(MovementStyles.MOVING_SLOW);
        person.setLayer(Sprite.SPRITES_LAYER + 3);
        sprites.add(person);
        Sprite explosion = new DefaultSprite();
        explosion.setId(11);
        explosion.setKind("Explosion");
        explosion.setLocation(5.0, 6.0);
        explosion.setSize(new ModelDimension(1, 1));
        explosion.setProperty("explosionTime", 7);   // a number on the sender side
        sprites.add(explosion);

        DynamicGameModel m = new DynamicGameModel(42L, sprites, players);

        ByteArrayOutputStream bs = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bs);
        ProtocolCodec.writeModel(out, m);
        out.flush();
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(bs.toByteArray()));
        DynamicGameModel back = ProtocolCodec.readModel(in);
        check(in.available() == 0, "all bytes consumed (writer and reader have the same field order)");

        check(back.getFrame() == 42L, "frame");
        check(back.getPlayers().size() == 2, "player count");
        check("ada".equals(back.getPlayers().get(1).getName()), "player name");
        check(back.getPlayers().get(1).getId() == 2, "player id");
        check(back.getSprites().size() == 2, "sprite count");

        Sprite b = back.getSprites().get(0);
        check(b.getId() == 10, "sprite id");
        check("Person".equals(b.getKind()), "kind");
        check(b.getLocation().getX() == 3.5 && b.getLocation().getY() == 4.25, "location");
        check(b.getDirection() == Math.PI / 2, "direction");
        check(b.getSpeed() == 0.5, "speed");
        check(b.getLife() == 3, "life");
        check(b.getPlayerId() == 1, "playerId");
        check(b.getMovementStyle() == MovementStyles.MOVING_SLOW, "movementStyle");
        check(b.getLayer() == Sprite.SPRITES_LAYER + 3, "layer");

        Sprite e = back.getSprites().get(1);
        check("Explosion".equals(e.getKind()), "explosion kind");
        check(e.getSize().getWidth() == 1.0 && e.getSize().getHeight() == 1.0, "explosion size");
        check("7".equals(String.valueOf(e.getProperty("explosionTime"))), "explosionTime survives");
        System.out.println("model OK (" + bs.size() + " bytes for 2 players + 2 sprites)");
    }

    static void testCorruptedCount() throws IOException {
        ByteArrayOutputStream bs = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bs);
        out.writeLong(1L);
        out.writeInt(-5);          // a negative player count
        out.flush();
        try {
            ProtocolCodec.readModel(new DataInputStream(new ByteArrayInputStream(bs.toByteArray())));
            throw new AssertionError("a negative count must be refused");
        } catch (IOException expected) {
            System.out.println("corrupted count refused OK: " + expected.getMessage());
        }
    }

    static void check(boolean condition, String what) {
        if (!condition) {
            throw new AssertionError("FAILED: " + what);
        }
    }
}
