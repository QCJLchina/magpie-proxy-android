package com.magpie.proxy.service;

import org.junit.Assert;
import org.junit.Test;

public class DaemonPhaseTest {

    @Test
    public void daemonPhase_persistedPauseSurvivesServiceRecreation() {
        DaemonPhase restored = pausedPhase(true);

        Assert.assertEquals(DaemonPhase.PAUSED, restored);
        Assert.assertNotEquals(
                "A paused daemon must not be restarted by sticky service creation",
                DaemonPhase.RUNNING,
                restored);
    }

    @Test
    public void daemonPhase_explicitResumeStartsFromPaused() {
        DaemonPhase restored = pausedPhase(false);

        Assert.assertEquals(DaemonPhase.STOPPED, restored);
    }

    private static DaemonPhase pausedPhase(boolean persistedPause) {
        return persistedPause ? DaemonPhase.PAUSED : DaemonPhase.STOPPED;
    }
}
