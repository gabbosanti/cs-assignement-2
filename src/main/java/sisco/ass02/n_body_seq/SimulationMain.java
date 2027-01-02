package sisco.ass02.n_body_seq;

import sisco.ass02.n_body_seq.controller.NBodySimulationSequential;

/**
 * Entry point della versione sequenziale senza GUI:
 * è il riferimento per le versioni concorrenti.
 */
public class SimulationMain {

    public static void main(String[] args) {
        int nBodies = 5000;
        int nSteps = 100;

        NBodySimulationSequential sim = new NBodySimulationSequential();
        sim.initRandom(nBodies);

        log("Avvio simulazione: " + sim.getNumBodies() + " corpi, " + nSteps + " step...");

        long startTime = System.currentTimeMillis();
        sim.execute(nSteps);
        long endTime = System.currentTimeMillis();

        log("Simulazione completata in " + (endTime - startTime) + " ms.");
    }

    private static void log(String msg) {
        System.out.println("[" + System.currentTimeMillis() + "] " + msg);
    }
}
