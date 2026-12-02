package com.calculadorganhos.app

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Bitmap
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
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.Locale
import java.util.concurrent.Executors

class OfertaAccessibilityService : AccessibilityService() {

    companion object {
        const val PREFS_NAME = "calculador_ganhos_prefs"
        const val KEY_MIN_KM = "min_km"
        const val KEY_MIN_HORA = "min_hora"
        const val KEY_MIN_MINUTO = "min_minuto"

        private const val DEFAULT_MIN_KM = 1.50
        private const val DEFAULT_MIN_HORA = 26.00
        private const val DEFAULT_MIN_MINUTO = 0.40
        private const val CICLO_ATIVO_MS = 1100L

        private val PACOTES_ALVO = setOf(
            "com.ubercab.driver",
            "com.sdu.didi.psnger",
            "com.didi.global.passenger",
            "com.didi.driver",
            "com.taxis99",
            "com.taxis99.driver",
            "com.nine9.food",
            "com.didi.food.driver",
            "com.rappi.peoples",
            "com.grabi.rappi"
        )

        @Volatile
        var ultimaLeitura: String = "Aguardando oferta na tela (Uber / 99 / 99Food)..."

        private fun lerMinimo(context: Context, chave: String, padrao: Double): Double {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val bruto = prefs.getString(chave, null) ?: return padrao
            val normalizado = bruto.trim().replace(",", ".")
            return normalizado.toDoubleOrNull() ?: padrao
        }

        fun getMinKm(context: Context): Double = lerMinimo(context, KEY_MIN_KM, DEFAULT_MIN_KM)
        fun getMinHora(context: Context): Double = lerMinimo(context, KEY_MIN_HORA, DEFAULT_MIN_HORA)
        fun getMinMinuto(context: Context): Double = lerMinimo(context, KEY_MIN_MINUTO, DEFAULT_MIN_MINUTO)
    }

    private var ocrEmAndamento: Boolean = false
    private var ultimoResumoProcessado: String = ""
    private var ultimoPacoteAtivo: String = ""
    private var servicoAtivo: Boolean = false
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
    private var recognizer: TextRecognizer? = null
    private val handler = Handler(Looper.getMainLooper())
    private val screenshotExecutor = Executors.newSingleThreadExecutor()

    private fun obterRecognizer(): TextRecognizer {
        return recognizer ?: TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).also {
            recognizer = it
        }
    }

    private fun reiniciarRecognizer() {
        try {
            recognizer?.close()
        } catch (_: Exception) {
        }
        recognizer = null
    }

    private val cicloMonitoramento = object : Runnable {
        override fun run() {
            if (!servicoAtivo) return
            try {
                garantirBolinhaNaTela()
                executarCicloLeitura()
            } catch (_: Exception) {
            } finally {
                handler.postDelayed(this, CICLO_ATIVO_MS)
            }
        }
    }

    private fun isPacoteEntregaPermitido(pkg: String): Boolean {
        if (pkg.isBlank() || pkg == packageName) return false
        val lower = pkg.lowercase(Locale.ROOT)
        if (PACOTES_ALVO.any { lower == it || lower.startsWith("$it.") }) return true
        return lower.contains("uber") ||
            lower.contains("99") ||
            lower.contains("didi") ||
            lower.contains("rappi") ||
            lower.contains("ifood")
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
        servicoAtivo = true
        garantirBolinhaNaTela()
        handler.removeCallbacks(cicloMonitoramento)
        handler.post(cicloMonitoramento)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: ""
        if (pkg.isNotBlank() && pkg != packageName) {
            ultimoPacoteAtivo = pkg
        }
        garantirBolinhaNaTela()
    }

    private fun executarCicloLeitura() {
        val textos = mutableListOf<String>()
        var pkgDetectado = ultimoPacoteAtivo

        try {
            rootInActiveWindow?.let { root ->
                val p = root.packageName?.toString() ?: ""
                if (p.isNotBlank() && p != packageName) pkgDetectado = p
                coletarTextos(root, textos)
            }
        } catch (_: Exception) {
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                windows?.forEach { win ->
                    try {
                        win.root?.let { rootWin ->
                            val p = rootWin.packageName?.toString() ?: ""
                            if (p.isNotBlank() && p != packageName && isPacoteEntregaPermitido(p)) {
                                pkgDetectado = p
                            }
                            coletarTextos(rootWin, textos)
                        }
                    } catch (_: Exception) {
                    }
                }
            }
        } catch (_: Exception) {
        }

        if (!isPacoteEntregaPermitido(pkgDetectado)) {
            return
        }

        val textoTela = textos.distinct().joinToString(" | ")
        val resultado = avaliarOferta(textoTela)

        if (resultado != null) {
            processarResultado(pkgDetectado, resultado)
        } else {
            tentarLerPorScreenshot(pkgDetectado)
        }
    }

    private fun tentarLerPorScreenshot(pkg: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            ultimaLeitura = "[$pkg] OCR exige Android 11+"
            return
        }
        if (ocrEmAndamento) return
        ocrEmAndamento = true

        try {
            takeScreenshot(
                0,
                screenshotExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        var bitmap: Bitmap? = null
                        try {
                            bitmap = Bitmap.wrapHardwareBuffer(
                                screenshot.hardwareBuffer,
                                screenshot.colorSpace
                            )?.copy(Bitmap.Config.ARGB_8888, false)
                            screenshot.hardwareBuffer.close()

                            if (bitmap == null) {
                                ultimaLeitura = "[$pkg] Falha ao gerar imagem OCR"
                                ocrEmAndamento = false
                                return
                            }

                            val image = InputImage.fromBitmap(bitmap, 0)
                            obterRecognizer().process(image)
                                .addOnSuccessListener { visionText ->
                                    val textoOcr = visionText.text.replace("\n", " | ").trim()
                                    val resultadoOcr = avaliarOferta(textoOcr)
                                    if (resultadoOcr != null) {
                                        processarResultado(pkg, resultadoOcr)
                                    } else {
                                        val amostra = textoOcr.take(150).ifBlank { "(tela sem texto lido)" }
                                        ultimaLeitura = "[$pkg] OCR ativo: $amostra"
                                        if (ultimaAprovada == null) {
                                            ultimoTextoResumo = "Lendo app de entrega ($pkg)...\n$amostra"
                                            if (expandido) {
                                                handler.post { mostrarCardExpandido() }
                                            }
                                        }
                                    }
                                    ocrEmAndamento = false
                                }
                                .addOnFailureListener { e ->
                                    reiniciarRecognizer()
                                    ultimaLeitura = "[$pkg] OCR reiniciando: ${e.message}"
                                    ocrEmAndamento = false
                                }
                        } catch (e: Exception) {
                            reiniciarRecognizer()
                            ultimaLeitura = "[$pkg] Erro captura: ${e.message}"
                            ocrEmAndamento = false
                        } finally {
                            bitmap?.recycle()
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        ultimaLeitura = "[$pkg] Screenshot bloqueado (cod $errorCode)"
                        if (ultimaAprovada == null) {
                            ultimoTextoResumo = "Captura bloqueada (cod $errorCode)\nVerifique se a app bloqueia print."
                            if (expandido) {
                                handler.post { mostrarCardExpandido() }
                            }
                        }
                        ocrEmAndamento = false
                    }
                }
            )
        } catch (e: Exception) {
            ultimaLeitura = "[$pkg] Excecao screenshot: ${e.message}"
            ocrEmAndamento = false
        }
    }

    private fun processarResultado(pkg: String, resultado: Avaliacao) {
        ultimaLeitura = "[$pkg] ${resultado.resumo}"
        if (resultado.resumo != ultimoResumoProcessado) {
            ultimoResumoProcessado = resultado.resumo
            ultimoTextoResumo = resultado.resumo
            ultimaAprovada = resultado.aprovada
            ultimoPorKm = resultado.porKm
            atualizarVisualBolinha()
        }
    }

    private data class Avaliacao(
        val resumo: String,
        val aprovada: Boolean,
        val porKm: Double
    )

    private fun avaliarOferta(textoBruto: String): Avaliacao? {
        if (textoBruto.isBlank()) return null

        val texto = textoBruto
            .replace("R $", "R$")
            .replace("RS ", "R$ ")
            .replace("rs ", "R$ ")

        val valor = Regex("""R\$\s*(\d+(?:[.,]\d{1,2})?)""", RegexOption.IGNORE_CASE)
            .findAll(texto)
            .mapNotNull { it.groupValues.getOrNull(1)?.replace(",", ".")?.toDoubleOrNull() }
            .filter { it in 2.0..999.0 }
            .firstOrNull() ?: return null

        var totalKm = 0.0
        var achouDistancia = false

        Regex("""(\d+(?:[.,]\d{1,2})?)\s*km\b""", RegexOption.IGNORE_CASE)
            .findAll(texto)
            .forEach { m ->
                val v = m.groupValues.getOrNull(1)?.replace(",", ".")?.toDoubleOrNull() ?: 0.0
                if (v > 0.0 && v < 300.0) {
                    totalKm += v
                    achouDistancia = true
                }
            }

        Regex("""(\d+(?:[.,]\d{1,2})?)\s*m\b""", RegexOption.IGNORE_CASE)
            .findAll(texto)
            .forEach { m ->
                val v = m.groupValues.getOrNull(1)?.replace(",", ".")?.toDoubleOrNull() ?: 0.0
                if (v >= 50.0 && v < 10000.0) {
                    totalKm += (v / 1000.0)
                    achouDistancia = true
                }
            }

        if (!achouDistancia || totalKm <= 0.05) return null

        var totalMin = 0.0
        var achouTempo = false

        val textoSemHm = Regex("""(\d+)\s*h\s*(\d+)\s*m(?:in)?\b""", RegexOption.IGNORE_CASE)
            .replace(texto) { m ->
                val h = m.groupValues.getOrNull(1)?.toDoubleOrNull() ?: 0.0
                val min = m.groupValues.getOrNull(2)?.toDoubleOrNull() ?: 0.0
                val soma = (h * 60.0) + min
                if (soma > 0.0) {
                    totalMin += soma
                    achouTempo = true
                }
                " "
            }

        Regex("""(\d+(?:[.,]\d{1,2})?)\s*(?:min|mins|minutos?)\b""", RegexOption.IGNORE_CASE)
            .findAll(textoSemHm)
            .forEach { m ->
                val v = m.groupValues.getOrNull(1)?.replace(",", ".")?.toDoubleOrNull() ?: 0.0
                if (v > 0.0 && v < 600.0) {
                    totalMin += v
                    achouTempo = true
                }
            }

        if (!achouTempo || totalMin <= 0.5) return null

        val ctx: Context = this@OfertaAccessibilityService
        val minKm = getMinKm(ctx)
        val minHora = getMinHora(ctx)
        val minMinuto = getMinMinuto(ctx)

        val porKm = valor / totalKm
        val porMin = valor / totalMin
        val porHora = porMin * 60.0

        val aprovada = porKm >= minKm && porHora >= minHora && porMin >= minMinuto
        val status = if (aprovada) "OFERTA BOA" else "ABAIXO DO MINIMO"

        val resumo = String.format(
            Locale.US,
            "[%s] R$ %.2f | %.1f km | %.0f min\nR$ %.2f/km · R$ %.2f/h · R$ %.2f/min",
            status, valor, totalKm, totalMin, porKm, porHora, porMin
        )
        return Avaliacao(resumo, aprovada, porKm)
    }
