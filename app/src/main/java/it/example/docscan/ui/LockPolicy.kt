package it.example.docscan.ui

/**
 * Quando bloccare l'app, se il blocco è attivo.
 *
 * L'app si blocca quando torna in primo piano dopo almeno [graceMs], così chi passa
 * un attimo a un'altra app non deve sbloccarla di nuovo. Per le schermate aperte da
 * DocScan (scanner, selettore di file, condivisione) il margine è
 * [externalGraceMs], perché una scansione può durare minuti.
 */
class LockPolicy(
    private val graceMs: Long = 60_000,
    private val externalGraceMs: Long = 10 * 60_000,
) {
    private var leftAt: Long? = null
    private var external = false

    fun expectExternalReturn() {
        external = true
    }

    /**
     * Se l'utente annulla una schermata trasparente, come la condivisione, l'app
     * non è mai andata in background: l'attesa finisce qui.
     */
    fun onResume() {
        if (leftAt == null) external = false
    }

    fun onLeave(now: Long) {
        leftAt = now
    }

    /** Vero se l'app va bloccata. [now] in millisecondi monotoni. */
    fun onReturn(now: Long, enabled: Boolean): Boolean {
        val left = leftAt
        val limit = if (external) externalGraceMs else graceMs
        leftAt = null
        external = false
        return enabled && left != null && now - left >= limit
    }
}
