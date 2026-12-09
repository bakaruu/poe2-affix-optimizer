package dev.bakaru.affixoptimizer.jobs;

import dev.bakaru.affixoptimizer.optimizer.OptimizeResult;

import java.time.Instant;

/** A background optimisation, as {@code GET /api/jobs/{id}} shows it. */
public record Job(String id, Status status, Instant created, Instant finished, OptimizeResult result, String error) {

    public enum Status {
        QUEUED, RUNNING, DONE, FAILED
    }

    Job running() {
        return new Job(id, Status.RUNNING, created, null, null, null);
    }

    Job done(OptimizeResult result) {
        return new Job(id, Status.DONE, created, Instant.now(), result, null);
    }

    Job failed(String error) {
        return new Job(id, Status.FAILED, created, Instant.now(), null, error);
    }
}
