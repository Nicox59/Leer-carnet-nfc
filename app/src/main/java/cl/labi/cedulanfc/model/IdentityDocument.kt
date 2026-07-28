package cl.labi.cedulanfc.model

import android.graphics.Bitmap

data class IdentityDocument(
    val documentNumber: String,
    val holderName: String,
    val primaryIdentifier: String,
    val secondaryIdentifier: String,
    val nationality: String,
    val sex: String,
    val dateOfBirth: String,
    val dateOfExpiry: String,
    val personalNumber: String?,
    val fullDateOfBirth: String?,
    val placeOfBirth: List<String>,
    val profession: String?,
    val issuingAuthority: String?,
    val dateOfIssue: String?,
    val ldsVersion: String?,
    val unicodeVersion: String?,
    val dataGroups: List<Int>,
    val portrait: Bitmap?,
    val accessProtocol: String,
    val hashIntegrityValid: Boolean?,
    val sodSignatureValid: Boolean?,
    val documentSigner: String?,
    val countryTrustConfigured: Boolean = false,
    val warnings: List<String> = emptyList(),
) {
    val tokenSubject: String
        get() = personalNumber?.takeIf { it.isNotBlank() } ?: documentNumber
}
