package it.example.docscan.ui

/**
 * Quando bloccare l'app, se il blocco è attivo.
 *
 * L'app si blocca quando torna in primo piano dopo almeno [graceMs] in
 * background, così chi passa un attimo a un'altra app per copiare un numero
 * non deve sbloccarla di nuovo. Le schermate di sistema aperte dall'app
 * (scanner, selettore di file, condivisione) la mandano in background senza
 * che l'utente la lasci. Per quelle il margine è [externalGraceMs], perché
 * una scansione di più pagine può durare minuti.
 *
 * Contiene solo regole e tempi, senza Android. La richiesta di impronta o
 * PIN la fa l'Activity.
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
     * selettore della condivisione, mette l'app in pausa senza mandarla in
     * background. Se l'utente la annulla, l'attesa della schermata di sistema
     * finisce qui, e l'uscita successiva ha di nuovo il margine normale.
     */
    fun onResume() {
        if (leftAt == null) external = false
    }

    /** L'app è passata in background all'istante [now], in millisecondi monotoni. */
    fun onLeave(now: Long) {
        leftAt = now
    }

    /**
     * L'app è tornata in primo piano. Confronta il tempo passato in background
     * con il margine: quello lungo se era aperta una schermata di sistema,
     * altrimenti quello normale. Poi azzera lo stato per il giro successivo.
     *
     * @param now istante del ritorno, in millisecondi monotoni
     * @param enabled vero se il blocco è acceso nelle impostazioni
     * @return vero se l'app va bloccata
     */
    fun onReturn(now: Long, enabled: Boolean): Boolean {
        val left = leftAt
        val limit = if (external) externalGraceMs else graceMs
        leftAt = null
        external = false
        return enabled && left != null && now - left >= limit
    }
}
