package dev.ragoyo.hyperstorm;

/**
 * Bounded gameplay lifecycle for a supercell. Timings are simulation ticks,
 * not a meteorological forecast. The phase envelope drives storm organisation,
 * mesocyclone rotation and a tornado-development potential signal.
 */
public final class StormLifecycle {
    public enum Phase { FORMING, ORGANISING, MATURE, WEAKENING, DISSIPATING }

    private Phase phase = Phase.FORMING;
    private long phaseStarted;
    private long elapsed;
    private float organisation;
    private float mesocycloneRotation;
    private float tornadoPotential;
    private boolean finished;

    public void start(long tick) {
        phase = Phase.FORMING;
        phaseStarted = tick;
        elapsed = 0L;
        organisation = 0.08f;
        mesocycloneRotation = 0.04f;
        tornadoPotential = 0.0f;
        finished = false;
    }

    /** Returns true only on the tick the lifecycle reaches its end. */
    public boolean tick(long worldTick, boolean tornadoActive) {
        if (finished) return false;
        elapsed = Math.max(0L, worldTick - phaseStarted);
        long duration = switch (phase) {
            case FORMING -> 1800L;
            case ORGANISING -> 3000L;
            case MATURE -> 4200L;
            case WEAKENING -> 2400L;
            case DISSIPATING -> 1200L;
        };
        float progress = Math.min(1.0f, (float) elapsed / (float) duration);
        switch (phase) {
            case FORMING -> {
                organisation = 0.08f + 0.48f * smooth(progress);
                mesocycloneRotation = 0.04f + 0.34f * smooth(progress);
            }
            case ORGANISING -> {
                organisation = 0.56f + 0.34f * smooth(progress);
                mesocycloneRotation = 0.38f + 0.48f * smooth(progress);
            }
            case MATURE -> {
                organisation = 0.90f + 0.10f * (float)Math.sin(progress * Math.PI);
                mesocycloneRotation = 0.86f + 0.14f * (float)Math.sin(progress * Math.PI * 2.0);
            }
            case WEAKENING -> {
                organisation = 0.90f * (1.0f - smooth(progress));
                mesocycloneRotation = 0.86f * (1.0f - smooth(progress));
            }
            case DISSIPATING -> {
                organisation = 0.12f * (1.0f - smooth(progress));
                mesocycloneRotation = 0.10f * (1.0f - smooth(progress));
            }
        }
        float genesisWindow = phase == Phase.MATURE ? 1.0f : phase == Phase.ORGANISING ? 0.42f : 0.0f;
        tornadoPotential = clamp(genesisWindow * organisation * (0.55f + 0.45f * mesocycloneRotation)
            + (tornadoActive ? 0.12f : 0.0f));
        if (elapsed >= duration) {
            phaseStarted = worldTick;
            elapsed = 0L;
            phase = switch (phase) {
                case FORMING -> Phase.ORGANISING;
                case ORGANISING -> Phase.MATURE;
                case MATURE -> Phase.WEAKENING;
                case WEAKENING -> Phase.DISSIPATING;
                case DISSIPATING -> Phase.DISSIPATING;
            };
            if (phase == Phase.DISSIPATING && elapsed == 0L && progress >= 1.0f) {
                // The dissipating phase is allowed its full duration on the next stage.
            }
            if (phase == Phase.DISSIPATING && duration == 1200L) {
                finished = true;
                organisation = 0.0f;
                mesocycloneRotation = 0.0f;
                tornadoPotential = 0.0f;
                return true;
            }
        }
        return false;
    }

    private static float smooth(float value) { return value * value * (3.0f - 2.0f * value); }
    private static float clamp(float value) { return Math.max(0.0f, Math.min(1.0f, value)); }
    public Phase phase() { return phase; }
    public float progress() {
        long duration = switch (phase) {
            case FORMING -> 1800L; case ORGANISING -> 3000L; case MATURE -> 4200L;
            case WEAKENING -> 2400L; case DISSIPATING -> 1200L;
        };
        return clamp((float) elapsed / (float) duration);
    }
    public float organisation() { return organisation; }
    public float mesocycloneRotation() { return mesocycloneRotation; }
    public float tornadoPotential() { return tornadoPotential; }
}
