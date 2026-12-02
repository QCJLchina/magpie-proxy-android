package com.magpie.proxy.service;

/**
 * The lifecycle shown to the UI. PAUSED keeps the foreground service alive
 * while the Magpie child process is intentionally stopped.
 */
public enum DaemonPhase {
    STOPPED,
    STARTING,
    RUNNING,
    PAUSED
}
