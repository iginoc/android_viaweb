# Project Handoff Document: `android_viaweb`

**Data aggiornamento**: Febbraio 2025  
**Stato progetto**: Stabile / In produzione (`compileSdk = 37`, `targetSdk = 37`)

---

## 📌 Panoramica del Progetto

`android_viaweb` è un'applicazione Android che esegue un server web locale Ktor incorporato per consentire il controllo remoto del dispositivo via browser web.

---

## 🏗️ Architettura e File Chiave

* **[MainActivity.kt](file:///home/igino/AndroidStudioProjects/android_viaweb/app/src/main/java/com/igino/android_viaweb/MainActivity.kt)**:
  * Contiene la logica principale dell'Activity Compose UI.
  * Inizializza ed esegue il server Ktor incorporato (`embeddedServer(CIO, host = "0.0.0.0", port = 8080)`).
  * Gestisce il lifecycle della Fotocamera 2 (`CameraDevice`, `CameraCaptureSession`, `ImageReader`).
  * Gestisce le rotte API Ktor (`/api/apps`, `/api/launch-app`, `/api/download-apk`, `/api/bring-to-foreground`, `/api/flashlight`, `/api/take-photo`, `/api/gps`, `/api/battery`, `/api/logcat`, ecc.).
  * Genera le pagine HTML dinamiche per ciascuna sezione (`getAppsHtml()`, `getSidebarHtml()`, `createDefaultIndexHtml()`).

* **[WebServerService.kt](file:///home/igino/AndroidStudioProjects/android_viaweb/app/src/main/java/com/igino/android_viaweb/WebServerService.kt)**:
  * Foreground Service che mantiene attivo il server web anche quando l'app è in background.

* **[NotificationReceiverService.kt](file:///home/igino/AndroidStudioProjects/android_viaweb/app/src/main/java/com/igino/android_viaweb/NotificationReceiverService.kt)**:
  * `NotificationListenerService` per intercettare le notifiche di sistema e servirle tramite l'API `/api/notifications`.

* **[FavoritesManager.kt](file:///home/igino/AndroidStudioProjects/android_viaweb/app/src/main/java/com/igino/android_viaweb/FavoritesManager.kt)**:
  * Salvataggio persistente dei percorsi e delle modalità preferite tramite `SharedPreferences` / Gson.

* **[AndroidManifest.xml](file:///home/igino/AndroidStudioProjects/android_viaweb/app/src/main/AndroidManifest.xml)**:
  * Dichiarazione dei permessi di rete locale (`ACCESS_LOCAL_NETWORK`), sovrapposizione schermo (`SYSTEM_ALERT_WINDOW`), fotocamera, posizione e servizi in foreground.

---

## 💡 Ultime Modifiche e Funzionalità Implementate

1. **Permesso `ACCESS_LOCAL_NETWORK` (Android 16/17)**:
   * Aggiunta la dichiarazione e il controllo a runtime del permesso di rete locale per garantire la piena compatibilità con Android 17 (Local Network Protections).

2. **Risoluzione Fotocamera e Torcia su Android 17**:
   * Integrazione di `CameraManager.setTorchMode(cameraId, isFlashlightOn)` per l'accensione fisica affidabile del flash LED.
   * Selezione dinamica delle risoluzioni JPEG e YUV supportate tramite `StreamConfigurationMap` per evitare errori di configurazione della sessione.
   * Auto-riconfigurazione della fotocamera prima dello scatto in `takePhoto()`.

3. **Interfaccia Gestione App**:
   * Elenco scorrevole di solo testo (senza icone) con barra di ricerca integrata per le app installate.
   * Pannello informativo in basso (Bottom Sheet) con dettagli dell'app (Versione, Codice Versione, Dimensione APK, Target SDK).
   * Download diretto del file `.apk` tramite la rotta `/api/download-apk`.
   * Ripristino dell'applicazione in primo piano tramite il pulsante **"Chiudi (Torna a questa app)"** nell'interfaccia web usando `PendingIntent` con `MODE_BACKGROUND_ACTIVITY_START_ALLOWED` e il permesso `SYSTEM_ALERT_WINDOW`.

---

## 🚦 Come Compilare e Testare

```bash
# Compilazione debug
./gradlew app:assembleDebug
```

Assicurarsi che il dispositivo di test (fisico o emulatore) sia connesso alla stessa rete LAN del browser di test.
