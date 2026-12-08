# Égaliseur Intelligent (Android)

Écoute le micro, analyse le son en temps réel et propose le réglage
**Basses / Médiums / Aigus** pour un son équilibré.

## Installer
1. Ouvre ce dossier dans **Android Studio** (File > Open).
2. Laisse Gradle se synchroniser (il télécharge ce qu'il faut).
3. Branche ton téléphone (mode développeur + débogage USB activés) et clique ▶ Run.

## Utiliser
1. Mets de la musique sur tes enceintes à volume normal.
2. Place le téléphone à ta position d'écoute, micro vers les enceintes.
3. Appuie sur **Démarrer** et attends 10–20 s que les valeurs se stabilisent.
4. Reporte les valeurs (+/- dB) sur ton ampli, ta voiture ou ton appli musique,
   ou appuie sur **Appliquer** pour tenter de régler l'égaliseur du téléphone.

## Comment ça marche
- Capture 44,1 kHz, FFT de 4096 points avec fenêtre de Hann (~10 analyses/s).
- Bandes : basses 20–250 Hz, médiums 250 Hz–4 kHz, aigus 4–16 kHz.
- L'énergie est mesurée **par octave** : un son « équilibré » (bruit rose) donne
  trois bandes au même niveau. L'écart à cet équilibre donne la correction
  (80 % de l'écart, limitée à ±12 dB, lissée dans le temps).

## Réglages (dans `AudioAnalyzer.kt`)
- `SMOOTHING` : stabilité des valeurs
- `CORRECTION` : force de la correction
- `MAX_GAIN` : correction maximale
- `BANDS` : limites des bandes
