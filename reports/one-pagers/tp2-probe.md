# TP2 step B: Probe experiment

Result: `99 1` then `false`.

Explanation: Box is Serializable but not Remote, so RMI sends the server a deep
copy. The server mutated its own copy (99); my local b never left my JVM (1).
Each last() call deserializes a fresh object, so == is false (and equals too,
since Box does not override it). Compare remote objects by id (playerId), never by ==.
