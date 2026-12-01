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
        private const val INTERVALO_LEITURA_MS = 1000L

        @Volatile
        var ultimaLeitura: String = "Aguardando oferta na tela (Uber / 99Food)..."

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

    private fun isAppAlvo(pkg: String): Boolean {
        if (pkg.isEmpty() || pkg == packageName) return false
        val p = pkg.lowercase(Locale.ROOT)
        return p.contains("ubercab") ||
            p.contains("uber") ||
            p.contains("99") ||
            p.contains("didi")
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        garantirBolinhaNaTela()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val evento = event ?: return
        val pkg = evento.packageName?.toString() ?: ""

        // Só atua quando o app ativo for Uber ou 99/99Food
        if (!isAppAlvo(pkg)) return

        garantirBolinhaNaTela()

        val agora = System.currentTimeMillis()
        if (agora - ultimoTempoLeituraMs < INTERVALO_LEITURA_MS) return

        val textos = mutableListOf<String>()
        rootInActiveWindow?.let { coletarTextos(it, textos) }
        if (textos.isEmpty()) {
            evento.source?.let { coletarTextos(it, textos) }
        }
        if (textos.isEmpty()) return

        ultimoTempoLeituraMs = agora
        val textoTela = textos.distinct().joinToString(" | ")
        val resultado = avaliarOferta(textoTela)

        if (resultado != null) {
            ultimaLeitura = resultado.resumo
            if (resultado.resumo != ultimoResumoProcessado) {
                ultimoResumoProcessado = resultado.resumo
                ultimoTextoResumo = resultado.resumo
                ultimaAprovada = resultado.aprovada
                ultimoPorKm = resultado.porKm
                atualizarVisualBolinha()
            }
        } else if (textoTela.contains("R$", ignoreCase = true) || textoTela.contains("km", ignoreCase = true)) {
            ultimaLeitura = "[$pkg] Sem formato completo: ${textoTela.take(160)}"
        }
    }

    private fun coletarTextos(node: AccessibilityNodeInfo?, destino: MutableList<String>) {
        if (node == null) return
        val texto = node.text?.toString()?.trim()
        if (!texto.isNullOrEmpty()) destino.add(texto)
        val desc = node.contentDescription?.toString()?.trim()
        if (!desc.isNullOrEmpty() && desc != texto) destino.add(desc)
        for (i in 0 until node.childCount) {
            coletarTextos(node.getChild(i), destino)
        }
    }

    private fun parseValorBR(raw: String): Double? {
        val limpo = raw.trim()
        val normalizado = if (limpo.contains(",") && limpo.contains(".")) {
            limpo.replace(".", "").replace(",", ".")
        } else {
            limpo.replace(",", ".")
        }
        return normalizado.toDoubleOrNull()
    }

    private data class Avaliacao(
        val resumo: String,
        val aprovada: Boolean,
        val porKm: Double
    )

    private fun avaliarOferta(textoTela: String): Avaliacao? {
        val valoresEncontrados = Regex(
            """R\$\s*(\d{1,3}(?:[.,]\d{3})*(?:[.,]\d{1,2})?|\d+(?:[.,]\d{1,2})?)""",
            RegexOption.IGNORE_CASE
        ).findAll(textoTela)
            .mapNotNull { it.groupValues.getOrNull(1)?.let { v -> parseValorBR(v) } }
            .filter { it > 0.0 }
            .toList()

        val valor = valoresEncontrados.firstOrNull() ?: return null

        val kmMatch = Regex("""(\d+(?:[.,]\d{1,2})?)\s*km\b""", RegexOption.IGNORE_CASE).find(textoTela)
        val mDistMatch = Regex("""(\d+(?:[.,]\d{1,2})?)\s*m\b""", RegexOption.IGNORE_CASE).find(textoTela)
        val km = when {
            kmMatch != null -> kmMatch.groupValues[1].replace(",", ".").toDoubleOrNull()
            mDistMatch != null -> {
                val metros = mDistMatch.groupValues[1].replace(",", ".").toDoubleOrNull() ?: 0.0
                if (metros >= 20.0) metros / 1000.0 else null
            }
            else -> null
        } ?: return null

        val hmMatch = Regex("""(\d+)\s*h\s*(\d+)\s*m(?:in)?\b""", RegexOption.IGNORE_CASE).find(textoTela)
        val minMatch = Regex("""(\d+(?:[.,]\d{1,2})?)\s*(?:min|mins|minutos?)\b""", RegexOption.IGNORE_CASE).find(textoTela)
        val hOnlyMatch = Regex("""(\d+(?:[.,]\d{1,2})?)\s*h\b""", RegexOption.IGNORE_CASE).find(textoTela)
        val mTempoMatch = Regex("""\b(\d+)\s*m\b""", RegexOption.IGNORE_CASE).find(textoTela)

        val minutos = when {
            hmMatch != null -> {
                val h = hmMatch.groupValues[1].toDoubleOrNull() ?: 0.0
                val m = hmMatch.groupValues[2].toDoubleOrNull() ?: 0.0
                (h * 60.0) + m
            }
            minMatch != null -> minMatch.groupValues[1].replace(",", ".").toDoubleOrNull()
            hOnlyMatch != null -> (hOnlyMatch.groupValues[1].replace(",", ".").toDoubleOrNull() ?: 0.0) * 60.0
            mTempoMatch != null -> mTempoMatch.groupValues[1].toDoubleOrNull()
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
