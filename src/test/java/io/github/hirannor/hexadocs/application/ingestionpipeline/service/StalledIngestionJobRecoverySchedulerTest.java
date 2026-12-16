package io.github.hirannor.hexadocs.application.ingestionpipeline.service;

import io.github.hirannor.hexadocs.application.ingestionpipeline.usecase.StalledIngestionJobRecovering;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class StalledIngestionJobRecoverySchedulerTest {

    @Test
    void runsTheRecoveryAndKeepsSchedulingAfterAFailure() {
        final StalledIngestionJobRecovering recovery = mock(StalledIngestionJobRecovering.class);
        doThrow(new IllegalStateException("database down")).when(recovery).recoverStalled();

        assertThatCode(new StalledIngestionJobRecoveryScheduler(recovery)::recover).doesNotThrowAnyException();

        verify(recovery).recoverStalled();
    }
}
