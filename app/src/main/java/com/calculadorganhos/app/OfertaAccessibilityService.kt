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
        private const val INTERVALO_LEITURA_MS = 600L

        @Volatile
        var ultimaLeitura: String = "Aguardando oferta na tela..."

        fun getMinKm(context: Context): Double =
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_MIN_KM, null)?.replace(",", ".")?.toDoubleOrNull() ?: DEFAULT_MIN_KM

        fun getMinHora(context: Context): Double =
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_MIN_HORA, null)?.replace(",", ".")?.toDoubleOrNull() ?: DEFAULT_MIN_HORA

        fun getMinMinuto(context: Context): Double =
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_MIN_MINUTO, null)?.replace(",", ".")?.toDoubleOrNull() ?: DEFAULT_MIN_MINUTO
    }

    private var ultimoTempoLeituraMs: Long = 0L
    private var ultimoResumoProcessado: String = ""
    private var windowManager: WindowManager? = null
    private var bolinhaView: TextView? = null
    private var cardExpandidoView: LinearLayout? = null
    private var txtCardTitulo: TextView? = null
    private var txtCardDetalhes: TextView? = null
    private var expandido = false
    private var ultimoTextoResumo = "Sem leitura ainda"
    private var ultimaAprovada: Boolean? = null
    private var ultimoPorKm: Double = 0.0
    private val handler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        garantirBolinhaNaTela()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val evento = event ?: return
        val pkg = evento.packageName?.toString() ?: ""
        if (pkg == packageName) return

        garantirBolinhaNaTela()

        val agora = System.currentTimeMillis()
        if (agora - ultimoTempoLeituraMs < INTERVALO_LEITURA_MS) return

        val textos = mutableListOf<String>()

        try {
            rootInActiveWindow?.let { root ->
                if (root.packageName?.toString() != packageName) {
                    coletarTextos(root, textos)
                }
            }
        } catch (_: Exception) {
        }

        try {
            evento.source?.let { src ->
                if (src.packageName?.toString() != packageName) {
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
                        if (winPkg != packageName) {
                            rootWin?.let { coletarTextos(it, textos) }
                        }
                    } catch (_: Exception) {
                    }
                }
            }
        } catch (_: Exception) {
        }

        if (textos.isEmpty()) return

        ultimoTempoLeituraMs = agora
        val textoTela = textos.distinct().joinToString(" | ")
        val resultado = avaliarOferta(textoTela)

        if (resultado != null) {
            ultimaLeitura = "[$pkg] ${resultado.resumo}"
            if (resultado.resumo != ultimoResumoProcessado) {
                ultimoResumoProcessado = resultado.resumo
                ultimoTextoResumo = resultado.resumo
                ultimaAprovada = resultado.aprovada
                ultimoPorKm = resultado.porKm
                atualizarVisualBolinha()
            }
        } else if (
            pkg != packageName &&
            textoTela.contains("R$", ignoreCase = true) &&
            (textoTela.contains("km", ignoreCase = true) || textoTela.contains("min", ignoreCase = true))
        ) {
            ultimaLeitura = "[$pkg] Lido parcial: ${textoTela.take(180)}"
        }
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

    private data class Avaliacao(
        val resumo: String,
        val aprovada: Boolean,
        val porKm: Double
    )

    private fun avaliarOferta(textoTela: String): Avaliacao? {
        val valorMatch = Regex("""R\$\s*(\d+(?:[.,]\d{1,2})?)""", RegexOption.IGNORE_CASE).find(textoTela)
        val valor = valorMatch?.groupValues?.getOrNull(1)?.replace(",", ".")?.toDoubleOrNull() ?: return null

        val kmMatch = Regex("""(\d+(?:[.,]\d{1,2})?)\s*km""", RegexOption.IGNORE_CASE).find(textoTela)
        val mMatch = Regex("""(\d+(?:[.,]\d{1,2})?)\s*m(?:\s|$|\|)""", RegexOption.IGNORE_CASE).find(textoTela)
        val km = when {
            kmMatch != null -> kmMatch.groupValues[1].replace(",", ".").toDoubleOrNull()
            mMatch != null -> (mMatch.groupValues[1].replace(",", ".").toDoubleOrNull() ?: 0.0) / 1000.0
            else -> null
        } ?: return null

        val hmMatch = Regex("""(\d+)\s*h\s*(\d+)\s*m(?:in)?""", RegexOption.IGNORE_CASE).find(textoTela)
        val minMatch = Regex("""(\d+(?:[.,]\d{1,2})?)\s*(?:min|mins|minutos?)""", RegexOption.IGNORE_CASE).find(textoTela)
        val minutos = when {
            hmMatch != null -> {
                val h = hmMatch.groupValues[1].toDoubleOrNull() ?: 0.0
                val m = hmMatch.groupValues[2].toDoubleOrNull() ?: 0.0
                (h * 60.0) + m
            }
            minMatch != null -> minMatch.groupValues[1].replace(",", ".").toDoubleOrNull()
            else -> null
        } ?: return null

        if (valor <= 0.0 || km <= 0.0 || minutos <= 0.0) return null

        val ctx: Context = this@OfertaAccessibilityService
        val minKm = getMinKm(ctx)
        val minHora = getMinHora(ctx)
        val minMinuto = getMinMinuto(ctx)

        val porKm = valor / km
        val porMin = valor / minutos
        val porHora = porMin * 60.0

        val aprovada = porKm >= minKm && porHora >= minHora && porMin >= minMinuto
        val status = if (aprovada) "OFERTA BOA" else "ABAIXO DO MINIMO"

        val resumo = String.format(
            Locale.US,
            "[%s] R$ %.2f | %.1f km | %.0f min\nR$ %.2f/km · R$ %.2f/h · R$ %.2f/min",
            status, valor, km, minutos, porKm, porHora, porMin
        )
        return Avaliacao(resumo, aprovada, porKm)
    }

    private fun criarFundoBolinha(corHex: Int): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(corHex)
            setStroke(4, Color.WHITE)
        }
    }

    private fun garantirBolinhaNaTela() {
        val ctx: Context = this@OfertaAccessibilityService
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(ctx)) return

        handler.post {
            try {
                if (windowManager == null) {
                    windowManager = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
                }
                if (bolinhaView == null) {
                    val tamanho = 136
                    val bolinha = TextView(ctx).apply {
                        text = "CG"
                        textSize = 14f
                        setTextColor(Color.WHITE)
                        setTypeface(typeface, Typeface.BOLD)
                        gravity = Gravity.CENTER
                        background = criarFundoBolinha(Color.parseColor("#E6263238"))
                    }

                    val tipoJanela = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    } else {
                        @Suppress("DEPRECATION")
                        WindowManager.LayoutParams.TYPE_PHONE
                    }

                    val params = WindowManager.LayoutParams(
                        tamanho,
                        tamanho,
                        tipoJanela,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                        PixelFormat.TRANSLUCENT
                    ).apply {
                        gravity = Gravity.TOP or Gravity.START
                        x = 24
                        y = 260
                    }

                    var initialX = 0
                    var initialY = 0
                    var touchX = 0f
                    var touchY = 0f
                    var moveu = false

                    bolinha.setOnTouchListener { _, event ->
                        when (event.action) {
                            MotionEvent.ACTION_DOWN -> {
                                initialX = params.x
                                initialY = params.y
                                touchX = event.rawX
                                touchY = event.rawY
                                moveu = false
                                true
                            }
                            MotionEvent.ACTION_MOVE -> {
                                val dx = (event.rawX - touchX).toInt()
                                val dy = (event.rawY - touchY).toInt()
                                if (Math.abs(dx) > 10 || Math.abs(dy) > 10) {
                                    moveu = true
                                }
                                params.x = Math.max(0, initialX + dx)
                                params.y = Math.max(0, initialY + dy)
                                windowManager?.updateViewLayout(bolinha, params)
                                true
                            }
                            MotionEvent.ACTION_UP -> {
                                if (!moveu) {
                                    alternarCardExpandido()
                                }
                                true
                            }
                            else -> false
                        }
                    }

                    windowManager?.addView(bolinha, params)
                    bolinhaView = bolinha
                }
                atualizarVisualBolinha()
            } catch (_: Exception) {
            }
        }
    }

    private fun atualizarVisualBolinha() {
        handler.post {
            try {
                val cor = when (ultimaAprovada) {
                    true -> Color.parseColor("#E61B5E20")
                    false -> Color.parseColor("#E6B71C1C")
                    null -> Color.parseColor("#E6263238")
                }
                bolinhaView?.background = criarFundoBolinha(cor)
                bolinhaView?.text = if (ultimaAprovada == null) {
                    "CG"
                } else {
                    String.format(Locale.US, "%.2f", ultimoPorKm)
                }

                if (expandido) {
                    mostrarCardExpandido()
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun alternarCardExpandido() {
        if (expandido) {
            removerCardExpandido()
        } else {
            mostrarCardExpandido()
        }
    }

    private fun mostrarCardExpandido() {
        val ctx: Context = this@OfertaAccessibilityService
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(ctx)) return

        try {
            if (windowManager == null) {
                windowManager = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            }
            if (cardExpandidoView == null) {
                val container = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(32, 24, 32, 24)
                }
                val titulo = TextView(ctx).apply {
                    textSize = 17f
                    setTextColor(Color.WHITE)
                    setTypeface(typeface, Typeface.BOLD)
                }
                val detalhes = TextView(ctx).apply {
                    textSize = 14f
                    setTextColor(Color.WHITE)
                }
                container.addView(titulo)
                container.addView(detalhes)

                val tipoJanela = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION")
                    WindowManager.LayoutParams.TYPE_PHONE
                }

                val params = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    tipoJanela,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                    y = 420
                }

                container.setOnClickListener { removerCardExpandido() }
                windowManager?.addView(container, params)
                cardExpandidoView = container
                txtCardTitulo = titulo
                txtCardDetalhes = detalhes
            }

            val linhas = ultimoTextoResumo.split("\n")
            cardExpandidoView?.setBackgroundColor(
                when (ultimaAprovada) {
                    true -> Color.parseColor("#E61B5E20")
                    false -> Color.parseColor("#E6B71C1C")
                    null -> Color.parseColor("#E6263238")
                }
            )
            txtCardTitulo?.text = linhas.getOrElse(0) { "Calculador de Ganhos" }
            txtCardDetalhes?.text = linhas.getOrElse(1) { ultimoTextoResumo }
            expandido = true
        } catch (_: Exception) {
        }
    }

    private fun removerCardExpandido() {
        try {
            cardExpandidoView?.let { windowManager?.removeView(it) }
        } catch (_: Exception) {
        } finally {
            cardExpandidoView = null
            txtCardTitulo = null
            txtCardDetalhes = null
            expandido = false
        }
    }

    private fun removerTudo() {
        removerCardExpandido()
        try {
            bolinhaView?.let { windowManager?.removeView(it) }
        } catch (_: Exception) {
        } finally {
            bolinhaView = null
        }
    }

    override fun onDestroy() {
        removerTudo()
        super.onDestroy()
    }

    override fun onInterrupt() {
        removerTudo()
    }
}
