package com.calculadorganhos.app

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var txtLeitura: TextView
    private val handler = Handler(Looper.getMainLooper())

    private val atualizadorLeitura = object : Runnable {
        override fun run() {
            if (::txtLeitura.isInitialized) {
                txtLeitura.text = OfertaAccessibilityService.ultimaLeitura
            }
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val prefs = getSharedPreferences(OfertaAccessibilityService.PREFS_NAME, Context.MODE_PRIVATE)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#121212"))
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 48, 36, 48)
        }

        fun lbl(t: String, s: Float = 16f, b: Boolean = false): TextView {
            return TextView(this).apply {
                text = t
                textSize = s
                setTextColor(Color.WHITE)
                if (b) setTypeface(typeface, Typeface.BOLD)
                setPadding(0, 14, 0, 8)
            }
        }

        fun num(h: String, inicial: String = ""): EditText {
            return EditText(this).apply {
                hint = h
                setText(inicial)
                setHintTextColor(Color.GRAY)
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#1E1E1E"))
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                setPadding(24, 20, 24, 20)
            }
        }

        fun card(): TextView {
            return TextView(this).apply {
                textSize = 17f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#1E1E1E"))
                setPadding(24, 18, 24, 18)
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                    setMargins(0, 0, 0, 12)
                }
            }
        }

        fun parseDoubleSeguro(texto: String, padrao: Double): Double {
            val limpo = texto.trim().replace(",", ".")
            val convertido = limpo.toDoubleOrNull() ?: padrao
            return if (convertido < 0.01) 0.01 else convertido
        }

        box.addView(lbl("Calculadora de Ganhos", 24f, true))

        box.addView(Button(this).apply {
            text = "1. ATIVAR ACESSIBILIDADE"
            setBackgroundColor(Color.parseColor("#1565C0"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        })

        box.addView(Button(this).apply {
            text = "2. PERMITIR SOBREPOSICAO"
            setBackgroundColor(Color.parseColor("#6A1B9A"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:$packageName")
                        )
                    )
                }
            }
        })

        txtLeitura = lbl(OfertaAccessibilityService.ultimaLeitura, 15f, false).apply {
            setTextColor(Color.parseColor("#FFE082"))
            setBackgroundColor(Color.parseColor("#1E1E1E"))
            setPadding(24, 18, 24, 18)
        }
        box.addView(txtLeitura)

        box.addView(lbl("Configurar Minimos (editavel)", 18f, true))

        box.addView(lbl("Minimo por KM (R$)"))
        val edtMinKm = num("Ex: 1.50", OfertaAccessibilityService.getMinKm(this).toString())
        box.addView(edtMinKm)

        box.addView(lbl("Minimo por Hora (R$)"))
        val edtMinHora = num("Ex: 26.00", OfertaAccessibilityService.getMinHora(this).toString())
        box.addView(edtMinHora)

        box.addView(lbl("Minimo por Minuto (R$)"))
        val edtMinMin = num("Ex: 0.40", OfertaAccessibilityService.getMinMinuto(this).toString())
        box.addView(edtMinMin)

        val btnSalvarMin = Button(this).apply {
            text = "SALVAR MINIMOS"
            setBackgroundColor(Color.parseColor("#EF6C00"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                setMargins(0, 12, 0, 18)
            }
        }
        box.addView(btnSalvarMin)

        box.addView(lbl("Simular / Testar Oferta", 18f, true))

        box.addView(lbl("Valor da corrida (R$)"))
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
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                setMargins(0, 12, 0, 12)
            }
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

        fun salvarMinimos(): Triple<Double, Double, Double> {
            val mk = parseDoubleSeguro(edtMinKm.text.toString(), OfertaAccessibilityService.getMinKm(this))
            val mh = parseDoubleSeguro(edtMinHora.text.toString(), OfertaAccessibilityService.getMinHora(this))
            val mm = parseDoubleSeguro(edtMinMin.text.toString(), OfertaAccessibilityService.getMinMinuto(this))

            prefs.edit()
                .putString(OfertaAccessibilityService.KEY_MIN_KM, mk.toString())
                .putString(OfertaAccessibilityService.KEY_MIN_HORA, mh.toString())
                .putString(OfertaAccessibilityService.KEY_MIN_MINUTO, mm.toString())
                .apply()

            return Triple(mk, mh, mm)
        }

        fun calc() {
            val (minKm, minHora, minMinuto) = salvarMinimos()
            val v = edtValor.text.toString().trim().replace(",", ".").toDoubleOrNull() ?: 0.0
            val k = edtKm.text.toString().trim().replace(",", ".").toDoubleOrNull() ?: 0.0
            val m = edtMin.text.toString().trim().replace(",", ".").toDoubleOrNull() ?: 0.0

            if (v <= 0.0 || k <= 0.0 || m <= 0.0) {
                txtStatus.text = "Minimos salvos. Insira valores da corrida maiores que zero."
                cKm.text = String.format(Locale.US, "KM: R$ 0.00 (min %.2f)", minKm)
                cHora.text = String.format(Locale.US, "Hora: R$ 0.00 (min %.2f)", minHora)
                cMin.text = String.format(Locale.US, "Min: R$ 0.00 (min %.2f)", minMinuto)
                cKm.setTextColor(Color.WHITE)
                cHora.setTextColor(Color.WHITE)
                cMin.setTextColor(Color.WHITE)
                return
            }

            val pKm = v / k
            val pMin = v / m
            val pHora = pMin * 60.0
            val okKm = pKm >= minKm
            val okHora = pHora >= minHora
            val okMin = pMin >= minMinuto

            cKm.text = String.format(Locale.US, "KM: R$ %.2f (min %.2f)", pKm, minKm)
            cHora.text = String.format(Locale.US, "Hora: R$ %.2f (min %.2f)", pHora, minHora)
            cMin.text = String.format(Locale.US, "Min: R$ %.2f (min %.2f)", pMin, minMinuto)

            cKm.setTextColor(if (okKm) Color.parseColor("#A5D6A7") else Color.parseColor("#FF8A80"))
            cHora.setTextColor(if (okHora) Color.parseColor("#A5D6A7") else Color.parseColor("#FF8A80"))
            cMin.setTextColor(if (okMin) Color.parseColor("#A5D6A7") else Color.parseColor("#FF8A80"))

            txtStatus.text = if (okKm && okHora && okMin) "OFERTA BOA" else "ABAIXO DO MINIMO"
        }

        val w = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                calc()
            }
            override fun afterTextChanged(s: Editable?) {}
        }

        edtMinKm.addTextChangedListener(w)
        edtMinHora.addTextChangedListener(w)
        edtMinMin.addTextChangedListener(w)
        edtValor.addTextChangedListener(w)
        edtKm.addTextChangedListener(w)
        edtMin.addTextChangedListener(w)

        btnSalvarMin.setOnClickListener {
            salvarMinimos()
            calc()
            val msg = "Configuração salva com sucesso!"
            txtStatus.text = msg
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }
        btnCalc.setOnClickListener { calc() }
        calc()

        scroll.addView(box)
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(atualizadorLeitura)
        handler.post(atualizadorLeitura)
    }

    override fun onPause() {
        handler.removeCallbacks(atualizadorLeitura)
        super.onPause()
    }
}
