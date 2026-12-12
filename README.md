# CarInfo (app Android)

App per gestire le auto personali: veicoli, prossime scadenze, statistiche delle spese,
archivio di documenti (PDF e immagini) con note, backup.

L'app contiene la stessa interfaccia della web app (cartella `app/src/main/assets/index.html`)
dentro una WebView, con queste funzioni Android:

- **Avvisi e sveglie:** ogni scadenza non completata invia una notifica (o suona come sveglia
  nell'app Orologio) alle 9:00, i giorni prima che hai indicato. Tornano attivi dopo il riavvio.
- **Dati e file sul telefono:** nessun account, nessun permesso di internet.
- **Widget per la schermata Home:** tieni premuto sulla Home, scegli *Widget* e cerca CarInfo.
  Ce ne sono tre: **Prossime scadenze** (elenco, si adatta all'altezza), **Prossima scadenza**
  (conto alla rovescia, verde/giallo/rosso) e **Una sola auto** (scegli l'auto quando lo aggiungi;
  per cambiarla tieni premuto sul widget e scegli *Riconfigura*). Toccandoli si apre l'app,
  direttamente sulla pagina dell'auto. Si aggiornano a ogni modifica e ogni 30 minuti circa.
- **Backup:** il file JSON (con i documenti dell'Archivio) viene salvato nella cartella Download.
- **Apertura dei documenti:** i PDF e le immagini si aprono con l'app di sistema.

## Creare l'APK senza installare nulla (GitHub Actions)

1. Crea un repository su GitHub e carica tutto il contenuto di questa cartella
   (compresa la cartella nascosta `.github`).
2. Apri la scheda **Actions**, scegli **Build APK** e premi **Run workflow**
   (parte anche da solo a ogni caricamento).
3. A fine lavoro (2-4 minuti) apri l'esecuzione e scarica **CarInfo-apk**: dentro c'è `app-debug.apk`.
4. Copia l'APK sul telefono e aprilo; consenti l'installazione da fonti sconosciute se richiesto.

Le versioni successive si installano sopra quelle vecchie, senza perdere i dati.

## Con Android Studio
Apri la cartella, attendi la sincronizzazione e scegli `Build > Build APK(s)`.
Il file è in `app/build/outputs/apk/debug/app-debug.apk`.

## Note
- `applicationId` è `com.example.autogarage`: cambialo prima di pubblicare sul Play Store.
- La firma usa la chiave inclusa `app/debug.keystore`, adatta all'uso personale.
  Per il Play Store serve una chiave tua.
- Android 10 o successivo.
