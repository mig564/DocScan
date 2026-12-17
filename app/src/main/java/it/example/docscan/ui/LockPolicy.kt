package it.example.docscan.ui

/**
 * Quando bloccare l'app, se il blocco è attivo.
 *
 * Si blocca quando l'app torna in primo piano dopo essere rimasta in
 * background per almeno [graceMs]: chi passa un attimo a un'altra app per
 * copiare un numero non deve sbloccare di nuovo. Le schermate di sistema
 * aperte dall'app stessa (scanner, selettore di file, condivisione) portano
 * l'app in background senza che l'utente la lasci: per quelle il margine è
 * [externalGraceMs], perché una scansione di più pagine dura minuti.
 *
 * Solo regole e orari, senza Android: la richiesta di impronta o PIN la fa
 * l'Activity.
 */
class LockPolicy(
    private val graceMs: Long = 60_000,
    private val externalGraceMs: Long = 10 * 60_000,
) {
    private var leftAt: Long? = null
    private var external = false

    /** Sta per aprirsi una schermata di sistema chiesta dall'app. */
    fun expectExternalReturn() {
        external = true
    }

    /**
     * L'app è di nuovo attiva. Una schermata di sistema trasparente, come il
     * selettore della condivisione, la mette solo in pausa senza mandarla in
     * background: se l'utente la annulla, l'attesa finisce qui, e un'uscita
     * successiva non gode del margine lungo.
     */
    fun onResume() {
        if (leftAt == null) external = false
    }

    /** L'app è passata in background all'istante [now], in millisecondi monotoni. */
    fun onLeave(now: Long) {
        leftAt = now
    }

    /**
     * L'app è tornata in primo piano all'istante [now]. Vero se va bloccata.
     * Il ritorno chiude il giro: il successivo parte da zero.
     */
    fun onReturn(now: Long, enabled: Boolean): Boolean {
        val left = leftAt
        val limit = if (external) externalGraceMs else graceMs
        leftAt = null
        external = false
        return enabled && left != null && now - left >= limit
    }
}
