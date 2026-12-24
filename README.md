# HyperStorm

HyperStorm is a custom weather simulation mod for **Minecraft 1.21.1**, **Fabric**, and **Java 21**.

The project is under active development. Its current rendering milestone uses a world-oriented volume proxy and a GLSL ray marcher for procedural supercell clouds, precipitation curtains, a rotating tornado funnel, and a separate debris-cloud field. Storm state is authoritative on the server and synchronized to clients.

## Commands

All commands require permission level 2 (operator/cheats enabled).

- `/hyperstorm storm start` — start the supercell volume at your position.
- `/hyperstorm storm stop` — stop the supercell.
- `/hyperstorm tornado start` — start the tornado volume and its orbiting block-display debris.
- `/hyperstorm tornado stop` — stop the tornado and remove its display fragments.
- `/hyperstorm status` — show active storm/tornado state and the current debris-display count.

## Current implementation

- Server-to-client storm state payloads with moving world positions and a normalized horizontal wind vector, sent at 10 Hz while active.
- Server-authoritative supercell drift with a gently curving track; tornadoes travel downwind with a small lateral sway and carry their orbiting debris along the track.
- Client-side interpolation smooths the 10 Hz server position snapshots; wind vectors are selected per player dimension so a storm in another dimension cannot steer the tornado view.
- Cloud advection and rain-curtain orientation driven by the synchronized wind direction rather than a hard-coded world axis.
- Procedural 3D cloud density with domain warping, multi-scale billows, updraft, overshoot and shelf structure.
- Ray-marched rain curtains with individually resolved, wind-slanted GPU rain streaks, plus tornado/debris density fields.
- Main-framebuffer depth sampling with inverse-projection reconstruction; volume ray marches stop at opaque terrain and entities.
- A separate ray-marched lightning volume extends branching discharges from the cloud base to ground level.
- Four animated GPU splash/ripple rings are positioned from the client world's loaded terrain heightmap around the supercell; they never generate chunks or alter blocks.
- Procedural branching in-cloud lightning filaments with brief paired blue-white flashes that illuminate the cloud volume.
- Camera-basis-aware ray reconstruction and world-space volume intersection.
- Adaptive sample budgets per volume type and temporally/pixel-jittered ray samples.
- Orbiting block-display fragments around the tornado base.
- CI validation for shader metadata, GLSL compilation, and the Fabric/Gradle build.

## Not implemented yet

This is not a finished realistic weather simulation. The current precipitation curtains now include individual GPU rain streaks, and now include animated terrain-height splash rings; persistent puddles and wet-terrain materials are still future work. Tornado debris displays are visual fragments and do not yet remove real terrain blocks or damage buildings. Physically based electrical/atmospheric coupling, physically based wind/pressure fields, EF-scale damage, storm lifecycle simulation beyond the current continuous drift, in-game visual/performance validation remain future work. The procedural shader is not photogrammetric or physically exact cloud simulation.

## Build

GitHub Actions builds with Java 21 and Gradle 8.11.1 on every push and pull request to `main`. Download the runtime JAR and its `SHA256SUMS` file from the Artifacts section of a successful workflow run. CI verifies the JAR contains the Fabric mod descriptor and the HyperStorm volume shader; the sources JAR is deliberately excluded from the installable artifact.

For a local build, use Java 21 and Gradle 8.11.1, then run:

```sh
gradle build
```

The output JAR is in `build/libs/`.
