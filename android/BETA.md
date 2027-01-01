# WLAN-Analyzer 0.4.0 Beta

Die Testreihe verwendet app.wifianalyzer.beta (Versionscode 4). Die Versionen 0.1 und 0.3 bleiben separat installiert. Das CI-Artefakt trägt eine temporäre Debug-Signatur. Für NexaStore muss die APK vor der Verteilung mit demselben privaten Beta-Schlüssel wie bei der Erstinstallation signiert werden. Schlüssel und Passwort gehören nicht ins Repository.

## Gerätetest

1. Im WLAN einen Scan starten und Analyse öffnen. Im Demo-Modus bleibt der Verbindungstest ausgeblendet.
2. Router testen. Der Test misst die TCP-Antwortzeit des IPv4-Gateways auf Port 443. Bei blockierten Paketen ist keine Zeit messbar.
3. Optional Internet einschalten und beide Ziele testen. Das zweite Ziel ist Cloudflare (1.1.1.1). Es werden keine WLAN-Daten übermittelt.
4. Bei aktivem VPN, Mobilfunk als Standardnetz oder Netzwechsel die Statusmeldung prüfen. Ein Fehlschlag beweist keinen Internetausfall.

## Build

Im Ordner android mit JDK 17 und Android SDK 35 den Befehl `./gradlew :core:test :app:assembleRelease` ausführen.
