package com.calculadorganhos.app

import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private val minimoPorKm = 1.50
    private val minimoPorHora = 26.00
    private val minimoPorMinuto = 0.40

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val scrollView = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#121212"))
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 48, 36, 48)
        }

        fun criarRotulo(texto: String, tamanho: Float = 16f, negrito: Boolean = false): TextView {
            return TextView(this).apply {
                text = texto
                textSize = tamanho
                setTextColor(Color.WHITE)
                if (negrito) {
                    setTypeface(typeface, android.graphics.Typeface.BOLD)
                }
                setPadding(0, 16, 0, 8)
            }
        }

        fun criarCampoNumero(dica: String): EditText {
            return EditText(this).apply {
                hint = dica
                setHintTextColor(Color.GRAY)
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#1E1E1E"))
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                setPadding(24, 24, 24, 24)
            }
        }

        container.addView(criarRotulo("Calculadora de Ganhos", 24f, true))

        container.addView(criarRotulo("Valor da corrida (R$)"))
        val campoValor = criarCampoNumero("Ex: 14.50")
        container.addView(campoValor)

        container.addView(criarRotulo("Distância (km)"))
        val campoKm = criarCampoNumero("Ex: 6.2")
        container.addView(campoKm)

        container.addView(criarRotulo("Tempo estimado (minutos)"))
        val campoMinutos = criarCampoNumero("Ex: 22")
        container.addView(campoMinutos)

        val botaoCalcular = Button(this).apply {
            text = "Calcular oferta"
            textSize = 16f
            setBackgroundColor(Color.parseColor("#2E7D32"))
            setTextColor(Color.WHITE)
            val params = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            params.setMargins(0, 32, 0, 24)
            layoutParams = params
        }
        container.addView(botaoCalcular)

        val textoResultado = TextView(this).apply {
            text = "Preencha os dados e toque em Calcular oferta."
            textSize = 16f
            setTextColor(Color.parseColor("#E0E0E0"))
            setBackgroundColor(Color.parseColor("#1E1E1E"))
            setPadding(24, 24, 24, 24)
        }
        container.addView(textoResultado)

        botaoCalcular.setOnClickListener {
            val valor = campoValor.text.toString().replace(",", ".").toDoubleOrNull()
            val km = campoKm.text.toString().replace(",", ".").toDoubleOrNull()
            val minutos = campoMinutos.text.toString().replace(",", ".").toDoubleOrNull()

            if (valor == null || valor <= 0.0 || km == null || km <= 0.0 || minutos == null || minutos <= 0.0) {
                textoResultado.setTextColor(Color.parseColor("#FF8A80"))
                textoResultado.text = "Insira valores maiores que zero para valor, km e minutos."
                return@setOnClickListener
            }

            val ganhoPorKm = valor / km
            val ganhoPorMinuto = valor / minutos
            val ganhoPorHora = ganhoPorMinuto * 60.0

            val bateKm = ganhoPorKm >= minimoPorKm
            val bateHora = ganhoPorHora >= minimoPorHora
            val bateMinuto = ganhoPorMinuto >= minimoPorMinuto
            val aprovada = bateKm && bateHora && bateMinuto

            val status = if (aprovada) {
                "OFERTA BOA: cumpre os mínimos (R$ 1,50/km, R$ 26,00/h e R$ 0,40/min)"
            } else {
                val faltas = mutableListOf<String>()
                if (!bateKm) faltas.add("R$/km")
                if (!bateHora) faltas.add("R$/hora")
                if (!bateMinuto) faltas.add("R$/min")
                "ABAIXO DO MÍNIMO em: ${faltas.joinToString(", ")}"
            }

            textoResultado.setTextColor(
                if (aprovada) Color.parseColor("#A5D6A7") else Color.parseColor("#FFCC80")
            )
            textoResultado.text = String.format(
                Locale.US,
                "%s\n\nPor km: R$ %.2f (mín. R$ %.2f)\nPor hora: R$ %.2f (mín. R$ %.2f)\nPor minuto: R$ %.2f (mín. R$ %.2f)",
                status,
                ganhoPorKm,
                minimoPorKm,
                ganhoPorHora,
                minimoPorHora,
                ganhoPorMinuto,
                minimoPorMinuto
            )
        }

        scrollView.addView(container)
        setContentView(scrollView)
    }
}
