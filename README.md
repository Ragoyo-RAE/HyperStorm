# HyperStorm

An ambitious Minecraft weather simulation project for **Fabric 1.21.1** and **Java 21**.

## Current development build

This first committed version establishes the Fabric project, server commands, a lightweight storm-particle pass, and a procedural particle tornado. It is an early playable foundation, **not yet the complete realistic weather system**.

### Commands

- `/hyperstorm storm start` — enable the storm particle simulation.
- `/hyperstorm storm stop` — disable it.
- `/hyperstorm tornado start` — create a rotating particle funnel at your current position.
- `/hyperstorm tornado stop` — remove the funnel effect.
- `/hyperstorm status` — show which systems are enabled.

Commands require permission level 2 (operator/cheats enabled).

## Build

The GitHub Actions workflow builds with Java 21 and Gradle 8.11.1 on every push. Download the `HyperStorm` artifact from the completed workflow run.

For a local build, use Gradle 8.11.1 with Java 21 and run `gradle build` from the project root. The output JAR is in `build/libs/`.

## Planned systems

The architecture will grow toward custom supercell clouds, funnel meshes and subvortices, branching lightning, precipitation rendering, wet surfaces, fog and storm lighting, wind fields, and debris physics. These systems are not implemented in this initial commit yet.
