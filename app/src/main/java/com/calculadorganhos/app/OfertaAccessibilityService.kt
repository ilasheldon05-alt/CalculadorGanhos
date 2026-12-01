package com.calculadorganhos.app

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale

class OfertaAccessibilityService : AccessibilityService() {

    companion object {
        const val PREFS_NAME = "calculador_ganhos_prefs"
        const val KEY_MIN_KM = "min_km"
        const val KEY_MIN_HORA = "min_hora"
        const val KEY_MIN_MINUTO = "min_minuto"

        private const val DEFAULT_MIN_KM = 1.50
        private const val DEFAULT_MIN_HORA = 26.00
        private const val DEFAULT_MIN_MINUTO = 0.40
        private const val INTERVALO_LEITURA_MS = 450L

        private val PACOTES_IGNORADOS = setOf(
            "com.android.systemui",
            "com.android.launcher",
            "com.android.launcher3",
            "com.sec.android.app.launcher",
            "com.miui.home",
            "com.whatsapp",
            "com.whatsapp.w4b",
            "com.google.android.inputmethod.latin",
            "com.samsung.android.honeyboard"
        )

        @Volatile
        var ultimaLeitura: String = "Aguardando oferta na tela (Uber / 99 / 99Food)..."

        private fun lerMinimo(context: Context, chave: String, padrao: Double): Double {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val bruto = prefs.getString(chave, null) ?: return padrao
            val normalizado = bruto.trim().replace(",", ".")
            return normalizado.toDoubleOrNull() ?: padrao
        }

        fun getMinKm(context: Context): Double {
            return lerMinimo(context, KEY_MIN_KM, DEFAULT_MIN_KM)
        }

        fun getMinHora(context: Context): Double {
            return lerMinimo(context, KEY_MIN_HORA, DEFAULT_MIN_HORA)
        }

        fun getMinMinuto(context: Context): Double {
            return lerMinimo(context, KEY_MIN_MINUTO, DEFAULT_MIN_MINUTO)
        }
    }

    private var ultimoTempoLeituraMs: Long = 0L
    private var ultimoResumoProcessado: String = ""
    private var windowManager: WindowManager? = null
    private var bolinhaView: TextView? = null
    private var cardExpandidoView: LinearLayout? = null
    private var txtCardTitulo: TextView? = null
    private var txtCardDetalhes: TextView? = null
    private var txtCardMetas: TextView? = null
    private var expandido = false
    private var ultimoTextoResumo = "Nenhuma oferta calculada ainda.\nAguardando chamada na tela..."
    private var ultimaAprovada: Boolean? = null
    private var ultimoPorKm: Double = 0.0
    private val handler = Handler(Looper.getMainLooper())

    private fun isPacoteIgnorado(pkg: String): Boolean {
        if (pkg.isBlank() || pkg == packageName) return true
        return PACOTES_IGNORADOS.any { pkg.equals(it, ignoreCase = true) }
    }

    private fun coletarTextos(node: AccessibilityNodeInfo?, destino: MutableList<String>) {
        if (node == null) return
        try {
            val texto = node.text?.toString()?.trim()
            if (!texto.isNullOrEmpty()) destino.add(texto)
            val desc = node.contentDescription?.toString()?.trim()
            if (!desc.isNullOrEmpty() && desc != texto) destino.add(desc)
            for (i in 0 until node.childCount) {
                coletarTextos(node.getChild(i), destino)
            }
        } catch (_: Exception) {
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        garantirBolinhaNaTela()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val evento = event ?: return
        val pkg = evento.packageName?.toString() ?: ""

        garantirBolinhaNaTela()

        if (isPacoteIgnorado(pkg)) return

        val agora = System.currentTimeMillis()
        if (agora - ultimoTempoLeituraMs < INTERVALO_LEITURA_MS) return

        val textos = mutableListOf<String>()

        try {
            rootInActiveWindow?.let { root ->
                val rootPkg = root.packageName?.toString() ?: ""
                if (!isPacoteIgnorado(rootPkg)) {
                    coletarTextos(root, textos)
                }
            }
        } catch (_: Exception) {
        }

        try {
            evento.source?.let { src ->
                val srcPkg = src.packageName?.toString() ?: ""
                if (!isPacoteIgnorado(srcPkg)) {
                    coletarTextos(src, textos)
                }
            }
        } catch (_: Exception) {
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                windows?.forEach { win ->
                    try {
                        val rootWin = win.root
                        val winPkg = rootWin?.packageName?.toString() ?: ""
                        if (!isPacoteIgnorado(winPkg)) {
                            rootWin?.let { coletarTextos(it, textos) }
                        }
                        
