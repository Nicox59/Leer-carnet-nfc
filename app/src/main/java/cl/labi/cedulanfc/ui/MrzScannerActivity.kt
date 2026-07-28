package cl.labi.cedulanfc.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import cl.labi.cedulanfc.databinding.ActivityMrzScannerBinding
import cl.labi.cedulanfc.mrz.Td1MrzParser
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class MrzScannerActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMrzScannerBinding
    private lateinit var analysisExecutor: ExecutorService
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val frameInProgress = AtomicBoolean(false)
    private val completed = AtomicBoolean(false)

    private val requestCamera =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                startCamera()
            } else {
                Toast.makeText(
                    this,
                    "La cámara es necesaria para escanear la MRZ. Puedes ingresar los datos manualmente.",
                    Toast.LENGTH_LONG,
                ).show()
                finish()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMrzScannerBinding.inflate(layoutInflater)
        setContentView(binding.root)
        analysisExecutor = Executors.newSingleThreadExecutor()

        binding.cancelButton.setOnClickListener { finish() }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            requestCamera.launch(Manifest.permission.CAMERA)
        }
    }

    private fun startCamera() {
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener(
            {
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = binding.previewView.surfaceProvider
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { useCase ->
                        useCase.setAnalyzer(analysisExecutor, ::analyzeFrame)
                    }

                try {
                    provider.unbindAll()
                    provider.bindToLifecycle(
                        this,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis,
                    )
                } catch (_: Exception) {
                    binding.scannerStatus.text =
                        "No fue posible iniciar la cámara. Usa el ingreso manual."
                }
            },
            ContextCompat.getMainExecutor(this),
        )
    }

    @androidx.annotation.OptIn(ExperimentalGetImage::class)
    private fun analyzeFrame(proxy: androidx.camera.core.ImageProxy) {
        if (completed.get() || !frameInProgress.compareAndSet(false, true)) {
            proxy.close()
            return
        }

        val mediaImage = proxy.image
        if (mediaImage == null) {
            frameInProgress.set(false)
            proxy.close()
            return
        }

        val input = InputImage.fromMediaImage(mediaImage, proxy.imageInfo.rotationDegrees)
        recognizer.process(input)
            .addOnSuccessListener { text ->
                val key = Td1MrzParser.parse(text.text)
                if (key != null && completed.compareAndSet(false, true)) {
                    val result = Intent()
                        .putExtra(EXTRA_DOCUMENT_NUMBER, key.documentNumber)
                        .putExtra(EXTRA_DATE_OF_BIRTH, key.dateOfBirth)
                        .putExtra(EXTRA_DATE_OF_EXPIRY, key.dateOfExpiry)
                    setResult(RESULT_OK, result)
                    finish()
                }
            }
            .addOnCompleteListener {
                frameInProgress.set(false)
                proxy.close()
            }
    }

    override fun onDestroy() {
        recognizer.close()
        analysisExecutor.shutdown()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_DOCUMENT_NUMBER = "document_number"
        const val EXTRA_DATE_OF_BIRTH = "date_of_birth"
        const val EXTRA_DATE_OF_EXPIRY = "date_of_expiry"
    }
}
