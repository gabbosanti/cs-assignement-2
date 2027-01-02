package sisco.ass02.n_body_monitor.sync;

import sisco.ass02.view.SimulationControls;

/**
 * Monitor tra la GUI e i worker: riceve i comandi dell'utente (SimulationControls)
 * e stabilisce, a ogni inizio step, se la simulazione può proseguire.
 */
public class Controller implements SimulationControls {

    private boolean paused;
    private boolean stopped;
    private long pendingSteps;

    public Controller(){
        this.paused = false;
        this.stopped = false;
        this.pendingSteps = 0;
    }

    // Decisione dell'iterazione corrente: stop() non deve cambiarla
    // mentre alcuni worker stanno ancora uscendo dalla barriera.
    private boolean stepAllowed;

    @Override
    public synchronized void togglePause(){
        if (stopped) return;
        paused = !paused;
        pendingSteps = 0;
        notifyAll();
    }

    @Override
    public synchronized boolean getPaused(){
        return this.paused;
    }

    @Override
    public synchronized void step() {
        if (stopped) return;
        paused = true;
        pendingSteps++;
        notifyAll();
    }

    @Override
    public synchronized void stop() {
        stopped = true;
        notifyAll();
    }

    /** Chiamato solo dall'azione della barriera di inizio step. */
    public synchronized void awaitNextStep() {
        while (paused && pendingSteps == 0 && !stopped) {
            try {
                wait();
            } catch (InterruptedException ex) {
                stopped = true;
                Thread.currentThread().interrupt();
            }
        }
        stepAllowed = !stopped;
        if (stepAllowed && paused) pendingSteps--;
    }

    /** Tutti i worker leggono la stessa decisione dopo stepStarted. */
    public synchronized boolean isStepAllowed() {
        return stepAllowed;
    }
}
