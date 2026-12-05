package fr.descentecanyon.app.domain.repository

import fr.descentecanyon.app.domain.model.CanyonPdf
import kotlinx.coroutines.flow.Flow

interface CanyonPdfRepository {
    fun getCurrentInstallationId(): String
    fun getPdfsForCanyon(canyonId: Int): Flow<List<CanyonPdf>>
    suspend fun syncPdfsForCanyon(canyonId: Int): Result<Unit>
    suspend fun uploadPdf(canyonId: Int, fileUriString: String, fileName: String, fileSize: Long): Result<CanyonPdf>
    suspend fun downloadPdfFile(pdf: CanyonPdf): Result<String>
    suspend fun deletePdf(pdf: CanyonPdf): Result<Unit>
    fun openPdfWithExternalApp(pdf: CanyonPdf): Result<Unit>
}
