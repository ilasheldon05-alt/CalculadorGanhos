package com.calculadorganhos.app

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale

class OfertaAccessibilityService : AccessibilityService() {

    companion object {
        const val MIN_KM = 1.50
        const val MIN_HORA = 26.00
        const val MIN_MINUTO = 0.40
        private const val INTERVALO_LEITURA_MS = 1000L

        @Volatile
        var ultimaLeitura: String = "Aguardando oferta na tela..."
    }

    private var ultimoTempoLeituraMs: Long = 0L
    private var ultimoResumoProcessado: String = ""

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val evento = event ?: return
        if (
            evento.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            evento.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) {
            return
        }

        val agora = System.currentTimeMillis()
        if (agora - ultimoTempoLeituraMs < INTERVALO_LEITURA_MS) {
            return
        }

        val root = rootInActiveWindow ?: return
        val textos = mutableListOf<String>()
        coletarTextos(root, textos)
        if (textos.isEmpty()) return

        val textoTela = textos.joinToString(" | ")
        val resumo = avaliarOferta(textoTela) ?: return

        if (resumo != ultimoResumoProcessado || agora - ultimoTempoLeituraMs >= INTERVALO_LEITURA_MS) {
            ultimoTempoLeituraMs = agora
            ultimoResumoProcessado = resumo
            ultimaLeitura = resumo
        }
    }

    private fun coletarTextos(node: AccessibilityNodeInfo?, destino: MutableList<String>) {
        if (node == null) return
        val texto = node.text?.toString()?.trim()
        if (!texto.isNullOrEmpty()) {
            destino.add(texto)
        }
        val desc = node.contentDescription?.toString()?.trim()
        if (!desc.isNullOrEmpty() && desc != texto) {
            destino.add(desc)
        }
        for (i in 0 until node.childCount) {
            coletarTextos(node.getChild(i), destino)
        }
    }

    private fun avaliarOferta(textoTela: String): String? {
        val valor = Regex("""R\$\s*(\d+(?:[.,]\d{1,2})?)""", RegexOption.IGNORE_CASE)
            .find(textoTela)
            ?.groupValues?.getOrNull(1)
            ?.replace(",", ".")
            ?.toDoubleOrNull() ?: return null

        val km = Regex("""(\d+(?:[.,]\d{1,2})?)\s*km\b""", RegexOption.IGNORE_CASE)
            .find(textoTela)
            ?.groupValues?.getOrNull(1)
            ?.replace(",", ".")
            ?.toDoubleOrNull() ?: return null

        val minutos = Regex("""(\d+(?:[.,]\d{1,2})?)\s*(?:min|mins|minutos?)\b""", RegexOption.IGNORE_CASE)
            .find(textoTela)
            ?.groupValues?.getOrNull(1)
            ?.replace(",", ".")
            ?.toDoubleOrNull() ?: return null

        if (valor <= 0.0 || km <= 0.0 || minutos <= 0.0) return null

        val porKm = valor / km
        val porMin = valor / minutos
        val porHora = porMin * 60.0

        val aprovada = porKm >= MIN_KM && porHora >= MIN_HORA && porMin >= MIN_MINUTO
        val status = if (aprovada) "APROVADA" else "BAIXA"

        return String.format(
            Locale.US,
            "[%s] R$ %.2f | %.1f km | %.0f min\nR$ %.2f/km · R$ %.2f/h · R$ %.2f/min",
            status,
            valor,
            km,
            minutos,
            porKm,
            porHora,
            porMin
        )
    }

    override fun onInterrupt() {}
}
