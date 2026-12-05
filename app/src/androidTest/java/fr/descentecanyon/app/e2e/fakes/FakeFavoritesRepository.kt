package fr.descentecanyon.app.e2e.fakes

import fr.descentecanyon.app.domain.model.CanyonSummary
import fr.descentecanyon.app.domain.model.FavoriteFolder
import fr.descentecanyon.app.domain.repository.FavoritesRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

@Singleton
class FakeFavoritesRepository @Inject constructor() : FavoritesRepository {
    private val folders = MutableStateFlow<List<FavoriteFolder>>(emptyList())
    private val folderMap = MutableStateFlow<Map<Int, Set<Int>>>(emptyMap())
    private var nextFolderId = 1

    override fun getFavorites(): Flow<List<CanyonSummary>> = E2eFixtureState.favoriteIds.map { E2eFixtureState.favorites() }

    override fun observeFavoriteIds(): Flow<Set<Int>> = E2eFixtureState.favoriteIds

    override suspend fun addFavorite(canyonId: Int) {
        E2eFixtureState.favoriteIds.value = E2eFixtureState.favoriteIds.value + canyonId
    }

    override suspend fun removeFavorite(canyonId: Int) {
        E2eFixtureState.favoriteIds.value = E2eFixtureState.favoriteIds.value - canyonId
        folderMap.value = folderMap.value - canyonId
    }

    override fun isFavorite(canyonId: Int): Flow<Boolean> = E2eFixtureState.favoriteIds.map { it.contains(canyonId) }

    override fun getFolders(): Flow<List<FavoriteFolder>> = combine(folders, folderMap) { list, map ->
        list.map { folder ->
            folder.copy(canyonCount = map.values.count { folder.id in it })
        }
    }

    override suspend fun createFolder(name: String): Long {
        val id = nextFolderId++
        folders.value = folders.value + FavoriteFolder(id = id, name = name.trim())
        return id.toLong()
    }

    override suspend fun deleteFolder(folderId: Int) {
        folders.value = folders.value.filterNot { it.id == folderId }
        folderMap.value = folderMap.value.mapValues { (_, set) -> set - folderId }.filterValues { it.isNotEmpty() }
    }

    override suspend fun addCanyonToFolder(canyonId: Int, folderId: Int) {
        val current = folderMap.value[canyonId].orEmpty()
        folderMap.value = folderMap.value + (canyonId to (current + folderId))
    }

    override suspend fun removeCanyonFromFolder(canyonId: Int, folderId: Int) {
        val updated = folderMap.value[canyonId].orEmpty() - folderId
        folderMap.value = if (updated.isEmpty()) folderMap.value - canyonId else folderMap.value + (canyonId to updated)
    }

    override fun getFolderIdsForCanyon(canyonId: Int): Flow<List<Int>> = folderMap.map { it[canyonId].orEmpty().toList() }

    override fun getCanyonIdsForFolder(folderId: Int): Flow<List<Int>> = folderMap.map { map ->
        map.filterValues { folderId in it }.keys.toList()
    }

    override fun getAllCanyonFolderMap(): Flow<Map<Int, Set<Int>>> = folderMap
}
