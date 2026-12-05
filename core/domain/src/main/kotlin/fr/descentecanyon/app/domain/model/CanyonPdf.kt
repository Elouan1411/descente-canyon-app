package fr.descentecanyon.app.domain.model

data class CanyonPdf(
    val id: Long = 0,
    val serverPdfId: String,
    val canyonId: Int,
    val fileName: String,
    val fileSize: Long,
    val localPath: String?,
    val remoteUrl: String,
    val uploadedAt: Long,
    val mimeType: String = "application/octet-stream",
    val isDownloaded: Boolean = false,
    val uploaderId: String? = null,
)
