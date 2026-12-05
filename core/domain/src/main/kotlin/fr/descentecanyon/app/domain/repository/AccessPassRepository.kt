package fr.descentecanyon.app.domain.repository

interface AccessPassRepository {
    fun isAppUnlocked(): Boolean
    suspend fun verifyAndUnlockApp(password: String): Result<Unit>
}
