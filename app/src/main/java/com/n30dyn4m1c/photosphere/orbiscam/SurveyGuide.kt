package com.n30dyn4m1c.photosphere.orbiscam

/** Human-confirmed passes, independent of the metric camera markers. */
enum class SurveyGuide(val title: String, val prompts: List<String>) {
    INDOOR("Interno", listOf(
        "Fermo 2 s. Inquadra un riferimento e spostati di lato per riprenderlo da più posizioni.",
        "Segui il perimetro guardando di sbieco verso l’interno. Mantieni in vista dettagli già ripresi.",
        "Attraversa il centro. Riprendi i lati nascosti dei mobili e collega le stanze attraverso le porte.",
        "Ripassa più in basso, inclinando verso pavimento e basi. Tieni nel quadro anche il muro.",
        "Ripassa con un’inclinazione verso l’alto. Collega soffitto, angoli e pareti.",
        "Torna al riferimento iniziale. Riprendilo dalla stessa direzione e resta fermo 2 s, poi stop."
    )),
    OUTDOOR("Esterno", listOf(
        "Fermo 2 s. Riprendi un riferimento fisso e poi spostati di lato mantenendolo visibile.",
        "Percorri la facciata di sbieco. Conserva nel quadro finestre, base e dettagli già visti.",
        "Aggira gli spigoli con un arco. Inquadra entrambe le facciate prima di cambiare lato.",
        "Ritorna su una linea sfalsata. Inclina verso l’alto mantenendo una fascia del passaggio precedente.",
        "Avvicinati a ingressi, rampe e gradini. Riprendi ogni dettaglio da più posizioni con un po’ di contesto.",
        "Ritrova il punto iniziale o l’ultimo riferimento della tratta. Fermo 2 s, poi stop."
    )),
    FREE("Libero", emptyList())
}

internal fun motionHint(rateRad: Double, exposureNs: Long): String? = when {
    rateRad > 0.60 -> "Ruota più lentamente"
    rateRad * exposureNs * 1e-9 > 0.003 -> "Rischio mosso · rallenta o aumenta la luce"
    else -> null
}
