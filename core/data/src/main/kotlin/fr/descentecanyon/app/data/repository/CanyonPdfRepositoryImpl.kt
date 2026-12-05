package fr.descentecanyon.app.data.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import fr.descentecanyon.app.data.local.user.dao.CanyonPdfDao
import fr.descentecanyon.app.data.local.user.entity.CanyonPdfEntity
import fr.descentecanyon.app.domain.model.CanyonPdf
import fr.descentecanyon.app.domain.repository.CanyonPdfRepository
import fr.descentecanyon.app.security.InstallationIdManager
import fr.descentecanyon.app.security.SignatureUtils
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Singleton
class CanyonPdfRepositoryImpl @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val canyonPdfDao: CanyonPdfDao,
) : CanyonPdfRepository {

    private val baseUrl = "https://descente-canyon-app.vercel.app"

    override fun getCurrentInstallationId(): String = InstallationIdManager.getInstallationId(context)

    override fun getPdfsForCanyon(canyonId: Int): Flow<List<CanyonPdf>> =
        canyonPdfDao.getPdfsForCanyon(canyonId).map { entities -> entities.map { it.toDomain() } }

    override suspend fun syncPdfsForCanyon(canyonId: Int): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val path = "/api/canyons/$canyonId/pdfs"
            val authHeader = SignatureUtils.generateHmacAuthHeader(context, path)
            val url = URL("$baseUrl$path")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                setRequestProperty("X-App-Auth", authHeader)
                readTimeout = 15000
                connectTimeout = 15000
            }

            if (conn.responseCode == 200) {
                val jsonStr = conn.inputStream.bufferedReader().use { it.readText() }
                val jsonObj = JSONObject(jsonStr)
                val pdfsArray = jsonObj.getJSONArray("pdfs")

                val remotePdfs = mutableListOf<CanyonPdfEntity>()
                for (i in 0 until pdfsArray.length()) {
                    val item = pdfsArray.getJSONObject(i)
                    val serverPdfId = item.getString("id")
                    val fileName = item.getString("fileName")
                    val fileSize = item.getLong("fileSize")
                    val blobUrl = item.getString("blobUrl")
                    val uploadedAt = item.getLong("uploadedAt")
                    val mimeType = item.optString("mimeType", "application/octet-stream")
                    val uploaderId = item.optString("uploaderId", "").ifBlank { null }

                    val existingLocal = canyonPdfDao.getPdfByServerId(serverPdfId)
                    val existingLocalPath = existingLocal?.localPath?.takeIf { File(it).exists() }
                    remotePdfs.add(
                        CanyonPdfEntity(
                            id = existingLocal?.id ?: 0,
                            serverPdfId = serverPdfId,
                            canyonId = canyonId,
                            fileName = fileName,
                            fileSize = fileSize,
                            localPath = existingLocalPath,
                            remoteUrl = blobUrl,
                            uploadedAt = uploadedAt,
                            mimeType = mimeType,
                            isDownloaded = existingLocalPath != null,
                            uploaderId = uploaderId ?: existingLocal?.uploaderId,
                        ),
                    )
                }

                val localPdfs = canyonPdfDao.getPdfsForCanyonSync(canyonId)
                val remoteServerIds = remotePdfs.map { it.serverPdfId }.toSet()

                for (localPdf in localPdfs) {
                    if (localPdf.serverPdfId !in remoteServerIds) {
                        localPdf.localPath?.let { localPath ->
                            val file = File(localPath)
                            if (file.exists()) file.delete()
                        }
                        canyonPdfDao.deletePdfByServerId(localPdf.serverPdfId)
                    }
                }

                canyonPdfDao.insertOrUpdatePdfs(remotePdfs)
                Result.success(Unit)
            } else {
                Result.failure(Exception("HTTP Error ${conn.responseCode}"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun uploadPdf(canyonId: Int, fileUriString: String, fileName: String, fileSize: Long): Result<CanyonPdf> =
        withContext(Dispatchers.IO) {
            val maxSizeBytes = MAX_FILE_SIZE_BYTES
            if (fileSize > maxSizeBytes) {
                return@withContext Result.failure(IllegalArgumentException("LIMIT_EXCEEDED_100MB"))
            }

            try {
                val fileUri = fileUriString.toUri()
                val myInstallationId = InstallationIdManager.getInstallationId(context)
                val mimeType = resolveMimeType(fileUri, fileName)

                // 1. Request direct Vercel Blob upload token
                val tokenPath = "/api/canyons/$canyonId/pdfs/upload-token"
                val tokenAuth = SignatureUtils.generateHmacAuthHeader(context, tokenPath)
                val tokenConn = (URL("$baseUrl$tokenPath").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    setRequestProperty("X-App-Auth", tokenAuth)
                    setRequestProperty("Content-Type", "application/json")
                }

                val tokenPayload = JSONObject().apply {
                    put("fileName", fileName)
                    put("contentType", mimeType)
                }.toString()

                tokenConn.outputStream.use { os ->
                    os.write(tokenPayload.toByteArray())
                    os.flush()
                }

                if (tokenConn.responseCode != 200) {
                    val err = tokenConn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                    return@withContext Result.failure(Exception("Token fetch failed: ${tokenConn.responseCode} $err"))
                }

                val tokenResponse = JSONObject(tokenConn.inputStream.bufferedReader().use { it.readText() })
                val clientToken = tokenResponse.getString("clientToken")
                val blobUrl = tokenResponse.getString("uploadUrl")
                val pdfId = tokenResponse.getString("pdfId")

                // 2. Direct upload to Vercel Blob (bypasses 4.5MB serverless payload limit)
                val uploadConn = (URL(blobUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "PUT"
                    doOutput = true
                    setRequestProperty("Authorization", "Bearer $clientToken")
                    setRequestProperty("x-api-version", "7")
                    setRequestProperty("Content-Type", mimeType)
                }

                uploadConn.outputStream.use { os ->
                    context.contentResolver.openInputStream(fileUri)?.use { isStream ->
                        isStream.copyTo(os)
                    }
                }

                if (uploadConn.responseCode != 200) {
                    return@withContext Result.failure(Exception("Blob upload failed: ${uploadConn.responseCode}"))
                }

                val uploadResult = JSONObject(uploadConn.inputStream.bufferedReader().use { it.readText() })
                val finalBlobUrl = uploadResult.getString("url")

                // 3. Persist metadata in backend Postgres database
                val savePath = "/api/canyons/$canyonId/pdfs"
                val saveAuth = SignatureUtils.generateHmacAuthHeader(context, savePath)
                val saveConn = (URL("$baseUrl$savePath").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    setRequestProperty("X-App-Auth", saveAuth)
                    setRequestProperty("Content-Type", "application/json")
                }

                val savePayload = JSONObject().apply {
                    put("id", pdfId)
                    put("blobUrl", finalBlobUrl)
                    put("fileName", fileName)
                    put("fileSize", fileSize)
                    put("mimeType", mimeType)
                    put("uploaderId", myInstallationId)
                }.toString()

                saveConn.outputStream.use { os ->
                    os.write(savePayload.toByteArray())
                    os.flush()
                }

                if (saveConn.responseCode in 200..201) {
                    val jsonStr = saveConn.inputStream.bufferedReader().use { it.readText() }
                    val item = JSONObject(jsonStr).getJSONObject("pdf")
                    val serverPdfId = item.getString("id")
                    val remoteUrl = item.getString("blobUrl")
                    val uploadedAt = item.getLong("uploadedAt")
                    val savedMimeType = item.optString("mimeType", mimeType)
                    val savedUploaderId = item.optString("uploaderId", myInstallationId)

                    val entity = CanyonPdfEntity(
                        serverPdfId = serverPdfId,
                        canyonId = canyonId,
                        fileName = fileName,
                        fileSize = fileSize,
                        localPath = null,
                        remoteUrl = remoteUrl,
                        uploadedAt = uploadedAt,
                        mimeType = savedMimeType,
                        isDownloaded = false,
                        uploaderId = savedUploaderId,
                    )

                    val generatedId = canyonPdfDao.insertOrUpdatePdf(entity)
                    Result.success(entity.copy(id = generatedId).toDomain())
                } else {
                    val err = saveConn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                    Result.failure(Exception("HTTP save error ${saveConn.responseCode}: $err"))
                }
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    override suspend fun downloadPdfFile(pdf: CanyonPdf): Result<String> = withContext(Dispatchers.IO) {
        try {
            val extension = pdf.fileName.substringAfterLast('.', "").ifBlank { "bin" }
            val pdfsDir = File(context.filesDir, "pdfs/${pdf.canyonId}").apply { mkdirs() }
            val localFile = File(pdfsDir, "${pdf.serverPdfId}.$extension")

            val url = URL(pdf.remoteUrl)
            val conn = (url.openConnection() as HttpURLConnection).apply {
                readTimeout = 30000
                connectTimeout = 15000
            }

            if (conn.responseCode == 200) {
                conn.inputStream.use { input ->
                    FileOutputStream(localFile).use { output ->
                        input.copyTo(output)
                    }
                }
                canyonPdfDao.updateDownloadState(pdf.serverPdfId, isDownloaded = true, localPath = localFile.absolutePath)
                Result.success(localFile.absolutePath)
            } else {
                val err = conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                Result.failure(Exception("HTTP Download Error ${conn.responseCode}: $err"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun deletePdf(pdf: CanyonPdf): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val path = "/api/pdfs/${pdf.serverPdfId}"
            val authHeader = SignatureUtils.generateHmacAuthHeader(context, path)
            val url = URL("$baseUrl$path")

            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "DELETE"
                setRequestProperty("X-App-Auth", authHeader)
                readTimeout = 15000
                connectTimeout = 15000
            }

            if (conn.responseCode in 200..204) {
                pdf.localPath?.let { pathStr ->
                    val localFile = File(pathStr)
                    if (localFile.exists()) {
                        localFile.delete()
                    }
                }
                canyonPdfDao.deletePdfByServerId(pdf.serverPdfId)
                Result.success(Unit)
            } else {
                val err = conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                Result.failure(Exception("HTTP Delete Error ${conn.responseCode}: $err"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override fun openPdfWithExternalApp(pdf: CanyonPdf): Result<Unit> = try {
        val pathStr = pdf.localPath ?: return Result.failure(IllegalStateException("File not downloaded locally"))
        val localFile = File(pathStr)
        if (!localFile.exists()) {
            return Result.failure(IllegalStateException("File missing on device"))
        }

        val authority = "${context.packageName}.fileprovider"
        val uri: Uri = FileProvider.getUriForFile(context, authority, localFile)
        val targetMimeType = resolveExternalMimeType(pdf.mimeType, pdf.fileName)

        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, targetMimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val chooserIntent = Intent.createChooser(intent, pdf.fileName).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        context.startActivity(chooserIntent)
        Result.success(Unit)
    } catch (e: Exception) {
        Result.failure(e)
    }

    private fun resolveMimeType(fileUri: Uri, fileName: String): String {
        val resolverType = context.contentResolver.getType(fileUri)?.takeIf { it.isNotBlank() }
        if (resolverType != null && resolverType != "application/octet-stream") return resolverType
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when (ext) {
            "gpx" -> "application/gpx+xml"
            "pdf" -> "application/pdf"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: resolverType ?: "application/octet-stream"
        }
    }

    private fun resolveExternalMimeType(mimeType: String, fileName: String): String {
        if (mimeType.isNotBlank() && mimeType != "application/octet-stream") return mimeType
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when (ext) {
            "gpx" -> "application/gpx+xml"
            "pdf" -> "application/pdf"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
        }
    }

    private fun CanyonPdfEntity.toDomain(): CanyonPdf = CanyonPdf(
        id = id,
        serverPdfId = serverPdfId,
        canyonId = canyonId,
        fileName = fileName,
        fileSize = fileSize,
        localPath = localPath,
        remoteUrl = remoteUrl,
        uploadedAt = uploadedAt,
        mimeType = mimeType,
        isDownloaded = isDownloaded,
        uploaderId = uploaderId,
    )

    private companion object {
        const val MAX_FILE_SIZE_BYTES = 100L * 1024L * 1024L
    }
}
