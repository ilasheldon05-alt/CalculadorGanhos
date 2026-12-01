package com.calculadorganhos.app

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var txtLeitura: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val minKm = OfertaAccessibilityService.MIN_KM
        val minHora = OfertaAccessibilityService.MIN_HORA
        val minMin = OfertaAccessibilityService.MIN_MINUTO

        val scroll = ScrollView(this).apply { setBackgroundColor(Color.parseColor("#121212")) }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 48, 36, 48)
        }

        fun lbl(t: String, s: Float = 16f, b: Boolean = false) = TextView(this).apply {
            text = t
            textSize = s
            setTextColor(Color.WHITE)
            if (b) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, 14, 0, 8)
        }

        fun num(h: String) = EditText(this).apply {
            hint = h
            setHintTextColor(Color.GRAY)
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#1E1E1E"))
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setPadding(24, 20, 24, 20)
        }

        fun card() = TextView(this).apply {
            textSize = 17f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#1E1E1E"))
            setPadding(24, 18, 24, 18)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, 0, 0, 12) }
        }

        box.addView(lbl("Calculadora de Ganhos", 24f, true))

        box.addView(Button(this).apply {
            text = "1. ATIVAR ACESSIBILIDADE"
            setBackgroundColor(Color.parseColor("#1565C0"))
            setTextColor(Color.WHITE)
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        })

        box.addView(Button(this).apply {
            text = "2. PERMITIR SOBREPOSICAO"
            setBackgroundColor(Color.parseColor("#6A1B9A"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                }
            }
        })

        txtLeitura = lbl(OfertaAccessibilityService.ultimaLeitura, 15f, false).apply {
            setTextColor(Color.parseColor("#FFE082"))
            setBackgroundColor(Color.parseColor("#1E1E1E"))
            setPadding(24, 18, 24, 18)
        }
        box.addView(txtLeitura)

        box.addView(lbl("Valor (R$)"))
        val edtValor = num("Ex: 14.50")
        box.addView(edtValor)

        box.addView(lbl("Distancia (km)"))
        val edtKm = num("Ex: 6.2")
        box.addView(edtKm)

        box.addView(lbl("Tempo (min)"))
        val edtMin = num("Ex: 22")
        box.addView(edtMin)

        val btnCalc = Button(this).apply {
            text = "CALCULAR"
            setBackgroundColor(Color.parseColor("#2E7D32"))
            setTextColor(Color.WHITE)
        }
        box.addView(btnCalc)

        val txtStatus = lbl("Preencha valor, km e minutos.", 16f, true)
        box.addView(txtStatus)

        val cKm = card()
        val cHora = card()
        val cMin = card()
        box.addView(cKm)
        box.addView(cHora)
        box.addView(cMin)

        fun calc() {
            val v = edtValor.text.toString().replace(",", ".").toDoubleOrNull() ?: 0.0
            val k = edtKm.text.toString().replace(",", ".").toDoubleOrNull() ?: 0.0
            val m = edtMin.text.toString().replace(",", ".").toDoubleOrNull() ?: 0.0
            if (v <= 0.0 || k <= 0.0 || m <= 0.0) {
                txtStatus.text = "Insira valores maiores que zero."
                cKm.text = String.format(Locale.US, "KM: R$ 0.00 (min %.2f)", minKm)
                cHora.text = String.format(Locale.US, "Hora: R$ 0.00 (min %.2f)", minHora)
                cMin.text = String.format(Locale.US, "Min: R$ 0.00 (min %.2f)", minMin)
                return
            }
            val pKm = v / k
            val pMin = v / m
            val pHora = pMin * 60.0
            val okKm = pKm >= minKm
            val okHora = pHora >= minHora
            val okMin = pMin >= minMin

            cKm.text = String.format(Locale.US, "KM: R$ %.2f (min %.2f)", pKm, minKm)
            cHora.text = String.format(Locale.US, "Hora: R$ %.2f (min %.2f)", pHora, minHora)
            cMin.text = String.format(Locale.US, "Min: R$ %.2f (min %.2f)", pMin, minMin)

            cKm.setTextColor(if (okKm) Color.parseColor("#A5D6A7") else Color.parseColor("#FF8A80"))
            cHora.setTextColor(if (okHora) Color.parseColor("#A5D6A7") else Color.parseColor("#FF8A80"))
            cMin.setTextColor(if (okMin) Color.parseColor("#A5D6A7") else Color.parseColor("#FF8A80"))

            txtStatus.text = if (okKm && okHora && okMin) "OFERTA BOA" else "ABAIXO DO MINIMO"
        }

        val w = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { calc() }
            override fun afterTextChanged(s: Editable?) {}
        }
        edtValor.addTextChangedListener(w)
        edtKm.addTextChangedListener(w)
        edtMin.addTextChangedListener(w)
        btnCalc.setOnClickListener { calc() }
        calc()

        scroll.addView(box)
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        if (::txtLeitura.isInitialized) txtLeitura.text = OfertaAccessibilityService.ultimaLeitura
    }
}
