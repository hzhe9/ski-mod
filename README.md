# Modern Skis

Alpine skis, a snowboard and a ski pole for Minecraft, with glide physics on snow and ice.

- Glide on snow and ice; slopes carry your momentum from one to the next
- Brake by holding back while moving forward, or forward while riding fakie
- The snowboard carves along its axis; the alpine skis steer with A/D
- Ski pole: right-click to plant it and push off
- Six cosmetic styles per board, made from a wood-grain board and one or two materials
- Settings screen for camera follow, flip reward and flip penalty

## Installation

Drop the jar into `mods/`. On Fabric you also need [Fabric API](https://modrinth.com/mod/fabric-api); neither NeoForge nor Forge needs anything else.

## Versions

| Branch | Minecraft | Loaders |
|---|---|---|
| `main` | 26.2 | Fabric, NeoForge |
| `mc/1.20.1` | 1.20.1 | Fabric, Forge |

## Building

```bash
./gradlew buildAll
```

Outputs land in `<loader>/build/libs/`.

## License

[MIT](LICENSE)
