package fr.descentecanyon.app.data.repository

import androidx.room.withTransaction
import fr.descentecanyon.app.data.local.catalog.dao.CanyonDao
import fr.descentecanyon.app.data.local.user.UserDatabase
import fr.descentecanyon.app.data.local.user.dao.FavoriteDao
import fr.descentecanyon.app.data.local.user.dao.FavoriteFolderDao
import fr.descentecanyon.app.data.local.user.entity.CanyonFavoriteFolderCrossRef
import fr.descentecanyon.app.data.local.user.entity.FavoriteEntity
import fr.descentecanyon.app.data.local.user.entity.FavoriteFolderEntity
import fr.descentecanyon.app.data.mapper.toSummary
import fr.descentecanyon.app.domain.model.CanyonSummary
import fr.descentecanyon.app.domain.model.FavoriteFolder
import fr.descentecanyon.app.domain.repository.FavoritesRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** Favorites are user data (user database) pointing to canyons of the catalog database. */
@Singleton
class FavoritesRepositoryImpl @Inject constructor(
    private val userDatabase: UserDatabase,
    private val favoriteDao: FavoriteDao,
    private val favoriteFolderDao: FavoriteFolderDao,
    private val canyonDao: CanyonDao,
) : FavoritesRepository {

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun getFavorites(): Flow<List<CanyonSummary>> = favoriteDao.observeIds().flatMapLatest { ids ->
        if (ids.isEmpty()) {
            flowOf(emptyList())
        } else {
            // Canyons removed from a newer catalog are skipped; most recently added first.
            canyonDao.observeByIds(ids).map { entities ->
                val byId = entities.associateBy { it.id }
                ids.mapNotNull { id -> byId[id]?.toSummary() }
            }
        }
    }

    override fun observeFavoriteIds(): Flow<Set<Int>> = favoriteDao.observeIds().map { it.toSet() }

    override suspend fun addFavorite(canyonId: Int) {
        favoriteDao.insert(FavoriteEntity(canyonId = canyonId))
    }

    override suspend fun removeFavorite(canyonId: Int) {
        userDatabase.withTransaction {
            favoriteDao.delete(canyonId)
            favoriteFolderDao.removeAllFoldersForCanyon(canyonId)
        }
    }

    override fun isFavorite(canyonId: Int): Flow<Boolean> = favoriteDao.observeIsFavorite(canyonId)

    override fun getFolders(): Flow<List<FavoriteFolder>> = combine(
        favoriteFolderDao.getAllFolders(),
        favoriteFolderDao.getAllCrossRefs(),
        favoriteDao.observeIds(),
    ) { folders, crossRefs, favoriteIds ->
        val favSet = favoriteIds.toSet()
        val countMap = crossRefs.filter { it.canyonId in favSet }.groupingBy { it.folderId }.eachCount()
        folders.map { entity ->
            FavoriteFolder(
                id = entity.id,
                name = entity.name,
                canyonCount = countMap[entity.id] ?: 0,
                createdAt = entity.createdAt,
            )
        }
    }

    override suspend fun createFolder(name: String): Long = favoriteFolderDao.insertFolder(
        FavoriteFolderEntity(
            name = name.trim(),
            createdAt = System.currentTimeMillis(),
        ),
    )

    override suspend fun deleteFolder(folderId: Int) {
        userDatabase.withTransaction {
            favoriteFolderDao.deleteFolderCrossRefs(folderId)
            favoriteFolderDao.deleteFolder(folderId)
        }
    }

    override suspend fun addCanyonToFolder(canyonId: Int, folderId: Int) {
        favoriteFolderDao.addCanyonToFolder(
            CanyonFavoriteFolderCrossRef(canyonId = canyonId, folderId = folderId),
        )
    }

    override suspend fun removeCanyonFromFolder(canyonId: Int, folderId: Int) {
        favoriteFolderDao.removeCanyonFromFolder(canyonId = canyonId, folderId = folderId)
    }

    override fun getFolderIdsForCanyon(canyonId: Int): Flow<List<Int>> = favoriteFolderDao.getFolderIdsForCanyon(canyonId)

    override fun getCanyonIdsForFolder(folderId: Int): Flow<List<Int>> = favoriteFolderDao.getCanyonIdsForFolder(folderId)

    override fun getAllCanyonFolderMap(): Flow<Map<Int, Set<Int>>> = favoriteFolderDao.getAllCrossRefs().map { crossRefs ->
        val map = mutableMapOf<Int, MutableSet<Int>>()
        crossRefs.forEach { ref ->
            map.getOrPut(ref.canyonId) { mutableSetOf() }.add(ref.folderId)
        }
        map.mapValues { it.value.toSet() }
    }
}
