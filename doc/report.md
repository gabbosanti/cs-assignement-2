# Assignment #02 – Simulazione N-Body concorrente

1. [Analisi](#1-analisi)
2. [Design e architettura](#2-design-e-architettura)
3. [Test di performance](#3-test-di-performance)
4. [Verifica con JPF](#4-verifica-con-jpf)

## 1. Analisi

### 1.1 Il problema

Si simula il moto di `N` corpi che si attraggono a vicenda, per `M` step di durata `dt`. Ogni corpo ha una massa (costante), una posizione `p` e una velocità `v`. A ogni step:

- **A**: per ogni corpo si calcola la forza esercitata da tutti gli altri e si aggiorna la sua velocità;
- **B**: per ogni corpo si aggiorna la posizione usando la nuova velocità;
- **C**: si avanza il tempo virtuale, `vt = vt + dt`;
- **D**: si visualizza lo stato (solo nella versione con GUI).

Il programma è *CPU-bound*. Il costo di uno step è dominato da A, che è O(N²): ognuno degli `N` corpi considera gli altri `N-1`. B è O(N), C è O(1).

### 1.2 Decomposizione

**Per task.** Le attività distinte sono A, B, C e D, ma ognuna ha bisogno del risultato della precedente. Assegnarle a thread diversi darebbe quindi pochissimo parallelismo, e il numero di attività resterebbe fisso all'aumentare dei core.

**Per dati.** I dati sono gli `N` corpi, e in A e in B si ripete la stessa operazione su ciascuno. Conviene quindi dividere i corpi e ricavarne i task:

| Task | Legge | Scrive | Costo |
|---|---|---|---|
| `A(i)`: aggiorna la velocità del corpo `i` | `p` e massa di **tutti** i corpi, `v[i]` | `v[i]` | O(N) |
| `B(i)`: aggiorna la posizione del corpo `i` | `v[i]`, `p[i]` | `p[i]` | O(1) |
| `C`: avanza il tempo | `vt` | `vt` | O(1) |
| `D`: visualizza | `p` di tutti i corpi, `vt` | – | O(N) |

Si adotta la **decomposizione per dati**: il parallelismo disponibile cresce con `N` e si può adattare al numero di core.

`A(i)` e `B(i)` sono i task più piccoli. Si possono eseguire singolarmente o raggruppare in blocchi di corpi: blocchi più grandi riducono il costo di gestione e sincronizzazione. Tutti gli `A(i)` eseguono circa lo stesso numero di operazioni, quindi blocchi di uguale dimensione contengono circa lo stesso lavoro.

### 1.3 Dipendenze

**All'interno di una fase non ce ne sono.** Gli `A(i)` leggono posizioni che nessuno sta modificando, e ognuno scrive solo la propria velocità. I `B(i)` lavorano ognuno solo sul proprio corpo. Possono quindi essere eseguiti in parallelo e in qualsiasi ordine.

**Tra fasi diverse** le dipendenze sono le seguenti (`s` è lo step):

| Dipendenza | Tipo | Motivo | Corpi coinvolti |
|---|---|---|---|
| `A(i)` → `B(i)` | dati | B usa la velocità calcolata da A | solo `i` |
| `A(i)` → `B(j)` | dati | B sovrascrive `p[j]`, che A deve ancora leggere | **tutti con tutti** |
| `B(j)` allo step `s` → `A(i)` allo step `s+1` | dati | A usa le posizioni aggiornate da B | **tutti con tutti** |
| tutti i `B` → `C` | temporale | il tempo avanza solo a step concluso | tutti |
| `C` → `D` | dati e temporale | si mostra uno stato completo, con il suo `vt` | tutti |
| `D` allo step `s` → `B(j)` allo step `s+1` | dati | B sovrascrive le posizioni che D sta leggendo | tutti |

Le dipendenze "tutti con tutti" sono quelle determinanti: non basta che un corpo aspetti sé stesso, **tutti** i task di una fase devono finire prima che inizi la successiva.

La seconda dipendenza esiste solo perché le posizioni vengono aggiornate sul posto: scrivendo le nuove posizioni in una copia separata sparirebbe. La terza invece è intrinseca al problema, quindi gli step non possono essere sovrapposti.

**Dipendenze da risorse.** La risorsa contesa è la CPU: essendo i task CPU-bound, usare molti più thread che core non porta vantaggi.

### 1.4 Raggruppamento e ordinamento dei task

I task senza dipendenze reciproche formano un gruppo parallelo; le dipendenze tra gruppi ne fissano l'ordine:

```mermaid
flowchart LR
    A["Gruppo A<br/>A(1) … A(N)<br/>in parallelo"] -->|attesa di tutti| B["Gruppo B<br/>B(1) … B(N)<br/>in parallelo"]
    B -->|attesa di tutti| C["C, poi D<br/>un solo esecutore"]
    C -->|step successivo| A
```

### 1.5 Aspetti rilevanti per la concorrenza

- **Dove si guadagna**: nella fase A, che contiene quasi tutto il lavoro.
- **Dove si rischia**: al confine tra le fasi. Se un `B(j)` parte mentre un `A(i)` è ancora in corso, `A(i)` legge alcune posizioni vecchie e altre nuove: è una *race condition* che produce un risultato errato.
- **Sincronizzazione necessaria**: servono due punti di attesa collettiva per step, uno dopo A e uno dopo B. Non serve mutua esclusione sui singoli corpi, perché dentro una fase nessuno scrive dati usati da altri.
- **Limiti alla scalabilità**: a ogni punto di attesa tutti aspettano il più lento, e C e D restano sequenziali. Questi costi pesano di più quando `N` è piccolo.

Il design deve quindi garantire che:

1. nessuna posizione venga modificata finché tutti gli `A(i)` dello step non sono terminati;
2. nessuno step inizi prima che il precedente sia concluso;
3. `vt` avanzi una sola volta per step;
4. la simulazione termini dopo `M` step, senza deadlock (nella versione con GUI può essere fermata prima).

## 2. Design e architettura

*Da completare.*

## 3. Test di performance

*Da completare.*

## 4. Verifica con JPF

*Da completare.*
