package com.example.egaliseur

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.media.audiofx.Equalizer
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var spectrum: SpectrumView
    private lateinit var status: TextView
    private lateinit var toggle: Button
    private var analyzer: AudioAnalyzer? = null
    private var last: Analysis? = null
    private var equalizer: Equalizer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val dp = resources.displayMetrics.density
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(18, 18, 24))
            setPadding((16 * dp).toInt(), (24 * dp).toInt(), (16 * dp).toInt(), (16 * dp).toInt())
        }

        root.addView(TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = 22f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        })
        status = TextView(this).apply {
            text = "Appuie sur Démarrer et place le téléphone face aux enceintes"
            setTextColor(Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(0, (8 * dp).toInt(), 0, (8 * dp).toInt())
        }
        root.addView(status)

        spectrum = SpectrumView(this)
        root.addView(spectrum, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        toggle = Button(this).apply { text = "Démarrer"; setOnClickListener { toggleListening() } }
        val reset = Button(this).apply { text = "Reset"; setOnClickListener { analyzer?.reset() } }
        val apply = Button(this).apply { text = "Appliquer"; setOnClickListener { applyToEqualizer() } }
        val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        buttons.addView(toggle, lp)
        buttons.addView(reset, LinearLayout.LayoutParams(lp))
        buttons.addView(apply, LinearLayout.LayoutParams(lp))
        root.addView(buttons)

        setContentView(root)
    }

    private fun toggleListening() {
        if (analyzer != null) { stopListening(); return }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
            return
        }
        startListening()
    }

    private fun startListening() {
        analyzer = AudioAnalyzer { a ->
            last = a
            spectrum.update(a)
            runOnUiThread {
                status.text = if (a.active)
                    "Analyse en cours… niveau ${"%.0f".format(a.inputDb)} dB"
                else "Trop silencieux : monte le volume de la musique"
            }
        }.also { it.start() }
        toggle.text = "Arrêter"
    }

    private fun stopListening() {
        analyzer?.stop()
        analyzer = null
        toggle.text = "Démarrer"
        status.text = "Analyse arrêtée — réglage conseillé affiché ci-dessous"
    }

    /**
     * Essaie d'appliquer le réglage à l'égaliseur global du téléphone (session 0).
     * Selon le modèle d'Android, ça peut être refusé : le réglage reste alors
     * une recommandation à reporter dans l'égaliseur de ton ampli / appli musique.
     */
    private fun applyToEqualizer() {
        val a = last ?: run { toast("Lance d'abord une analyse"); return }
        try {
            val eq = equalizer ?: Equalizer(0, 0).also { equalizer = it }
            val (minLvl, maxLvl) = eq.bandLevelRange.let { it[0] to it[1] }
            for (band in 0 until eq.numberOfBands) {
                val centerHz = eq.getCenterFreq(band.toShort()) / 1000f
                val gainDb = when {
                    centerHz < 250f -> a.suggestedDb[0]
                    centerHz < 4000f -> a.suggestedDb[1]
                    else -> a.suggestedDb[2]
                }
                val mB = (gainDb * 100).toInt().coerceIn(minLvl.toInt(), maxLvl.toInt())
                eq.setBandLevel(band.toShort(), mB.toShort())
            }
            eq.enabled = true
            toast("Réglage appliqué à l'égaliseur du téléphone")
        } catch (e: Exception) {
            toast("Ton téléphone n'autorise pas l'égaliseur global : reporte les valeurs à la main")
        }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED) startListening()
        else toast("L'accès au micro est nécessaire pour analyser le son")
    }

    override fun onPause() {
        super.onPause()
        stopListening()
    }

    override fun onDestroy() {
        super.onDestroy()
        equalizer?.release()
    }
}
