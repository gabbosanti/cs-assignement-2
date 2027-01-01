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

L'aggiornamento della posizione è invece un task distinto, perché non può seguire subito `A(i)`: deve aspettare gli `A` di tutti i corpi.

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

*Da completare.*

## 3. Test di performance

*Da completare.*

## 4. Verifica con JPF

*Da completare.*
