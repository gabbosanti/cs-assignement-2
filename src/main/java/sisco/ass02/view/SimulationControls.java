package sisco.ass02.view;

/**
 * Comandi che la vista può inviare alla simulazione.
 * <p>
 * L'interfaccia è definita qui e implementata da chi gestisce la simulazione:
 * così la vista non dipende da una specifica versione concorrente.
 * I metodi sono chiamati dal thread della GUI, quindi le implementazioni
 * devono essere thread-safe.
 */
public interface SimulationControls {

    /** Sospende la simulazione, o la riprende se è in pausa. */
    void togglePause();

    /** True se la simulazione è in pausa. */
    boolean getPaused();

    /** Mette in pausa ed esegue un solo step. */
    void step();

    /** Ferma definitivamente la simulazione. */
    void stop();
}
