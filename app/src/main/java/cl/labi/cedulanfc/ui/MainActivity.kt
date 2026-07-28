package cl.labi.cedulanfc.ui

import android.content.Intent
import android.nfc.NfcAdapter
import android.nfc.NfcManager
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.util.Log
import android.view.View
import android.view.WindowManager
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import cl.labi.cedulanfc.R
import cl.labi.cedulanfc.databinding.ActivityMainBinding
import cl.labi.cedulanfc.model.IdentityDocument
import cl.labi.cedulanfc.model.MrzAccessKey
import cl.labi.cedulanfc.nfc.NfcDocumentReader
import cl.labi.cedulanfc.security.PseudonymousId
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : AppCompatActivity(), NfcAdapter.ReaderCallback {
    private lateinit var binding: ActivityMainBinding
    private var nfcAdapter: NfcAdapter? = null
    private val reading = AtomicBoolean(false)

    @Volatile
    private var readyKey: MrzAccessKey? = null
    private var currentDocument: IdentityDocument? = null

    private val scanMrz =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != RESULT_OK) return@registerForActivityResult
            val data = result.data ?: return@registerForActivityResult
            binding.documentNumberInput.setText(
                data.getStringExtra(MrzScannerActivity.EXTRA_DOCUMENT_NUMBER).orEmpty(),
            )
            binding.birthDateInput.setText(
                data.getStringExtra(MrzScannerActivity.EXTRA_DATE_OF_BIRTH).orEmpty(),
            )
            binding.expiryDateInput.setText(
                data.getStringExtra(MrzScannerActivity.EXTRA_DATE_OF_EXPIRY).orEmpty(),
            )
            binding.statusText.text =
                "MRZ leída correctamente. Autoriza la lectura y acerca la cédula."
            updateReadyState()
            binding.root.postDelayed(::enableNfcReaderMode, 300)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        nfcAdapter = getSystemService(NfcManager::class.java)?.defaultAdapter
        binding.scanMrzButton.setOnClickListener {
            scanMrz.launch(Intent(this, MrzScannerActivity::class.java))
        }
        binding.clearButton.setOnClickListener { clearSensitiveScreen() }
        binding.tokenButton.setOnClickListener { generateToken() }
        binding.consentCheck.setOnCheckedChangeListener { _, _ -> updateReadyState() }

        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) =
                Unit

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                updateReadyState()
            }

            override fun afterTextChanged(s: Editable?) = Unit
        }
        binding.documentNumberInput.addTextChangedListener(watcher)
        binding.birthDateInput.addTextChangedListener(watcher)
        binding.expiryDateInput.addTextChangedListener(watcher)

        updateReadyState()
    }

    override fun onResume() {
        super.onResume()
        updateReadyState()
    }

    override fun onPostResume() {
        super.onPostResume()
        enableNfcReaderMode()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enableNfcReaderMode()
    }

    private fun enableNfcReaderMode() {
        if (!hasWindowFocus() || isFinishing || isDestroyed) return
        nfcAdapter?.enableReaderMode(
            this,
            this,
            NfcAdapter.FLAG_READER_NFC_A or
                NfcAdapter.FLAG_READER_NFC_B or
                NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK,
            Bundle().apply {
                putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY, 250)
            },
        )
        Log.i(LOG_TAG, "NFC_READER_MODE_ENABLED")
    }

    override fun onPause() {
        nfcAdapter?.disableReaderMode(this)
        Log.i(LOG_TAG, "NFC_READER_MODE_DISABLED")
        super.onPause()
    }

    override fun onTagDiscovered(tag: android.nfc.Tag) {
        Log.i(LOG_TAG, "NFC_TAG_DETECTED techCount=${tag.techList.size}")
        val key = readyKey ?: return
        if (!reading.compareAndSet(false, true)) return

        runOnUiThread {
            setBusy(true, "Cédula detectada. No la muevas.")
            binding.progress.setProgressCompat(5, true)
            lifecycleScope.launch {
                try {
                    delay(350)
                    val document = NfcDocumentReader(applicationContext).read(tag, key) { message ->
                        runOnUiThread { updateReadingProgress(message) }
                    }
                    currentDocument = document
                    binding.progress.setProgressCompat(100, true)
                    showDocument(document)
                } catch (error: Exception) {
                    showError(error)
                } finally {
                    reading.set(false)
                    setBusy(false)
                }
            }
        }
    }

    private fun updateReadyState(keepSuccessMessage: Boolean = false) {
        binding.documentNumberLayout.error = null
        binding.birthDateLayout.error = null
        binding.expiryDateLayout.error = null

        val documentNumber = binding.documentNumberInput.text
            ?.toString()
            .orEmpty()
            .uppercase()
            .filter { it.isLetterOrDigit() || it == '<' }
            .trimEnd('<')
        val birth = binding.birthDateInput.text?.toString().orEmpty()
        val expiry = binding.expiryDateInput.text?.toString().orEmpty()

        readyKey = if (
            documentNumber.isNotBlank() &&
            documentNumber.length <= 9 &&
            birth.length == 6 &&
            birth.all(Char::isDigit) &&
            expiry.length == 6 &&
            expiry.all(Char::isDigit) &&
            binding.consentCheck.isChecked
        ) {
            MrzAccessKey(documentNumber, birth, expiry)
        } else {
            null
        }

        if (reading.get() || (keepSuccessMessage && currentDocument != null)) return
        binding.statusText.text = when {
            nfcAdapter == null ->
                "Este teléfono no tiene lector NFC compatible."

            nfcAdapter?.isEnabled == false ->
                "Activa NFC en Ajustes y vuelve a esta pantalla."

            documentNumber.isBlank() || birth.length != 6 || expiry.length != 6 ->
                "Escanea la MRZ o completa los tres campos."

            !binding.consentCheck.isChecked ->
                "Falta la autorización de la persona titular."

            else ->
                "Listo. Acerca la cédula a la antena NFC del teléfono."
        }
    }

    private fun showDocument(document: IdentityDocument) {
        binding.statusText.text = "Lectura completada. Retira la cédula."
        binding.faceImage.apply {
            if (document.portrait != null) {
                setImageBitmap(document.portrait)
                visibility = View.VISIBLE
            } else {
                setImageDrawable(null)
                visibility = View.GONE
            }
        }

        val result = buildString {
            appendLine("Datos leídos del chip")
            appendLine()
            appendLine("Nombre: ${document.holderName.ifBlank { "No informado" }}")
            appendLine("RUN / identificador: ${document.personalNumber ?: "No interpretado"}")
            appendLine("Número de documento: ${document.documentNumber}")
            appendLine("Nacionalidad: ${document.nationality}")
            appendLine("Sexo: ${document.sex}")
            appendLine("Nacimiento: ${document.fullDateOfBirth ?: document.dateOfBirth}")
            appendLine("Vencimiento: ${document.dateOfExpiry}")
            if (document.placeOfBirth.isNotEmpty()) {
                appendLine("Lugar de nacimiento: ${document.placeOfBirth.joinToString(", ")}")
            }
            document.profession?.takeIf(String::isNotBlank)?.let {
                appendLine("Profesión: $it")
            }
            document.issuingAuthority?.takeIf(String::isNotBlank)?.let {
                appendLine("Autoridad emisora: $it")
            }
            document.dateOfIssue?.takeIf(String::isNotBlank)?.let {
                appendLine("Fecha de emisión: $it")
            }
        }
        binding.resultText.text = result.trim()
        binding.resultText.visibility = View.VISIBLE

        val verification = buildString {
            appendLine("Comprobaciones técnicas")
            appendLine("• Acceso al chip: ${document.accessProtocol}")
            appendLine("• LDS: ${document.ldsVersion ?: "no informado"}")
            appendLine("• Grupos presentes: ${document.dataGroups.joinToString { "DG$it" }}")
            appendLine("• Integridad de grupos leídos: ${verdict(document.hashIntegrityValid)}")
            appendLine("• Firma interna EF.SOD: ${verdict(document.sodSignatureValid)}")
            appendLine("• Confianza país/CSCA: NO CONFIGURADA")
            document.documentSigner?.let { appendLine("• Firmante del documento: $it") }
            if (document.warnings.isNotEmpty()) {
                appendLine()
                appendLine("Avisos:")
                document.warnings.forEach { appendLine("• $it") }
            }
            appendLine()
            append("Resultado: lectura técnica; aún no es una validación oficial de identidad.")
        }
        binding.verificationText.text = verification
        binding.verificationText.visibility = View.VISIBLE
        binding.tokenButton.visibility = View.VISIBLE
    }

    private fun showError(error: Throwable) {
        currentDocument = null
        val rawMessage = error.message.orEmpty()
        val message = when {
            rawMessage.contains("Tag was lost", ignoreCase = true) ->
                "Se perdió el contacto NFC. Mantén la cédula inmóvil y vuelve a acercarla."

            rawMessage.contains("BAC", ignoreCase = true) ||
                rawMessage.contains("Mutual authentication", ignoreCase = true) ->
                "Falló BAC. Revisa número de documento, nacimiento y vencimiento de la MRZ."

            rawMessage.contains("NFC", ignoreCase = true) ->
                rawMessage

            else ->
                "No fue posible leer la cédula: ${rawMessage.ifBlank { error.javaClass.simpleName }}"
        }
        binding.statusText.text = message.take(260)
        binding.statusText.setTextColor(ContextCompat.getColor(this, R.color.error))
    }

    private fun setBusy(busy: Boolean, message: String? = null) {
        binding.progress.visibility = if (busy) View.VISIBLE else View.GONE
        if (busy) {
            binding.progress.isIndeterminate = false
        } else {
            binding.progress.setProgressCompat(0, false)
        }
        binding.scanMrzButton.isEnabled = !busy
        binding.clearButton.isEnabled = !busy
        binding.tokenButton.isEnabled = !busy
        message?.let { binding.statusText.text = it }
        if (!busy) {
            binding.statusText.setTextColor(ContextCompat.getColor(this, R.color.navy))
        }
    }

    private fun updateReadingProgress(stage: String) {
        val progress = when {
            stage.contains("Abriendo", ignoreCase = true) -> 12
            stage.contains("acceso seguro", ignoreCase = true) -> 22
            stage.contains("BAC", ignoreCase = true) -> 30
            stage.contains("estructura", ignoreCase = true) -> 38
            stage.contains("DG1", ignoreCase = true) -> 45
            stage.contains("DG2", ignoreCase = true) -> 55
            stage.contains("DG7", ignoreCase = true) -> 64
            stage.contains("DG11", ignoreCase = true) -> 72
            stage.contains("DG12", ignoreCase = true) -> 78
            stage.contains("DG13", ignoreCase = true) -> 83
            stage.contains("DG15", ignoreCase = true) -> 88
            stage.contains("fotografía", ignoreCase = true) -> 93
            stage.contains("integridad", ignoreCase = true) -> 97
            else -> binding.progress.progress.coerceAtLeast(8)
        }
        binding.statusText.text = "$stage\nNo muevas la cédula."
        binding.progress.setProgressCompat(progress, true)
    }

    private fun generateToken() {
        val document = currentDocument ?: return
        runCatching { PseudonymousId.generate(document.tokenSubject) }
            .onSuccess { token ->
                binding.tokenText.text =
                    "Token local: ${token.take(24)}…\nNo se almacenó ni transmitió."
                binding.tokenText.visibility = View.VISIBLE
            }
            .onFailure {
                binding.tokenText.text = "No fue posible generar el token local."
                binding.tokenText.visibility = View.VISIBLE
            }
    }

    private fun clearSensitiveScreen() {
        currentDocument = null
        readyKey = null
        binding.documentNumberInput.text?.clear()
        binding.birthDateInput.text?.clear()
        binding.expiryDateInput.text?.clear()
        binding.consentCheck.isChecked = false
        binding.faceImage.setImageDrawable(null)
        binding.faceImage.visibility = View.GONE
        binding.resultText.text = ""
        binding.resultText.visibility = View.GONE
        binding.verificationText.text = ""
        binding.verificationText.visibility = View.GONE
        binding.tokenButton.visibility = View.GONE
        binding.tokenText.text = ""
        binding.tokenText.visibility = View.GONE
        binding.statusText.setTextColor(ContextCompat.getColor(this, R.color.navy))
        updateReadyState()
    }

    private fun verdict(value: Boolean?): String = when (value) {
        true -> "VÁLIDA"
        false -> "FALLÓ"
        null -> "NO COMPROBADA"
    }

    @Suppress("unused")
    private fun openNfcSettings() {
        startActivity(Intent(Settings.ACTION_NFC_SETTINGS))
    }

    override fun onDestroy() {
        binding.faceImage.setImageDrawable(null)
        currentDocument = null
        readyKey = null
        super.onDestroy()
    }

    companion object {
        private const val LOG_TAG = "CedulaNfc"
    }
}
