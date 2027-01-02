package sisco.ass02.n_body_monitor;

import java.util.ArrayList;
import java.util.List;

import sisco.ass02.view.SimulationView;
import sisco.ass02.n_body_monitor.sync.Controller;

/**
 * Entry point della versione concorrente a thread, con o senza GUI.
 *
 * Uso: SimulationMain [--gui] [N] [M] [K] [seed]
 *   --gui  mostra la simulazione e permette di controllarla (default: senza GUI)
 *   N      numero di corpi            (default 5000, come il sequenziale)
 *   M      numero di step             (default 100, oppure 50000 con --gui)
 *   K      numero di worker           (default: core disponibili)
 *   seed   seme per i corpi iniziali  (default 42)
 */
public class SimulationMain {

    public static void main(String[] args) throws InterruptedException {
        List<String> params = new ArrayList<>(List.of(args));
        boolean gui = params.remove("--gui");

        int nBodies = params.size() > 0 ? Integer.parseInt(params.get(0)) : 5000;
        long nSteps = params.size() > 1 ? Long.parseLong(params.get(1)) : (gui ? 50000 : 100);
        int nWorkers = params.size() > 2 ? Integer.parseInt(params.get(2))
                : Runtime.getRuntime().availableProcessors();
        long seed = params.size() > 3 ? Long.parseLong(params.get(3)) : 42;

        // Senza GUI vista e controller sono null: il Master non crea la barriera di inizio step.
        Controller controller = gui ? new Controller() : null;
        SimulationView view = gui ? new SimulationView(620, 620, controller) : null;
        Master master = new Master(nBodies, nSteps, nWorkers, seed, view, controller);

        log("Avvio simulazione: " + nBodies + " corpi, " + nSteps + " step, "
                + master.getNumWorkers() + " worker...");

        SimulationState state = master.execute();

        log("Simulazione completata in " + master.getElapsedMillis() + " ms "
                + "(vt finale = " + state.getVirtualTime() + ").");
    }

    private static void log(String msg) {
        System.out.println("[" + System.currentTimeMillis() + "] " + msg);
    }
}
