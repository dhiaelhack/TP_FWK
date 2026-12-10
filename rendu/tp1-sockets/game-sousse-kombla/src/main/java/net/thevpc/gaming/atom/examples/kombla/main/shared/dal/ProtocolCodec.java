package net.thevpc.gaming.atom.examples.kombla.main.shared.dal;

import net.thevpc.gaming.atom.examples.kombla.main.shared.model.DynamicGameModel;
import net.thevpc.gaming.atom.examples.kombla.main.shared.model.StartGameInfo;
import net.thevpc.gaming.atom.model.DefaultPlayer;
import net.thevpc.gaming.atom.model.DefaultSprite;
import net.thevpc.gaming.atom.model.ModelDimension;
import net.thevpc.gaming.atom.model.Player;
import net.thevpc.gaming.atom.model.Sprite;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Binary codec of the Kombla TCP protocol (see PROTOCOL.md).
 * Every writeXxx is placed right above its readXxx: same fields, same order.
 * The frame codes (OK / KO / CONNECT ...) are NOT written here, the DAOs write them.
 */
public final class ProtocolCodec {
    /** sanity limit: a bigger count means the stream is corrupted */
    private static final int MAX_COUNT = 100000;

    /** protocol version sent in the CONNECT frame (see PROTOCOL.md) */
    public static final int PROTOCOL_VERSION = 1;

    private ProtocolCodec() {
    }

    // ---------------------------------------------------------------- properties
    // int size, then size x (UTF key, UTF value). Values are sent with String.valueOf.
    public static void writeProperties(DataOutputStream out, Map<String, Object> props) throws IOException {
        if (props == null) {
            out.writeInt(0);
            return;
        }
        out.writeInt(props.size());
        for (Map.Entry<String, Object> e : props.entrySet()) {
            out.writeUTF(e.getKey());
            out.writeUTF(String.valueOf(e.getValue()));
        }
    }

    public static Map<String, String> readProperties(DataInputStream in) throws IOException {
        int n = readCount(in, "properties");
        Map<String, String> m = new LinkedHashMap<String, String>();
        for (int i = 0; i < n; i++) {
            String key = in.readUTF();
            String value = in.readUTF();
            m.put(key, value);
        }
        return m;
    }

    // ---------------------------------------------------------------- player
    // int id, UTF name, Properties
    public static void writePlayer(DataOutputStream out, Player p) throws IOException {
        out.writeInt(p.getId());
        out.writeUTF(p.getName());
        writeProperties(out, p.getProperties());
    }

    public static Player readPlayer(DataInputStream in) throws IOException {
        int id = in.readInt();
        String name = in.readUTF();
        Map<String, String> props = readProperties(in);
        Player p = new DefaultPlayer();
        p.setId(id);
        p.setName(name);
        for (Map.Entry<String, String> e : props.entrySet()) {
            p.setProperty(e.getKey(), e.getValue());
        }
        return p;
    }

    // ---------------------------------------------------------------- sprite
    // int id, UTF kind, double x, double y, double direction, double speed,
    // int life, int playerId, int movementStyle, int layer, double width, double height, Properties
    public static void writeSprite(DataOutputStream out, Sprite s) throws IOException {
        out.writeInt(s.getId());
        out.writeUTF(s.getKind());
        out.writeDouble(s.getLocation().getX());
        out.writeDouble(s.getLocation().getY());
        out.writeDouble(s.getDirection());
        out.writeDouble(s.getSpeed());
        out.writeInt(s.getLife());
        out.writeInt(s.getPlayerId());
        out.writeInt(s.getMovementStyle());
        out.writeInt(s.getLayer());
        out.writeDouble(s.getSize().getWidth());
        out.writeDouble(s.getSize().getHeight());
        writeProperties(out, s.getProperties());
    }

    public static Sprite readSprite(DataInputStream in) throws IOException {
        int id = in.readInt();
        String kind = in.readUTF();
        double x = in.readDouble();
        double y = in.readDouble();
        double direction = in.readDouble();
        double speed = in.readDouble();
        int life = in.readInt();
        int playerId = in.readInt();
        int movementStyle = in.readInt();
        int layer = in.readInt();
        double width = in.readDouble();
        double height = in.readDouble();
        Map<String, String> props = readProperties(in);
        Sprite s = new DefaultSprite();
        s.setId(id);
        s.setKind(kind);
        s.setLocation(x, y);
        s.setDirection(direction);
        s.setSpeed(speed);
        s.setLife(life);
        s.setPlayerId(playerId);
        s.setMovementStyle(movementStyle);
        s.setLayer(layer);
        s.setSize(new ModelDimension(width, height));
        for (Map.Entry<String, String> e : props.entrySet()) {
            s.setProperty(e.getKey(), e.getValue());
        }
        return s;
    }

    // ---------------------------------------------------------------- start info
    // int playerId, int rows, int columns, then rows*columns x int (row by row)
    public static void writeStartGameInfo(DataOutputStream out, StartGameInfo info) throws IOException {
        int[][] maze = info.getMaze();
        int rows = maze.length;
        int columns = rows == 0 ? 0 : maze[0].length;
        out.writeInt(info.getPlayerId());
        out.writeInt(rows);
        out.writeInt(columns);
        for (int[] row : maze) {
            if (row.length != columns) {
                throw new IOException("maze rows must all have " + columns + " cells");
            }
            for (int cell : row) {
                out.writeInt(cell);
            }
        }
    }

    public static StartGameInfo readStartGameInfo(DataInputStream in) throws IOException {
        int playerId = in.readInt();
        int rows = readCount(in, "maze rows");
        int columns = readCount(in, "maze columns");
        if ((long) rows * columns > MAX_COUNT) {
            throw new IOException("bad maze size " + rows + "x" + columns);
        }
        int[][] maze = new int[rows][columns];
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < columns; c++) {
                maze[r][c] = in.readInt();
            }
        }
        return new StartGameInfo(playerId, maze);
    }

    // ---------------------------------------------------------------- model (snapshot)
    // long frame, int playerCount, players..., int spriteCount, sprites...
    public static void writeModel(DataOutputStream out, DynamicGameModel m) throws IOException {
        out.writeLong(m.getFrame());
        List<Player> players = m.getPlayers();
        out.writeInt(players == null ? 0 : players.size());
        if (players != null) {
            for (Player p : players) {
                writePlayer(out, p);
            }
        }
        List<Sprite> sprites = m.getSprites();
        out.writeInt(sprites == null ? 0 : sprites.size());
        if (sprites != null) {
            for (Sprite s : sprites) {
                writeSprite(out, s);
            }
        }
    }

    public static DynamicGameModel readModel(DataInputStream in) throws IOException {
        long frame = in.readLong();
        int playerCount = readCount(in, "players");
        List<Player> players = new ArrayList<Player>(playerCount);
        for (int i = 0; i < playerCount; i++) {
            players.add(readPlayer(in));
        }
        int spriteCount = readCount(in, "sprites");
        List<Sprite> sprites = new ArrayList<Sprite>(spriteCount);
        for (int i = 0; i < spriteCount; i++) {
            sprites.add(readSprite(in));
        }
        return new DynamicGameModel(frame, sprites, players);
    }

    // ---------------------------------------------------------------- helper
    private static int readCount(DataInputStream in, String what) throws IOException {
        int n = in.readInt();
        if (n < 0 || n > MAX_COUNT) {
            throw new IOException("bad " + what + " count: " + n);
        }
        return n;
    }
}
