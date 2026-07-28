package cl.labi.cedulanfc.model

data class MrzAccessKey(
    val documentNumber: String,
    val dateOfBirth: String,
    val dateOfExpiry: String,
    val line1: String = "",
    val line2: String = "",
)
