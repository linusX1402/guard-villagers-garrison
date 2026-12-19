# Guard Villagers: Garrison

A NeoForge add-on for [Guard Villagers](https://modrinth.com/mod/guard-villagers) (Minecraft 26.4).
Guards get a home, a post or a territory, and players who prove themselves to the villages earn
the rank of commander to give them orders. See `DECISIONS.md` for the design decisions.

Requires Guard Villagers 6.x and NeoForge 26.4.

## Building

Needs JDK 25.

```
./gradlew build              # jar in build/libs, runs unit tests
./gradlew runGameTestServer  # game tests (sources in src/gametest, not in the jar)
./gradlew runClient
```

Guard Villagers is fetched from Modrinth Maven and is never bundled.

## License

MIT, see `LICENSE`.
