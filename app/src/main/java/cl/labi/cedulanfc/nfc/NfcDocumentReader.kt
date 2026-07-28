package cl.labi.cedulanfc.nfc

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.nfc.Tag
import android.nfc.tech.IsoDep
import cl.labi.cedulanfc.model.IdentityDocument
import cl.labi.cedulanfc.model.MrzAccessKey
import com.gemalto.jp2.JP2Decoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.sf.scuba.smartcards.CardService
import org.jmrtd.BACKey
import org.jmrtd.PassportService
import org.jmrtd.lds.CardAccessFile
import org.jmrtd.lds.LDSFileUtil
import org.jmrtd.lds.PACEInfo
import org.jmrtd.lds.SODFile
import org.jmrtd.lds.icao.COMFile
import org.jmrtd.lds.icao.DG1File
import org.jmrtd.lds.icao.DG11File
import org.jmrtd.lds.icao.DG12File
import org.jmrtd.lds.icao.DG2File
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.security.Signature
import java.util.Arrays

class NfcDocumentReader(private val context: Context) {
    suspend fun read(
        tag: Tag,
        accessKey: MrzAccessKey,
        onProgress: (String) -> Unit = {},
    ): IdentityDocument = withContext(Dispatchers.IO) {
        val isoDep = IsoDep.get(tag)
            ?: error("La tarjeta detectada no ofrece el protocolo ISO-DEP.")
        isoDep.timeout = maxOf(isoDep.timeout, 20_000)

        val cardService = CardService.getInstance(isoDep)
        val service = PassportService(
            cardService,
            PassportService.NORMAL_MAX_TRANCEIVE_LENGTH,
            PassportService.NORMAL_MAX_TRANCEIVE_LENGTH,
            PassportService.DEFAULT_MAX_BLOCKSIZE,
            false,
            true,
        )
        val warnings = mutableListOf<String>()

        try {
            onProgress("Abriendo el chip…")
            service.open()
            val bacKey = BACKey(
                accessKey.documentNumber,
                accessKey.dateOfBirth,
                accessKey.dateOfExpiry,
            )

            onProgress("Negociando acceso seguro con el chip…")
            val paceSucceeded = tryPace(service, bacKey)
            service.sendSelectApplet(paceSucceeded)
            if (!paceSucceeded) {
                onProgress("Realizando Control de Acceso Básico (BAC)…")
                service.doBAC(bacKey)
            }
            val accessProtocol = if (paceSucceeded) "PACE" else "BAC"

            onProgress("Leyendo estructura LDS y grupos de datos…")
            val comBytes = readFile(service, PassportService.EF_COM)
            val com = COMFile(ByteArrayInputStream(comBytes))
            val dataGroups = com.tagList
                .map(LDSFileUtil::lookupDataGroupNumberByTag)
                .filter { it in 1..16 }
                .distinct()
                .sorted()

            val files = linkedMapOf<Int, ByteArray>()
            for (dataGroup in dataGroups.filter { it in GROUPS_READ_BY_PROTOTYPE }) {
                try {
                    onProgress("Leyendo DG$dataGroup…")
                    val fileId = LDSFileUtil.lookupFIDByDataGroupNumber(dataGroup)
                    files[dataGroup] = readFile(service, fileId)
                } catch (error: Exception) {
                    warnings += "DG$dataGroup no se pudo leer: ${safeMessage(error)}"
                }
            }

            val dg1Bytes = files[1] ?: error("El chip no entregó el grupo obligatorio DG1.")
            val mrz = DG1File(ByteArrayInputStream(dg1Bytes)).mrzInfo

            val dg11 = files[11]?.let {
                runCatching { DG11File(ByteArrayInputStream(it)) }
                    .onFailure { error ->
                        warnings += "DG11 no se pudo interpretar: ${safeMessage(error)}"
                    }
                    .getOrNull()
            }
            val dg12 = files[12]?.let {
                runCatching { DG12File(ByteArrayInputStream(it)) }
                    .onFailure { error ->
                        warnings += "DG12 no se pudo interpretar: ${safeMessage(error)}"
                    }
                    .getOrNull()
            }

            val portrait = files[2]?.let { bytes ->
                onProgress("Decodificando la fotografía DG2…")
                runCatching { decodePortrait(bytes) }
                    .onFailure { error ->
                        warnings += "La fotografía DG2 no se pudo decodificar: ${safeMessage(error)}"
                    }
                    .getOrNull()
            }

            onProgress("Comprobando integridad criptográfica…")
            val sod = runCatching {
                SODFile(ByteArrayInputStream(readFile(service, PassportService.EF_SOD)))
            }.onFailure { error ->
                warnings += "EF.SOD no se pudo leer: ${safeMessage(error)}"
            }.getOrNull()

            val hashIntegrity = sod?.let { verifyReadGroupHashes(it, files, warnings) }
            val sodSignature = sod?.let { verifySodSignature(it, warnings) }
            val signer = sod?.docSigningCertificate?.subjectX500Principal?.name

            val personalNumber = firstUseful(
                dg11?.personalNumber,
                mrz.optionalData2,
                mrz.personalNumber,
                mrz.optionalData1,
            )?.trimEnd('<')

            IdentityDocument(
                documentNumber = mrz.documentNumber.trimEnd('<'),
                holderName = humanizeMrz(mrz.nameOfHolder),
                primaryIdentifier = humanizeMrz(mrz.primaryIdentifier),
                secondaryIdentifier = humanizeMrz(mrz.secondaryIdentifier),
                nationality = mrz.nationality,
                sex = mrz.gender.toString(),
                dateOfBirth = mrz.dateOfBirth,
                dateOfExpiry = mrz.dateOfExpiry,
                personalNumber = personalNumber,
                fullDateOfBirth = dg11?.fullDateOfBirth,
                placeOfBirth = dg11?.placeOfBirth.orEmpty().map(::humanizeMrz),
                profession = dg11?.profession?.let(::humanizeMrz),
                issuingAuthority = dg12?.issuingAuthority?.let(::humanizeMrz),
                dateOfIssue = dg12?.dateOfIssue,
                ldsVersion = com.ldsVersion,
                unicodeVersion = com.unicodeVersion,
                dataGroups = dataGroups,
                portrait = portrait,
                accessProtocol = accessProtocol,
                hashIntegrityValid = hashIntegrity,
                sodSignatureValid = sodSignature,
                documentSigner = signer,
                warnings = warnings,
            )
        } finally {
            runCatching { service.close() }
            runCatching { isoDep.close() }
        }
    }

    private fun tryPace(service: PassportService, key: BACKey): Boolean {
        return try {
            val cardAccess = CardAccessFile(
                service.getInputStream(
                    PassportService.EF_CARD_ACCESS,
                    PassportService.DEFAULT_MAX_BLOCKSIZE,
                ),
            )
            val paceInfos = cardAccess.securityInfos.filterIsInstance<PACEInfo>()
            for (paceInfo in paceInfos) {
                try {
                    service.doPACE(
                        key,
                        paceInfo.objectIdentifier,
                        PACEInfo.toParameterSpec(paceInfo.parameterId),
                        paceInfo.parameterId,
                    )
                    return true
                } catch (_: Exception) {
                    // The next advertised PACE suite may still be supported.
                }
            }
            false
        } catch (_: Exception) {
            false
        }
    }

    private fun readFile(service: PassportService, fileId: Short): ByteArray {
        return service.getInputStream(fileId, PassportService.DEFAULT_MAX_BLOCKSIZE).use {
            it.readBytes()
        }
    }

    private suspend fun decodePortrait(dg2Bytes: ByteArray): Bitmap? {
        val dg2 = DG2File(ByteArrayInputStream(dg2Bytes))
        val imageInfo = dg2.faceInfos
            .asSequence()
            .flatMap { it.faceImageInfos.asSequence() }
            .firstOrNull()
            ?: return null
        val imageBytes = imageInfo.imageInputStream.use { it.readBytes() }
        val mimeType = imageInfo.mimeType.lowercase()

        return when {
            mimeType.contains("jp2") || mimeType.contains("jpeg2000") ->
                JP2Decoder(imageBytes).decode()

            else -> BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
        }
    }

    private fun verifyReadGroupHashes(
        sod: SODFile,
        files: Map<Int, ByteArray>,
        warnings: MutableList<String>,
    ): Boolean? {
        if (files.isEmpty()) return null
        val expectedHashes = sod.dataGroupHashes
        val digest = MessageDigest.getInstance(sod.digestAlgorithm)
        var compared = 0

        for ((dataGroup, bytes) in files) {
            val expected = expectedHashes[dataGroup]
            if (expected == null) {
                warnings += "EF.SOD no contiene hash para DG$dataGroup."
                return false
            }
            compared++
            if (!Arrays.equals(expected, digest.digest(bytes))) {
                warnings += "El hash de DG$dataGroup no coincide con EF.SOD."
                return false
            }
        }
        return if (compared > 0) true else null
    }

    private fun verifySodSignature(
        sod: SODFile,
        warnings: MutableList<String>,
    ): Boolean? {
        val certificate = sod.docSigningCertificate ?: return null
        return try {
            val verifier = Signature.getInstance(sod.digestEncryptionAlgorithm)
            verifier.initVerify(certificate.publicKey)
            sod.digestEncryptionAlgorithmParams?.let(verifier::setParameter)
            verifier.update(sod.eContent)
            verifier.verify(sod.encryptedDigest).also { valid ->
                if (!valid) warnings += "La firma interna de EF.SOD no es válida."
            }
        } catch (error: Exception) {
            warnings += "No se pudo comprobar la firma EF.SOD: ${safeMessage(error)}"
            null
        }
    }

    private fun firstUseful(vararg values: String?): String? {
        return values.firstOrNull { !it.isNullOrBlank() && it.any(Char::isLetterOrDigit) }
    }

    private fun humanizeMrz(value: String): String {
        return value
            .replace("<<", ", ")
            .replace('<', ' ')
            .replace(Regex("\\s+"), " ")
            .trim(' ', ',')
    }

    private fun safeMessage(error: Throwable): String {
        val message = error.message.orEmpty()
        return when {
            message.contains("Tag was lost", ignoreCase = true) -> "se perdió contacto NFC"
            message.contains("BAC", ignoreCase = true) -> "falló el acceso BAC"
            message.isBlank() -> error.javaClass.simpleName
            else -> message.take(120)
        }
    }

    private companion object {
        val GROUPS_READ_BY_PROTOTYPE = setOf(1, 2, 7, 11, 12, 13, 15)
    }
}
