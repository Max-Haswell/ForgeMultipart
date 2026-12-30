# Multipart network protocol

This page documents the packets ForgeMultipart sends over the `ForgeMultipart` channel, so a desync can be read out of
a log or a packet capture instead of guessed. It describes the current implementation; the wire format is internal and
changes with FMP releases, it is not a stable API for other mods. Part payloads written by `TMultiPart.writeDesc` and
`TMultiPart.read` are owned by the part and only the part knows their length.

The authoritative code is [`MultipartSPH`](../src/main/java/codechicken/multipart/handler/MultipartSPH.java) (server),
[`MultipartCPH`](../src/main/java/codechicken/multipart/handler/MultipartCPH.java) (client),
[`TileMultipart`](../src/main/java/codechicken/multipart/TileMultipart.java) (`handleDescPacket`, `handlePacket`) and
[`MultiPartRegistry`](../src/main/java/codechicken/multipart/MultiPartRegistry.java) (ID map).

## Direction and packet types

| Type | Direction | Purpose | Written by | Read by |
| --- | --- | --- | --- | --- |
| 1 | server → client | Part and material ID map, sent after the CCC handshake | `MultipartSPH.handshakeRecieved`, `MicroblockSPH.handshakeRecieved` | `MultipartCPH.handlePartRegistration` |
| 1 | client → server | Placement-modifier key state (`boolean`) | `ControlKeyHandler` on the client | `MultipartSPH.handlePacket` |
| 2 | server → client | Full descriptions of a newly watched chunk | `MultipartSPH.getDescPacket` | `MultipartCPH.handleCompressedTileDesc` |
| 3 | server → client | This tick's part updates, one group per block position | `MultipartSPH.sendUpdates` | `MultipartCPH.handleCompressedTileData` |

An unknown type is an `IllegalArgumentException` on both sides. The microblock subsystem uses its own
`ForgeMicroblock` channel with the same type 1 handshake shape for the material map.

## Type 1: ID map

```
int    count
count × String  type name          (multipart channel)
                material name      (microblock channel)
```

The server assigns numeric IDs in name order at server start (`MultiPartRegistry.beforeServerStart`), and the client
rebuilds the same array from the received names. A name the client has no factory for is reported back to the player:
the connection is closed with the `multipart.missing` chat message listing every missing name, in order.

The width of a part ID inside a part payload is not stored on the wire. It is derived from the map size by
`IDWriter.setMax`: up to 255 entries is one unsigned byte, up to 65535 is an unsigned short, otherwise a signed int.
Both sides must derive it from the same count, which is why the whole map is negotiated instead of sending names
inline. Material IDs inside a microblock payload use `MicroMaterialRegistry.writeMaterialID`, which widens the same way.

## Type 2: chunk descriptions

```
int    chunkX
int    chunkZ
short  tile count
byte[] payload
```

The payload holds `tile count` entries:

```
byte   x & 0xF
int    y
byte   z & 0xF
<description>
```

and a description is the tile's `writeDesc`:

```
byte   part count
per part:
  <part ID>          width from the ID map
  <part description> part.readDesc(packet)
```

A chunk with no multipart tiles is not sent at all. The client builds or reuses the composite tile and then loads the
parts, so every part must read exactly the bytes its `writeDesc` wrote.

## Type 3: part updates

```
repeat:
  int    x            (Integer.MAX_VALUE ends the packet)
  int    y
  int    z
  repeat:
    ubyte sub-packet  (255 ends this block position)
    <payload>
```

The sub-packet byte is the index of the part in the tile for `0`–`252`, or one of the two reserved values:

| Sub-packet | Meaning | Payload |
| --- | --- | --- |
| `0`–`252` | Update the stored part at that index | `part.read(packet)` |
| `253` | Add a part | `<part ID>` + `part.writeDesc(packet)` |
| `254` | Remove the part at an index | `ubyte part index` |
| `255` | End of this block position | — |

Indices `253` and `254` cannot be part positions because a tile stores at most 250 parts. The `Integer.MAX_VALUE`
sentinel cannot be a block position for the same reason a coordinate of 2147483647 is not reachable in a world.

## Limits

| Limit | Value | Enforced by |
| --- | --- | --- |
| Parts per block space | 250 | `TileMultipart.addPart_do`, which throws `AssertionError` |
| Part count in a description | one unsigned byte | `TileMultipart.writeDesc` |
| Tiles per chunk description | unsigned short | `MultipartSPH.getDescPacket` |
| Part index on the wire | one unsigned byte | `TileMultipart.getWriteStream` |

## Failure behavior

- A part that is not stored in the tile has no index. `TileMultipart.getWriteStream` throws `IllegalArgumentException`
  instead of writing `255`, which the client would read as a terminator and then fail later with a shifted stream.
- A client that cannot find the addressed tile, or a part index the client tile does not have, throws
  `MultipartDisconnectException`. `MultipartCPH` turns it into a plain chat disconnect through `S40PacketDisconnect`;
  it never reaches the client as a crash. The exception message keeps the historical `DC: ` prefix, and a plain
  `RuntimeException` with that prefix from an older jar or another mod is handled the same way.
- Every byte written must be read. The format is self-delimiting only through the part payloads and the two
  terminators, so a part that reads fewer bytes than it wrote leaves the rest of the packet misaligned; there is no
  resynchronization.

## Why updates are cached

The server keeps one byte stream per world and block position for the current tick, and one set of chunks per player
that has already received their descriptions. A multipart tile can be removed and replaced between the write and the
send, so `TileCache` keeps the old client tile until the packet that addresses it arrives. Both caches are server
state: the per-world stream map is dropped when the world unloads (`MultipartSPH.onWorldUnload`), the per-player watch
maps when the player disconnects (`MultipartSPH.forgetPlayer`) and when the server stops
(`MultipartSPH.onServerStopped`).
