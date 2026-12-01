package com.calculadorganhos.app

import android.content.ComponentName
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
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var txtLeitura: TextView
    private lateinit var btnAcessibilidade: Button
    private lateinit var btnSobreposicao: Button
    private lateinit var txtStatusRef: TextView
    private lateinit var cKmRef: TextView
    private lateinit var cHoraRef: TextView
    private lateinit var cMinRef: TextView
    private lateinit var edtValorRef: EditText
    private lateinit var edtKmRef: EditText
    private lateinit var edtMinRef: EditText

    private val handler = Handler(Looper.getMainLooper())

    private val seletorImagem = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        processarImagemOferta(uri)
    }

    private val atualizadorLeitura = object : Runnable {
        override fun run() {
            if (::txtLeitura.isInitialized) {
                txtLeitura.text = OfertaAccessibilityService.ultimaLeitura
            }
            atualizarEstadoPermissoes()
            handler.postDelayed(this, 1000L)
        }
    }

    private fun isAcessibilidadeAtiva(): Boolean {
        val servicoEsperado = ComponentName(this, OfertaAccessibilityService::class.java).flattenToString()
        val servicoCurto = "$packageName/${OfertaAccessibilityService::class.java.simpleName}"
        val enabledServices = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false

        return enabledServices.split(':').any { item ->
            item.equals(servicoEsperado, ignoreCase = true) ||
                item.equals(servicoCurto, ignoreCase = true)
        }
    }

    private fun isSobreposicaoAtiva(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(this)
        } else {
            true
        }
    }

    private fun atualizarEstadoPermissoes() {
        if (::btnAcessibilidade.isInitialized) {
            val ativa = isAcessibilidadeAtiva()
            if (ativa) {
                btnAcessibilidade.text = "1. ACESSIBILIDADE: ATIVO"
                btnAcessibilidade.setBackgroundColor(Color.parseColor("#2E7D32"))
            } else {
                btnAcessibilidade.text = "1. ATIVAR ACESSIBILIDADE (DESATIVADO)"
                btnAcessibilidade.setBackgroundColor(Color.parseColor("#1565C0"))
            }
        }

        if (::btnSobreposicao.isInitialized) {
            val ativa = isSobreposicaoAtiva()
            if (ativa) {
                btnSobreposicao.text = "2. SOBREPOSICAO: ATIVO"
                btnSobreposicao.setBackgroundColor(Color.parseColor("#2E7D32"))
            } else {
                btnSobreposicao.text = "2. PERMITIR SOBREPOSICAO (DESATIVADO)"
                btnSobreposicao.setBackgroundColor(Color.parseColor("#6A1B9A"))
            }
        }
    }

    private fun processarImagemOferta(uri: Uri) {
        try {
            val imagem = InputImage.fromFilePath(this, uri)
            val reconhecedor = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            txtStatusRef.text = "Lendo texto da imagem..."

            reconhecedor.process(imagem)
                .addOnSuccessListener { visaoTexto ->
                    val textoExtraido = visaoTexto.text.orEmpty().trim()
                    if (textoExtraido.isEmpty()) {
                        txtStatusRef.text = "Nenhum texto encontrado na imagem."
                        return@addOnSuccessListener
                    }

                    val dados = extrairDadosOferta(textoExtraido)
                    if (dados != null) {
                        val (valor, km, minutos) = dados
                        edtValorRef.setText(String.format(Locale.US, "%.2f", valor))
                        edtKmRef.setText(String.format(Locale.US, "%.1f", km))
                        edtMinRef.setText(String.format(Locale.US, "%.0f", minutos))
                        OfertaAccessibilityService.ultimaLeitura =
                            "[IMAGEM] R$ %.2f | %.1f km | %.0f min".format(Locale.US, valor, km, minutos)
                        txtLeitura.text = OfertaAccessibilityService.ultimaLeitura
                        calcularOferta(valor, km, minutos)
                    } else {
                        txtStatusRef.text = "Nao achou valor (R$), km e min juntos na imagem."
                        txtLeitura.text = "Texto da foto: ${textoExtraido.replace("\n", " | ").take(180)}"
                    }
                }
                .addOnFailureListener {
                    txtStatusRef.text = "Erro ao ler imagem: ${it.localizedMessage ?: "falha OCR"}"
                }
        } catch (e: Exception) {
            txtStatusRef.text = "Erro ao abrir imagem: ${e.localizedMessage ?: "falha"}"
        }
    }

    private fun extrairDadosOferta(texto: String): Triple<Double, Double, Double>? {
        val valorMatch = Regex("""R\$\s*(\d+(?:[.,]\d{1,2})?)""", RegexOption.IGNORE_CASE).find(texto)
        val valor = valorMatch?.groupValues?.getOrNull(1)?.replace(",", ".")?.toDoubleOrNull() ?: return null

        val kmMatch = Regex("""(\d+(?:[.,]\d{1,2})?)\s*km""", RegexOption.IGNORE_CASE).find(texto)
        val mMatch = Regex("""(\d+(?:[.,]\d{1,2})?)\s*m(?:\s|$|\|)""", RegexOption.IGNORE_CASE).find(texto)
        val km = when {
            kmMatch != null -> kmMatch.groupValues[1].replace(",", ".").toDoubleOrNull()
            mMatch != null -> (mMatch.groupValues[1].replace(",", ".").toDoubleOrNull() ?: 0.0) / 1000.0
            else -> null
        } ?: return null

        val hmMatch = Regex("""(\d+)\s*h\s*(\d+)\s*m(?:in)?""", RegexOption.IGNORE_CASE).find(texto)
        val minMatch = Regex("""(\d+(?:[.,]\d{1,2})?)\s*(?:min|mins|minutos?)""", RegexOption.IGNORE_CASE).find(texto)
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
        return Triple(valor, km, minutos)
    }

    private fun calcularOferta(v: Double, k: Double, m: Double) {
        val minKm = OfertaAccessibilityService.getMinKm(this)
        val minHora = OfertaAccessibilityService.getMinHora(this)
        val minMinuto = OfertaAccessibilityService.getMinMinuto(this)

        if (v <= 0.0 || k <= 0.0 || m <= 0.0) {
            txtStatusRef.text = "Minimos salvos. Insira valores da corrida maiores que zero."
            cKmRef.text = String.format(Locale.US, "KM: R$ 0.00 (min %.2f)", minKm)
            cHoraRef.text = String.format(Locale.US, "Hora: R$ 0.00 (min %.2f)", minHora)
            cMinRef.text = String.format(Locale.US, "Min: R$ 0.00 (min %.2f)", minMinuto)
            cKmRef.setTextColor(Color.WHITE)
            cHoraRef.setTextColor(Color.WHITE)
            cMinRef.setTextColor(Color.WHITE)
            return
        }

        val pKm = v / k
        val pMin = v / m
        val pHora = pMin * 60.0
        val okKm = pKm >= minKm
        val okHora = pHora >= minHora
        val okMin = pMin >= minMinuto

        cKmRef.text = String.format(Locale.US, "KM: R$ %.2f (min %.2f)", pKm, minKm)
        cHoraRef.text = String.format(Locale.US, "Hora: R$ %.2f (min %.2f)", pHora, minHora)
        cMinRef.text = String.format(Locale.US, "Min: R$ %.2f (min %.2f)", pMin, minMinuto)

        cKmRef.setTextColor(if (okKm) Color.parseColor("#A5D6A7") else Color.parseColor("#FF8A80"))
        cHoraRef.setTextColor(if (okHora) Color.parseColor("#A5D6A7") else Color.parseColor("#FF8A80"))
        cMinRef.setTextColor(if (okMin) Color.parseColor("#A5D6A7") else Color.parseColor("#FF8A80"))

        txtStatusRef.text = if (okKm && okHora && okMin) "OFERTA BOA" else "ABAIXO DO MINIMO"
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

        btnAcessibilidade = Button(this).apply {
            text = "1. ATIVAR ACESSIBILIDADE (DESATIVADO)"
            setBackgroundColor(Color.parseColor("#1565C0"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }
        box.addView(btnAcessibilidade)

        btnSobreposicao = Button(this).apply {
            text = "2. PERMITIR SOBREPOSICAO (DESATIVADO)"
            setBackgroundColor(Color.parseColor("#6A1B9A"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                setMargins(0, 10, 0, 0)
            }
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
        }
        box.addView(btnSobreposicao)

        atualizarEstadoPermissoes()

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

        val btnImagem = Button(this).apply {
            text = "TESTAR COM IMAGEM (PRINT)"
            setBackgroundColor(Color.parseColor("#00838F"))
            setTextColor(Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                setMargins(0, 4, 0, 12)
            }
            setOnClickListener {
                seletorImagem.launch("image/*")
            }
        }
        box.addView(btnImagem)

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

        txtStatusRef = txtStatus
        cKmRef = cKm
        cHoraRef = cHora
        cMinRef = cMin
        edtValorRef = edtValor
        edtKmRef = edtKm
        edtMinRef = edtMin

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
            salvarMinimos()
            val v = edtValor.text.toString().trim().replace(",", ".").toDoubleOrNull() ?: 0.0
            val k = edtKm.text.toString().trim().replace(",", ".").toDoubleOrNull() ?: 0.0
            val m = edtMin.text.toString().trim().replace(",", ".").toDoubleOrNull() ?: 0.0
            calcularOferta(v, k, m)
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
        atualizarEstadoPermissoes()
        handler.removeCallbacks(atualizadorLeitura)
        handler.post(atualizadorLeitura)
    }

    override fun onPause() {
        handler.removeCallbacks(atualizadorLeitura)
        super.onPause()
    }
}
