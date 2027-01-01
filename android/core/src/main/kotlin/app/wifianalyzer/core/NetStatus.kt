package app.wifianalyzer.core

enum class NetStatus(val title: String, val hint: String) {
    OFFLINE("Kein aktives Standardnetz", "Prüfe WLAN und Flugmodus. Ein rein lokales WLAN kann trotzdem verbunden sein."),
    CHANGING("Verbindung wird geprüft", "Android aktualisiert die Netzwerkdaten."),
    BLOCKED("Status nicht verfügbar", "Android erlaubt keinen Zugriff auf die Netzwerkdaten."),
    VPN("VPN aktiv", "Die Angaben beziehen sich auf den Tunnel. Der direkte WLAN-Test pausiert."),
    MOBILE("Mobilfunk aktiv", "Android nutzt für diese App mobile Daten. Prüfe, ob dein WLAN eine Anmeldung verlangt."),
    OTHER("Anderes Netzwerk", "Das Standardnetz ist kein WLAN. Prüfe die Verbindung in den Android-Einstellungen."),
    LOGIN("WLAN-Anmeldung erforderlich", "Öffne die Anmeldebenachrichtigung von Android und melde dich im WLAN an."),
    ONLINE("WLAN mit Internetzugang", "Android hat den Internetzugang bestätigt. Bei Verzögerungen kannst du die Antwortzeit unten messen."),
    LOCAL("Lokales WLAN", "Das Netzwerk meldet keinen Internetzugang. Lokale Geräte können erreichbar sein."),
    UNCONFIRMED("Internetzugang unbestätigt", "Android konnte den Zugang noch nicht bestätigen. Warte kurz oder vergleiche die Antwortzeiten von Router und Internet.")
}

fun classifyNetwork(vpn: Boolean, wifi: Boolean, mobile: Boolean, portal: Boolean,
                    validated: Boolean, internet: Boolean): NetStatus = when {
    vpn -> NetStatus.VPN
    !wifi -> if (mobile) NetStatus.MOBILE else NetStatus.OTHER
    portal -> NetStatus.LOGIN
    validated -> NetStatus.ONLINE
    !internet -> NetStatus.LOCAL
    else -> NetStatus.UNCONFIRMED
}
