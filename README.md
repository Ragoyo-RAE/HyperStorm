# HyperStorm

HyperStorm is a custom weather simulation mod for **Minecraft 1.21.1**, **Fabric**, and **Java 21**. This project is under active development; this milestone is a gameplay simulation, not a physically exact atmospheric solver.

## Commands

All commands require permission level 2 (operator/cheats enabled).

- `/hyperstorm storm start` — start the moving supercell at your position.
- `/hyperstorm storm stop` — stop the supercell.
- `/hyperstorm tornado start` — start a tornado using the selected EF intensity.
- `/hyperstorm tornado intensity <0-5>` — set EF0 through EF5.
- `/hyperstorm tornado stop` — stop the tornado and remove its display fragments.
- `/hyperstorm status` — show state, EF category, estimated wind, pressure deficit, debris and damaged-block count.

## Implemented systems

- Server-authoritative, randomized storm and tornado tracks, synchronized to clients at 10 Hz.
- A staged supercell lifecycle progresses through forming, organising, mature, weakening and dissipating phases. Its organisation envelope drives a mesocyclone-rotation signal and a bounded tornado-development-potential value, synchronized to clients with the storm snapshot. The lifecycle ends cleanly and clears an active tornado/debris field when the storm dissipates.
- Tornadoes can recurve and wander independently; when a supercell is active in the same world, the tornado generally follows its broad direction while taking randomized deviations. EF intensity affects forward drift and turning response.
- Tornado drift, lateral sway and debris orbit rate respond to selected EF intensity.
- EF0–EF5 presets provide representative wind estimates and pressure-deficit values. These are gameplay parameters, not live meteorological measurements.
- Pressure deficit feeds the rendered funnel profile and convective cloud forcing.
- Tornado damage includes both an immediate wind-removal pass and a stateful structural-integrity simulation. Structural members accumulate repeated wind stress based on EF intensity, material resistance, height exposure and nearby support. Weakly supported members lose integrity faster; when a member fails, adjacent roof and wall members receive transferred load, allowing local progressive collapse instead of a single random block-removal event.
- Matching block-display fragments spawn from the exact states removed by the damage pass. Fragments are thrown outward and tangentially, then respond to vortex inflow, circulation, storm advection, gravity and core updraft. Their simulated motion includes approximate solid-block impacts, damped rebounds, terrain contact, angular spin, speed limits, chunk-boundary cleanup and a bounded lifetime. The debris population is capped.
- Procedural 3D cloud density with domain warping, multi-scale billows, updraft, overshoot and shelf structure.
- Supercell visual organisation responds to the lifecycle's mesocyclone signal: the cloud field rotates around its storm-relative core, while a separate volumetric layer renders curved low-level inflow bands, a lowered rotating wall-cloud ring and an organised updraft tower. The effect strengthens and weakens with the simulated storm lifecycle rather than running at a fixed intensity.
- Ray-marched rain curtains with individual wind-slanted GPU rain streaks, depth clipping, branching cloud-to-ground lightning and animated terrain-height splash/ripple rings.
- Spatially tracked ground wetness accumulates in terrain cells beneath the moving storm and gradually evaporates after rainfall stops. Terrain-following surface patches render reflective water films, irregular shallow puddles and animated ripple highlights without placing blocks or forcing chunk generation.
- A custom storm soundscape with original synthesized OGG assets: looping wind, heavy rain and tornado roar beds; rolling distant thunder; and close thunder cracks. Playback levels and cadence respond to storm organisation, wind strength, EF intensity and player proximity. Sounds use the WEATHER category.
- The placeable warning siren has its own synthesized rising/falling emergency-wail recording rather than reusing a vanilla beacon sound. It activates when the server detects a nearby tornado or sufficient tornado-development potential.
- CI validates shader metadata, GLSL compilation, Gradle build, generated OGG assets and runtime JAR packaging.

## Known limitations

The wind and pressure values are representative EF presets, not outputs from a physically coupled atmospheric solver. Structural collapse is a bounded, local integrity-and-support approximation rather than a full engineering solver; it does not yet preserve a detailed damage-path record or model whole-building load paths. Debris displays are visual fragments spawned from the exact block states removed, but they do not replace the original block drops or simulate full rigid-body collisions. Wetness and puddle appearance are client-rendered approximations tracked for the current client session, not stored water blocks or server-persisted terrain state; surfaces do not alter friction or interact with entities. The lifecycle is a gameplay state machine, not a thermodynamic or radar-data atmospheric solver; automatic tornado genesis is not yet enabled. In-game visual validation and performance profiling remain future work. The procedural shader is not photogrammetric or physically exact cloud simulation. Audio is procedural synthesis rather than field-recorded storm audio; the client mixer uses proximity-based volume control and retriggers short ambience beds rather than a continuously moving 3D emitter.

## Build

GitHub Actions builds with Java 21 and Gradle 8.11.1 on pushes and pull requests to `main`. The build requires Python 3 and ffmpeg to generate the OGG audio resources before packaging. Download the runtime JAR and its `SHA256SUMS` file from the Artifacts section of a successful workflow run. CI verifies that all six audio assets are included in the JAR.

For a local build, use Java 21, Gradle 8.11.1, Python 3 and ffmpeg, then run:

```sh
gradle build
```

The output JAR is in `build/libs/`.
