package io.github.hirannor.hexadocs.application.ingestionpipeline.usecase;

/**
 * Provides the use case for recovering ingestion jobs that have stalled because an event was lost or dead-lettered.
 */
public interface StalledIngestionJobRecovering {

    /**
     * Recovers one batch of stalled jobs: unfinished jobs without any state change or recovery attempt for longer
     * than the stall threshold.
     * <ul>
     *     <li>Below the maximum number of recovery attempts, a job's current stage is re-driven by publishing that
     *     stage's existing input event again, and the attempt is counted.</li>
     *     <li>At the maximum, the job is failed with an error naming the stage and the number of attempts.</li>
     * </ul>
     * Jobs within the threshold and finished jobs are never changed.
     */
    void recoverStalled();
}
