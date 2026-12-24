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

- Server-to-client storm state payloads, sent when state changes and periodically while active.
- Procedural 3D cloud density with domain warping, multi-scale billows, updraft, overshoot and shelf structure.
- Ray-marched rain curtains and tornado/debris density fields.
- Camera-basis-aware ray reconstruction and world-space volume intersection.
- Adaptive sample budgets per volume type and temporally/pixel-jittered ray samples.
- Orbiting block-display fragments around the tornado base.
- CI validation for shader metadata, GLSL compilation, and the Fabric/Gradle build.

## Not implemented yet

This is not a finished realistic weather simulation. The current precipitation curtains do not yet produce individual GPU rain streaks, ground splashes, puddles or wet-terrain materials. Tornado debris displays are visual fragments and do not yet remove real terrain blocks or damage buildings. Lightning, physically based wind/pressure fields, EF-scale damage, storm lifecycle simulation, depth-buffer clipping and in-game visual/performance validation remain future work. The procedural shader is not photogrammetric or physically exact cloud simulation.

## Build

GitHub Actions builds with Java 21 and Gradle 8.11.1 on every push and pull request to `main`. Download the JAR from the Artifacts section of a successful workflow run.

For a local build, use Java 21 and Gradle 8.11.1, then run:

```sh
gradle build
```

The output JAR is in `build/libs/`.
