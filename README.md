# Android via Web (`android_viaweb`)

**Android via Web** è un'applicazione Android moderna scritta in Kotlin e Jetpack Compose che incorpora un server web locale (Ktor CIO su porta `8080`). Consente di monitorare e controllare il dispositivo Android direttamente da qualsiasi browser connesso alla stessa rete locale (LAN).

---

## 🚀 Caratteristiche Principali

### 1. 📱 Gestione e Avvio Applicazioni
* **Elenco Testuale Scorrevole**: Visualizzazione pulita e senza icone di tutte le app installate ed eseguibili sul dispositivo.
* **Ricerca Istantanea**: Barra di ricerca per filtrare rapidamente per nome o pacchetto.
* **Pannello Dettagli (Bottom Sheet)**: Toccando un'app si aprono tutte le sue informazioni (Nome, Pacchetto, Versione, Codice Versione, Dimensione APK in MB, Target SDK).
* **Avvio Remoto**: Pulsante **Avvia** per aprire l'applicazione sul telefono.
* **Ripristino in Primo Piano**: Finestra di dialogo dopo l'avvio con pulsante **Chiudi (Torna a questa app)** per riportare subito `android_viaweb` in primo piano sul telefono (bypassando le restrizioni Background Activity Launch di Android 10-17 via `PendingIntent` e `SYSTEM_ALERT_WINDOW`).
* **Download APK**: Pulsante **Scarica** per scaricare direttamente dal browser il file `.apk` dell'applicazione selezionata.

### 2. 📷 Fotocamera e Torcia Remota
* **Scatto Foto Remoto**: Acquisizione di immagini dalla fotocamera posteriore con risoluzioni dinamiche adattate al sensore (`StreamConfigurationMap`).
* **Controllo Torcia Hardware**: Attivazione e disattivazione fisica del flash LED via `CameraManager.setTorchMode`.
* **Autorecupero Fotocamera**: In caso di disconnessione o riavvio del servizio, la fotocamera si inizializza automaticamente prima dello scatto.

### 3. 🌐 Servizi Integrati
* **Tracciamento GPS**: Posizione in tempo reale con visualizzazione su mappa interattiva (Leaflet / OpenStreetMap).
* **Stato Batteria**: Monitoraggio di percentuale, temperatura, tensione, corrente e stato di carica.
* **Ricevitore Notifiche**: Visualizzazione delle notifiche ricevute tramite `NotificationListenerService`.
* **Logcat Viewer**: Consulta degli ultimi log di sistema dal browser.
* **Gestione Timeout Schermo**: Modifica remota del tempo di spegnimento dello schermo.
* **Cambio Sfondo**: Impostazione dello sfondo del telefono dall'ultima foto scattata o tramite upload di un'immagine.

---

## 🛠️ Requisiti Tecnici e Permessi

* **Min SDK**: `28` (Android 9)
* **Target SDK / Compile SDK**: `37` (Android 17)
* **Linguaggio**: Kotlin
* **UI**: Jetpack Compose (Material 3)
* **Server Web**: Ktor CIO (`io.ktor.server.cio`)

### Permessi Principali (`AndroidManifest.xml`):
* `android.permission.INTERNET`: Necessario per il server Ktor.
* `android.permission.ACCESS_LOCAL_NETWORK`: Permesso runtime per le restrizioni della rete locale (Android 16/17 Local Network Protections).
* `android.permission.SYSTEM_ALERT_WINDOW`: Consente all'app di tornare in primo piano dall'avvio di altre app ("Visualizza sopra altre app").
* `android.permission.CAMERA`: Per l'accesso alla fotocamera.
* `android.permission.ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION`: Per la rilevazione GPS.
* `android.permission.POST_NOTIFICATIONS`: Per notifiche push locali su Android 13+.

---

## 🔧 Installazione e Utilizzo

1. Compila e installa l'app tramite Android Studio o Gradle (`./gradlew assembleDebug`).
2. Avvia l'app sul dispositivo Android e concedi i permessi richiesti (Fotocamera, Posizione, Sovrapposizione schermo).
3. Connetti il dispositivo alla rete Wi-Fi locale.
4. L'app mostrerà l'indirizzo IP e il codice QR (es. `http://192.168.1.X:8080`).
5. Apri l'indirizzo da qualsiasi browser (PC, Tablet, Smartphone) sulla stessa rete locale per accedere all'interfaccia di controllo.
