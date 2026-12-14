# BODYBUILDING PRO — Android

App Android nativa Kotlin + Jetpack Compose, tema premium nero/oro.

## Funzioni incluse
- Home e riepilogo
- Scheda modificabile con aggiunta/rimozione esercizi
- Archivio esercizi filtrabile per gruppo muscolare
- Registrazione carico, ripetizioni e storico locale
- Timer recupero con preset 60/90/120/180 secondi
- Esportazione scheda PDF nella cartella Download

## Requisiti
- Android Studio (consigliato Ladybug o successivo)
- JDK 17
- Android SDK 35

## Compilazione APK
Aprire la cartella `BODYBUILDING_PRO` in Android Studio, attendere la sincronizzazione Gradle, poi:
**Build > Build Bundle(s) / APK(s) > Build APK(s)**.

Da terminale, dopo aver installato Android SDK e Gradle:
`gradle assembleDebug`

APK risultante:
`app/build/outputs/apk/debug/app-debug.apk`

## Note
I dati sono salvati localmente sul dispositivo. L'archivio iniziale contiene esercizi testuali con emoji illustrative; non include fotografie anatomiche o video. Le schede sono un supporto organizzativo e non sostituiscono la valutazione di un professionista.

## Compilazione cloud (consigliata per iMac 2012 con Catalina)

Il progetto include il workflow `.github/workflows/android-apk.yml`.
1. Crea un repository GitHub vuoto e carica il contenuto di questa cartella (non lo ZIP).
2. Nel repository apri **Actions** e abilita GitHub Actions se richiesto.
3. Avvia **Build BODYBUILDING PRO APK** con **Run workflow**, oppure fai un push sul branch `main`.
4. Al termine apri l'esecuzione completata e scarica l'artifact `BODYBUILDING-PRO-debug-apk`.
5. Estrai l'archivio scaricato: contiene `app-debug.apk`.

La compilazione viene eseguita sui runner cloud, quindi non richiede Android Studio né Android SDK sul Mac.
