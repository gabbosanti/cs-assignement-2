# Assignment #02 – Simulazione N-Body concorrente

1. [Analisi](#1-analisi)
2. [Design e architettura](#2-design-e-architettura)
3. [Test di performance](#3-test-di-performance)
4. [Verifica con JPF](#4-verifica-con-jpf)

## 1. Analisi

### 1.1 Il problema

Si simula il moto di `N` corpi che si attraggono a vicenda, per `M` step di durata `dt`. Ogni corpo ha una massa (costante), una posizione e una velocità. Il programma è *CPU-bound*: quasi tutto il tempo è speso nel calcolo delle forze, perché ogni corpo deve considerare tutti gli altri.

### 1.2 Decomposizione

**Per task.** Si assegnerebbero a thread diversi le attività di uno step: aggiornare le velocità, aggiornare le posizioni, avanzare il tempo, visualizzare. Ognuna però ha bisogno del risultato della precedente. Il parallelismo sarebbe scarso e il numero di attività resterebbe fisso all'aumentare dei core.

**Per dati.** Si dividono i corpi, e su ognuno si eseguono le stesse operazioni. Il parallelismo cresce con il numero di corpi e si può adattare al numero di core.

Si adotta quindi la **decomposizione per dati**. I corpi si possono trattare singolarmente o a blocchi: blocchi più grandi riducono il costo di gestione e sincronizzazione. Ogni corpo richiede circa lo stesso lavoro, quindi blocchi di uguale dimensione sono bilanciati.

### 1.3 Task

Un task è un'unità di lavoro indipendente. Dalla divisione dei corpi si ricavano due task per ciascun corpo `i`, a cui se ne aggiungono due per l'intero sistema:

| Task | Quante volte per step | Legge | Scrive |
|---|---|---|---|
| `A(i)`: aggiorna la velocità | una per corpo | posizioni e masse di **tutti** i corpi, velocità di `i` | velocità di `i` |
| `B(i)`: aggiorna la posizione | una per corpo | velocità e posizione di `i` | posizione di `i` |
| `C`: avanza il tempo virtuale | una | tempo virtuale | tempo virtuale |
| `D`: visualizza lo stato (solo con GUI) | una | posizioni di tutti i corpi, tempo virtuale | – |

`A(i)` comprende tre operazioni in sequenza:

1. calcolo della forza gravitazionale totale su `i`;
2. calcolo dell'accelerazione dalla forza e dalla massa;
3. aggiornamento della velocità.

Queste operazioni formano un solo task perché non sono indipendenti: ognuna usa il risultato della precedente, che non serve a nessun altro corpo. Separarle aggiungerebbe solo coordinamento, senza aumentare il parallelismo.

L'aggiornamento della posizione è invece un task distinto: anche `B(i)` dipende da `A(i)`, ma non può seguirlo subito: deve aspettare gli A di tutti i corpi.

### 1.4 Dipendenze

**Tra task dello stesso tipo non ce ne sono.** Gli `A(i)` leggono posizioni che nessuno sta modificando, e ognuno scrive solo la propria velocità. I `B(i)` lavorano ognuno solo sul proprio corpo. Possono quindi essere eseguiti in parallelo e in qualsiasi ordine.

**Tra task di tipo diverso** le dipendenze sono le seguenti (`s` indica lo step; `i` e `j` sono due corpi qualsiasi):

| Dipendenza | Tipo | Motivo | Corpi coinvolti |
|---|---|---|---|
| `A(i)` → `B(i)` | dati | B usa la velocità calcolata da A | solo `i` |
| `A(i)` → `B(j)` | dati | B sovrascrive la posizione di `j`, che A deve ancora leggere | **tutti con tutti** |
| `B(j)` allo step `s` → `A(i)` allo step `s+1` | dati | A usa le posizioni aggiornate | **tutti con tutti** |
| tutti i `B` → `C` | temporale | il tempo avanza solo quando tutti i corpi sono aggiornati | tutti |
| `C` → `D` | dati e temporale | si mostra uno stato completo, con il suo tempo | tutti |
| `D` allo step `s` → `B(j)` allo step `s+1` | dati | B sovrascrive le posizioni che D sta leggendo | tutti |

Le dipendenze "tutti con tutti" sono quelle determinanti: **tutti** gli `A` devono finire prima che inizi un qualsiasi `B`, e **tutti** i `B` prima dello step successivo.

La dipendenza `A(i)` → `B(j)` esiste solo perché le posizioni vengono aggiornate sul posto: scrivendo le nuove posizioni in una copia separata sparirebbe. Quella tra uno step e il successivo è invece intrinseca al problema, quindi gli step non si possono sovrapporre.

**Dipendenze da risorse.** La risorsa contesa è la CPU: essendo i task CPU-bound, usare molti più thread che core non porta vantaggi.

### 1.5 Raggruppamento e ordinamento dei task

I task senza dipendenze reciproche formano un gruppo parallelo; le dipendenze tra gruppi ne fissano l'ordine:

```mermaid
flowchart LR
    A["Gruppo A<br/>A(1) … A(N)<br/>in parallelo"] -->|attesa di tutti| B["Gruppo B<br/>B(1) … B(N)<br/>in parallelo"]
    B -->|attesa di tutti| CD["C → D<br/>un solo esecutore"]
    CD -->|step successivo| A
```

### 1.6 Aspetti rilevanti per la concorrenza

- **Dove si guadagna**: nei task A, che contengono quasi tutto il lavoro.
- **Dove si rischia**: se un `B(j)` parte mentre un `A(i)` è ancora in corso, `A(i)` può leggere alcune posizioni vecchie e altre nuove. È una *race condition* che può produrre un risultato errato.
- **Sincronizzazione necessaria**: due punti di attesa collettiva per step, uno dopo gli `A` e uno dopo i `B`. Non serve mutua esclusione sui singoli corpi, perché tra due punti di attesa nessuno scrive dati usati da altri.
- **Limiti alla scalabilità**: a ogni punto di attesa tutti aspettano il più lento, e C e D restano sequenziali. Questi costi pesano di più quando i corpi sono pochi.

Il design deve quindi garantire che:

1. nessuna posizione venga modificata finché le forze di tutti i corpi non sono state calcolate;
2. nessuno step inizi prima che il precedente sia concluso;
3. il tempo virtuale avanzi una sola volta per step;
4. la simulazione termini dopo `M` step, senza deadlock (nella versione con GUI può essere fermata prima).

## 2. Design e architettura

L'architettura è composta da **componenti attivi** (i thread, che svolgono i task) che interagiscono solo tramite **componenti passivi** (i monitor e lo stato condiviso).

Le versioni sono tre:

| Versione | Componenti attivi | Coordinamento | Package (in `sisco.ass02`) |
|---|---|---|---|
| Multithreaded | thread creati dal programma | monitor `Barrier` | `n_body_monitor` |
| Task-based | thread di un pool | `invokeAll` dell'Executor | `n_body_executor` |
| Con GUI | come la multithreaded, più il thread della GUI | monitor `Barrier` e `Controller` | `n_body_monitor` |

### 2.1 Versione multithreaded: struttura

Si adotta un'architettura **master-workers**:

```mermaid
flowchart TB
    M(["Master"])
    W1(["Worker 1"])
    WK(["Worker K"])
    FC["forcesComputed<br/>monitor Barrier"]
    SC["stepCompleted<br/>monitor Barrier"]
    ST[("SimulationState<br/>corpi, dt, vt")]
    M -->|"crea, avvia, attende"| W1 & WK
    W1 & WK -->|hitAndWaitAll| FC
    W1 & WK -->|hitAndWaitAll| SC
    W1 & WK -->|"legge e scrive"| ST
    SC -->|"avanza vt"| ST
```

*Arrotondati: componenti attivi. Rettangoli e cilindro: componenti passivi.*

| Componente | Tipo | Ruolo |
|---|---|---|
| `Master` | attivo (è il thread chiamante) | crea lo stato e le barriere, divide i corpi, avvia i worker e ne attende la fine |
| `Worker` | attivo (`K` thread) | esegue i task A e B sui propri corpi, per tutti gli step |
| `Barrier` | passivo, monitor | fa attendere i worker finché non sono arrivati tutti |
| `SimulationState` | passivo, non sincronizzato | contiene i corpi, `dt` e il tempo virtuale |

**Assegnazione dei task.** Ogni worker riceve un blocco contiguo di corpi, fisso per tutta la simulazione. I blocchi differiscono al massimo di un corpo, quindi il carico è bilanciato. Di default `K` è il numero di core.

**Thread persistenti.** I worker sono creati una volta sola e riusati per tutti gli step, così il costo di creazione non si ripete.

**Stato senza lock.** `SimulationState` non è un monitor per scelta: ogni worker scrive solo i propri corpi, e le barriere impediscono che qualcuno legga una posizione mentre viene modificata. Un lock sui corpi aggiungerebbe solo attese. Il lock interno della barriera garantisce anche che, dopo il rilascio, ogni worker veda le scritture degli altri.

### 2.2 Il monitor `Barrier`

È una barriera **ciclica**, realizzata con un `ReentrantLock` e una `Condition`. Ha una sola operazione, `hitAndWaitAll()`:

- chi non è l'ultimo ad arrivare si mette in attesa;
- **l'ultimo arrivato** esegue un'eventuale azione, poi riarma la barriera e risveglia tutti.

Lo stato interno comprende il numero di arrivati (`count`) e il numero del ciclo corrente (`generation`). L'attesa è in un ciclo `while` che controlla se la propria generazione è terminata. Questo protegge dai risvegli spuri e da un worker veloce che rientra nella barriera prima che gli altri ne siano usciti.

### 2.3 Versione multithreaded: comportamento

Ogni worker ripete per `M` step:

```
A sui propri corpi            aggiorna le velocità
forcesComputed.hitAndWaitAll()
B sui propri corpi            aggiorna le posizioni
stepCompleted.hitAndWaitAll() l'ultimo arrivato esegue C (vt = vt + dt)
```

Le due barriere realizzano i due punti di attesa individuati nell'analisi:

| Requisito dell'analisi | Come è garantito |
|---|---|
| nessuna posizione cambia finché le forze non sono tutte calcolate | barriera `forcesComputed`, tra A e B |
| nessuno step inizia prima che il precedente sia concluso | barriera `stepCompleted`, dopo B |
| il tempo avanza una sola volta per step | C è l'azione di `stepCompleted`: la esegue solo l'ultimo arrivato, mentre gli altri sono fermi |
| terminazione senza deadlock | tutti i worker eseguono lo stesso numero di step, quindi passano lo stesso numero di volte dalle barriere |

### 2.4 Versione task-based

`NBodySimulationExecutor` usa l'Executor Framework. Cambia il modo in cui i task vengono assegnati ai thread:

- i task dell'analisi diventano oggetti: un `UpdateVelocityTask` per ogni `A(i)` e un `UpdatePositionTask` per ogni `B(i)`. Sono creati una volta e riusati a ogni step;
- li esegue un pool di dimensione fissa, con un thread in più rispetto al numero di core;
- a ogni step il thread principale chiama `invokeAll` prima su tutti gli A, poi su tutti i B, e infine avanza il tempo.

`invokeAll` ritorna solo quando tutti i task sono terminati, quindi svolge il ruolo della barriera e non servono altri monitor.

| | Multithreaded | Task-based |
|---|---|---|
| Unità assegnata a un thread | un blocco di corpi | un singolo corpo |
| Assegnazione | statica, decisa all'inizio | dinamica: un thread libero prende il prossimo task |
| Vantaggio | poca gestione | il carico si bilancia da solo |
| Svantaggio | tutti aspettano il worker più lento | più gestione: `2N` task per step |

### 2.5 Versione con GUI

Estende la versione multithreaded con il task D e i comandi dell'utente. Si aggiungono:

| Componente | Tipo | Ruolo |
|---|---|---|
| thread della GUI (*Event Dispatch Thread*) | attivo | disegna i corpi e riceve i comandi |
| `Controller` | passivo, monitor | riceve i comandi dalla GUI e li rende visibili ai worker |
| `stepStarted` | passivo, monitor `Barrier` | punto in cui i worker decidono insieme se iniziare lo step |

```mermaid
flowchart LR
    EDT(["Thread GUI"]) -->|"togglePause, step, stop"| CT["Controller<br/>monitor"]
    SS["stepStarted<br/>monitor Barrier"] -->|awaitNextStep| CT
    W(["Worker 1 … K"]) -->|hitAndWaitAll| SS
    W -->|hitAndWaitAll| SC["stepCompleted<br/>monitor Barrier"]
    SC -->|"copia dello stato"| V["SimulationView"]
    V -->|aggiornamento| EDT
```

**Comandi.** La GUI si attiva avviando `SimulationMain` con l'opzione `--gui`; la simulazione parte subito. Poi si può sospendere e riprendere, eseguire un solo step o fermare definitivamente. I comandi hanno effetto solo **tra uno step e l'altro**, quindi lo stato mostrato è sempre completo.

- L'ultimo worker che arriva a `stepStarted` chiama `awaitNextStep()`. Se la simulazione è in pausa aspetta lì, e con lui tutti gli altri.
- La decisione di proseguire o terminare viene presa una volta sola per step e letta da tutti. Così, se arriva uno stop, nessun worker prosegue da solo restando bloccato su una barriera.

**Visualizzazione.** D viene eseguito dopo C, sempre nell'azione di `stepCompleted`. Alla GUI si passa una **copia** dei corpi, così può ridisegnarli mentre i worker proseguono. Ogni step viene visualizzato: il worker attende che la GUI abbia ricevuto i nuovi dati, accettando un rallentamento.

**Dipendenze.** La vista conosce solo l'interfaccia `SimulationControls`, che elenca i comandi disponibili; `Controller` la implementa. Così la vista non dipende dalla versione concorrente che la usa.

**Reattività.** Il thread della GUI non esegue calcoli e non passa mai dalle barriere, quindi resta reattivo anche quando la simulazione è in pausa.

### 2.6 Modello FSP

Il modello descrive il comportamento della versione multithreaded senza GUI. È nel file [`n_body_par.lts`](n_body_par.lts); qui se ne riporta la parte principale, con `K = 2` worker e `M = 2` step.

```
BARRIER = B[0][0],
B[c:C][g:G] = (
      when (c < K-1)  arrive[w:W][g] -> B[c+1][g]
    | when (c == K-1) arrive[w:W][g] -> action -> B[0][1-g]
    | pass[w:W][1-g] -> B[c][g]
    | when (c == 0) dispose -> END
).

WORKER(I=0) = (start[I] -> STEP[0]),
STEP[s:S] = if (s < M)
    then ( compute_vel[I]
           -> fc.arrive[I][g:G] -> fc.pass[I][g]
           -> update_pos[I]
           -> sc.arrive[I][h:G] -> sc.pass[I][h]
           -> STEP[s+1] )
    else ( join[I] -> END ).

MASTER = (create_bodies -> START[0]),
START[k:0..K] = if (k < K) then (start[k] -> START[k+1]) else JOIN[0],
JOIN[k:0..K]  = if (k < K) then (join[k]  -> JOIN[k+1])  else (sim_done -> END).

||N_BODY = ( MASTER
          || forall [i:W] WORKER(i)
          || fc:BARRIER /{sim_done/fc.dispose}
          || sc:BARRIER /{advance_time/sc.action, sim_done/sc.dispose}
          ) \ {fc.action}.
```

| Nel modello | Nel programma |
|---|---|
| `compute_vel`, `update_pos` | task A e B sul blocco di corpi di un worker |
| `advance_time` | task C |
| `fc`, `sc` | barriere `forcesComputed` e `stepCompleted` |
| `arrive` | ingresso in `hitAndWaitAll()` |
| `pass` | uscita da `hitAndWaitAll()` |

I dati non sono modellati: interessa solo l'ordine delle azioni. La generazione assume solo i valori 0 e 1, sufficienti a distinguere un ciclo dal successivo.

**Proprietà di correttezza**, controllate con LTSA:

| Proprietà | Tipo | Significato | Esito |
|---|---|---|---|
| assenza di deadlock | safety | i thread non restano bloccati | verificata |
| `PHASE_ORDER` | safety | in ogni step: tutti gli A, poi tutti i B, poi un solo C | verificata |
| `VT_FINAL` | safety | il tempo avanza esattamente `M` volte prima della fine | verificata |
| `NO_PHASE_OVERLAP` | safety | nessun worker è in B mentre un altro è in A | verificata (*) |
| `TERMINATION` | liveness | la simulazione prima o poi termina | verificata |
| `STEP_PROGRESS` | liveness | a ogni A segue prima o poi il B dello stesso worker | verificata |

Gli esiti sono gli stessi con `K = 3` e `M = 3`. Come controprova, togliendo dal modello la barriera `fc`, LTSA segnala la violazione di `PHASE_ORDER` e `NO_PHASE_OVERLAP`: un worker passa a B prima che l'altro abbia eseguito A.

(*) Per questa proprietà LTSA mostra una *trace to DEADLOCK* che arriva fino a `sim_done`. Non è una violazione: è la normale fine del programma, che in questo controllo non viene riconosciuta come terminazione. Il controllo di safety sul sistema non segnala infatti alcun deadlock.

## 3. Test di performance

*Da completare.*

## 4. Verifica con JPF

*Da completare.*
