# Kombla TCP protocol, version 1

All values use Java's DataOutputStream / DataInputStream (big-endian).
Write order = read order. No frame has an explicit length: the field
order is the protocol. One TCP connection per player, two independent
directions (upstream commands, downstream snapshots).

## Codes (shared/dal/ProtocolConstants)
| Name | Value | Direction |
|---|---|---|
| CONNECT | 1 | client -> server |
| LEFT, RIGHT, UP, DOWN, FIRE | 2, 3, 4, 5, 6 | client -> server |
| OK | 7 | server -> client |
| KO | 8 | server -> client |

## Frames
| Frame | Dir | Fields in order (Java type) |
|---|---|---|
| Connect | c->s | int CONNECT, int protocolVersion (=1), UTF playerName |
| Connect accepted (OK) | s->c | int OK, int playerId, int rows, int columns, then rows*columns x int tile id (row by row) |
| Connect refused (KO) | s->c | int KO, UTF reason |
| Command | c->s | one int: LEFT, RIGHT, UP, DOWN or FIRE (no reply) |
| Snapshot | s->c | int OK, long frame, int playerCount, playerCount x Player, int spriteCount, spriteCount x Sprite |

### Player
int id, UTF name, Properties

### Sprite
int id, UTF kind, double x, double y, double direction, double speed,
int life, int playerId, int movementStyle (0 STOPPED, 1 MOVING_SLOW,
2 MOVING_FAST), int layer, double width, double height, Properties

### Properties
int size, then size x (UTF key, UTF value). Values are sent as strings
(toString of the original object).

## Never sent

transient fields (scene engine, tasks), the game phase.

## Decisions
1. protocolVersion sits right after CONNECT; a server that gets another
   version answers KO "bad protocol version".
2. frame is a long (writeLong), not an int.
3. Player color is not sent: the project never sets or reads it, so the receiver keeps the default color.
4. If the AppConfig player name is null or empty the client sends "player".
5. The engine has no player limit, so the server DAO refuses the 5th
   player with KO "game full".
6. An unknown code from a client is a protocol error: the server closes
   that connection and logs one line.
7. Maze order: rows, then columns, then cells row by row.
8. Sprite width and height are sent. The client's copyFrom copies the size and a new sprite has size 0, so an Explosion would arrive with size 0. This departs from the "never send sizes" rule; Person and Bomb sizes are still overridden to 0.5 x 0.5 by the client engine.
9. Direction is in radians: the engine wraps it into 0..2*PI (the slide's "0..360" is wrong).
