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
        private const val INTERVALO_LEITURA_MS = 600L

        private val PACOTES_PERMITIDOS = setOf(
            "com.ubercab.driver",
            "com.sdu.didi.psnger",
            "com.didi.global.passtravel",
            "com.xiaojukeji.didi.global.customer",
            "com.didi.driver.brazil",
            "com.didi.driver",
            "br.com.99app",
            "com.99taxi.driver"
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

    private fun isPacoteAlvo(pkg: String): Boolean {
        if (pkg.isBlank() || pkg == packageName) return false
        if (pkg.equals("com.whatsapp", ignoreCase = true)) return false
        if (pkg.equals("com.android.systemui", ignoreCase = true)) return false
        if (PACOTES_PERMITIDOS.any { pkg.equals(it, ignoreCase = true) }) return true
        return pkg.contains("uber", ignoreCase = true) ||
            pkg.contains("99", ignoreCase = true) ||
            pkg.contains("99food", ignoreCase = true) ||
            pkg.contains("food", ignoreCase = true) ||
            pkg.contains("didi", ignoreCase = true)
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
        if (pkg == packageName) return

        garantirBolinhaNaTela()

        if (!isPacoteAlvo(pkg)) return

        val agora = System.currentTimeMillis()
        if (agora - ultimoTempoLeituraMs < INTERVALO_LEITURA_MS) return

        val textos = mutableListOf<String>()

        try {
            rootInActiveWindow?.let { root ->
                if (isPacoteAlvo(root.packageName?.toString() ?: "")) {
                    coletarTextos(root, textos)
                }
            }
        } catch (_: Exception) {
        }

        try {
            evento.source?.let { src ->
                if (isPacoteAlvo(src.packageName?.toString() ?: "")) {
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
                        if (isPacoteAlvo(winPkg)) {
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
            ultimaLeitura = "[$pkg]${resultado.resumo}"
            if (resultado.resumo != ultimoResumoProcessado) {
                ultimoResumoProcessado = resultado.resumo
                ultimoTextoResumo = resultado.resumo
                ultimaAprovada = resultado.aprovada
                ultimoPorKm = resultado.porKm
                atualizarVisualBolinha()
            }
        } else if (
            textoTela.contains("R$", ignoreCase = true) &&
            (textoTela.contains("km", ignoreCase = true) || textoTela.contains("min", ignoreCase = true))
        ) {
            ultimaLeitura = "[$pkg] Lido parcial:${textoTela.take(180)}"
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
        val mMatch = Regex("""(\d+(?:[.,]\d{1,2})?)\s*m(?:\s|$)""", RegexOption.IGNORE_CASE).find(textoTela)
        val km = when {
            kmMatch != null -> kmMatch.groupValues.getOrNull(1)?.replace(",", ".")?.toDoubleOrNull()
            mMatch != null -> (mMatch.groupValues.getOrNull(1)?.replace(",", ".")?.toDoubleOrNull() ?: 0.0) / 1000.0
            else -> null
        } ?: return null

        val hmMatch = Regex("""(\d+)\s*h\s*(\d+)\s*m(?:in)?""", RegexOption.IGNORE_CASE).find(textoTela)
        val minMatch = Regex("""(\d+(?:[.,]\d{1,2})?)\s*(?:min|mins|minutos?)""", RegexOption.IGNORE_CASE).find(textoTela)
        val minutos = when {
            hmMatch != null -> {
                val h = hmMatch.groupValues.getOrNull(1)?.toDoubleOrNull() ?: 0.0
                val m = hmMatch.groupValues.getOrNull(2)?.toDoubleOrNull() ?: 0.0
                (h * 60.0) + m
            }
            minMatch != null -> minMatch.groupValues.getOrNull(1)?.replace(",", ".")?.toDoubleOrNull()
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
            "[%s] R$\%.2f \vert{} \%.1f km \vert{} \%.0f min\nR$ %.2f/km · R$ %.2f/h · R$ %.2f/min",
            status, valor, km, minutos, porKm, porHora, porMin
        )
        return Avaliacao(resumo, aprovada, porKm)
    }

    private fun criarFundoBolinha(corHex: Int): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(corHex)
            setStroke(5, Color.WHITE)
        }
    }

    private fun criarFundoCard(corHex: Int): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 28f
            setColor(corHex)
            setStroke(3, Color.parseColor("#66FFFFFF"))
        }
    }

    private fun resetarLeituraBolinha() {
        ultimoResumoProcessado = ""
        ultimoTextoResumo = "Nenhuma oferta calculada ainda.\nAguardando chamada na tela..."
        ultimaAprovada = null
        ultimoPorKm = 0.0
        ultimaLeitura = "Aguardando oferta na tela (Uber / 99 / 99Food)..."
        atualizarVisualBolinha()
    }

    private fun atualizarVisualBolinha() {
        handler.post {
            try {
                val cor = when (ultimaAprovada) {
                    true -> Color.parseColor("#F21B5E20")
                    false -> Color.parseColor("#F2B71C1C")
                    null -> Color.parseColor("#F2263238")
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

    private fun garantirBolinhaNaTela() {
        val ctx: Context = this@OfertaAccessibilityService
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDraw
