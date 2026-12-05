package fr.descentecanyon.app.domain.repository

import fr.descentecanyon.app.domain.model.AppUpdateInfo

interface AppUpdateRepository {
    suspend fun checkForUpdate(): Result<AppUpdateInfo?>
    suspend fun downloadAndInstallApk(updateInfo: AppUpdateInfo, onProgress: (Float) -> Unit): Result<Unit>
}
