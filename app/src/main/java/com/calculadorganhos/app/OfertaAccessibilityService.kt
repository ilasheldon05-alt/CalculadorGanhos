package com.calculadorganhos.app

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import java.util.Locale

class OfertaAccessibilityService : AccessibilityService() {

    companion object {
        const val MIN_KM = 1.50
        const val MIN_HORA = 26.00
        const val MIN_MINUTO = 0.40

        @Volatile
        var ultimaLeitura: String = "Aguardando leitura automática de oferta na tela..."
    }

    private val handler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var overlayView: TextView? = null
    private var ultimaAssinatura: String = ""

    override fun onServiceConnected() {
        super.onServiceConnected()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: ""
        if (pkg == packageName) return

        val root = rootInActiveWindow ?: return
        val textos = mutableListOf<String>()
        coletarTextos(root, textos)
        root.recycle()

        if (textos.isEmpty()) return
        val textoCompleto = textos.joinToString(" | ")

        val valor = extrairValor(textoCompleto)
        val km = extrairKm(textoCompleto)
        val minutos = extrairMinutos(textoCompleto)

        if (valor != null && km != null && minutos != null && valor > 0.0 && km > 0.0 && minutos > 0.0) {
            val assinatura = "$valor|$km|$minutos"
            if (assinatura == ultimaAssinatura) return
            ultimaAssinatura = assinatura

            val porKm = valor / km
            val porMin = valor / minutos
            val porHora = porMin * 60.0

            val bateKm = porKm >= MIN_KM
            val bateHora = porHora >= MIN_HORA
            val bateMin = porMin >= MIN_MINUTO
            val boa = bateKm && bateHora && bateMin

            val status = if (boa) "BOA" else "BAIXA"
            val resumo = String.format(
                Locale.US,
                "[%s] R$ %.2f | %.1f km | %.0f min\nR$ %.2f/km • R$ %.2f/h • R$ %.2f/min",
                status, valor, km, minutos, porKm, porHora, porMin
            )

            ultimaLeitura = resumo
            mostrarOverlay(resumo, boa)
        }
    }

    private fun coletarTextos(node: AccessibilityNodeInfo?, saida: MutableList<String>) {
        if (node == null) return
        val txt = node.text?.toString()?.trim()
        if (!txt.isNullOrEmpty()) {
            saida.add(txt)
        }
        val desc = node.contentDescription?.toString()?.trim()
        if (!desc.isNullOrEmpty()) {
            saida.add(desc)
        }
        for (i in 0 until node.childCount) {
            val filho = node.getChild(i)
            coletarTextos(filho, saida)
            filho?.recycle()
        }
    }

    private fun extrairValor(texto: String): Double? {
        val regex = Regex("""R\$\s*(\d+(?:[.,]\d{1,2})?)""", RegexOption.IGNORE_CASE)
        val match = regex.find(texto) ?: return null
        return match.groupValues[1].replace(",", ".").toDoubleOrNull()
    }

    private fun extrairKm(texto: String): Double? {
        val regex = Regex("""(\d+(?:[.,]\d{1,2})?)\s*km\b""", RegexOption.IGNORE_CASE)
        val match = regex.find(texto) ?: return null
        return match.groupValues[1].replace(",", ".").toDoubleOrNull()
    }

    private fun extrairMinutos(texto: String): Double? {
        val minRegex = Regex("""(\d+(?:[.,]\d{1,2})?)\s*(?:min|mins|minutos)\b""", RegexOption.IGNORE_CASE)
        val minMatch = minRegex.find(texto)
        if (minMatch != null) {
            return minMatch.groupValues[1].replace(",", ".").toDoubleOrNull()
        }

        val horaMinRegex = Regex("""(\d+)\s*h\s*(\d+)\s*m""", RegexOption.IGNORE_CASE)
        val hmMatch = horaMinRegex.find(texto)
        if (hmMatch != null) {
            val h = hmMatch.groupValues[1].toDoubleOrNull() ?: 0.0
            val m = hmMatch.groupValues[2].toDoubleOrNull() ?: 0.0
            return (h * 60.0) + m
        }
        return null
    }

    private fun mostrarOverlay(texto: String, boa: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            return
        }
        val wm = windowManager ?: return

        handler.post {
            removerOverlay()
            val view = TextView(this).apply {
                text = texto
                textSize = 14f
                setTextColor(Color.WHITE)
                setBackgroundColor(if (boa) Color.parseColor("#1B5E20") else Color.parseColor("#7F0000"))
                setPadding(24, 18, 24, 18)
                setOnClickListener { removerOverlay() }
            }

            val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = 120
            }

            try {
                wm.addView(view, params)
                overlayView = view
                handler.postDelayed({ removerOverlay() }, 12000L)
            } catch (_: Exception) {
            }
        }
    }

    private fun removerOverlay() {
        overlayView?.let { v ->
            try {
                windowManager?.removeView(v)
            } catch (_: Exception) {
            }
        }
        overlayView = null
    }

    override fun onInterrupt() {
        removerOverlay()
    }

    override fun onDestroy() {
        removerOverlay()
        super.onDestroy()
    }
}
