package fr.descentecanyon.app.ui.favorites

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.descentecanyon.app.core.ui.R
import fr.descentecanyon.app.domain.error.suspendRunCatching
import fr.descentecanyon.app.domain.model.CanyonSummary
import fr.descentecanyon.app.domain.model.DailyDebitPrediction
import fr.descentecanyon.app.domain.model.FavoriteFolder
import fr.descentecanyon.app.domain.model.SharedContent
import fr.descentecanyon.app.domain.repository.DebitPredictionRepository
import fr.descentecanyon.app.domain.repository.DebitRepository
import fr.descentecanyon.app.domain.repository.FavoritesRepository
import fr.descentecanyon.app.domain.repository.LogbookRepository
import fr.descentecanyon.app.domain.repository.ShareRepository
import fr.descentecanyon.app.ui.common.UiText
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Order of the favorites list. */
enum class FavoritesSort {
    /** Most recently added first, as stored. */
    ADDED,
    NAME,

    /** Freshest flow report first: which favorites run now. */
    LATEST_REPORT,
}

internal fun List<CanyonSummary>.sortedFor(sort: FavoritesSort): List<CanyonSummary> = when (sort) {
    FavoritesSort.ADDED -> this

    FavoritesSort.NAME -> sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.nom })

    FavoritesSort.LATEST_REPORT -> sortedWith(
        compareByDescending<CanyonSummary, java.time.LocalDate?>(nullsFirst()) {
            it.dernierDebitDate
        },
    )
}

data class FavoritesUiState(
    /** Favorites shown after folder, to-do, and sort filters. */
    val favorites: List<CanyonSummary> = emptyList(),
    val sort: FavoritesSort = FavoritesSort.ADDED,
    /** Favorites already in the logbook. */
    val descendedIds: Set<Int> = emptySet(),
    /** Only the favorites never descended: the canyons still to do. */
    val toDoOnly: Boolean = false,
    /** Custom favorite folders created locally. */
    val folders: List<FavoriteFolder> = emptyList(),
    val selectedFolderId: Int? = null,
    val canyonFolderMap: Map<Int, Set<Int>> = emptyMap(),
    /** How many favorites there are in all, whatever the filter. */
    val totalCount: Int = 0,
    val isLoading: Boolean = false,
    val error: UiText? = null,
    /** Favorite just removed by the user, offered for undo. */
    val removedFavorite: CanyonSummary? = null,
    /** Today's flow estimate of the favorites, as they are computed. */
    val estimates: Map<Int, DailyDebitPrediction> = emptyMap(),
    /** The list can be shared by a short link (the app's server offers them). */
    val canShareList: Boolean = false,
    val isSharingList: Boolean = false,
    /** The link of the list shown, made: the screen sends it, then says it is handled. */
    val sharedListUrl: String? = null,
    /** The link could not be made (no network, server). */
    val shareListFailed: Boolean = false,
)

@HiltViewModel
class FavoritesViewModel @Inject constructor(
    private val favoritesRepository: FavoritesRepository,
    private val debitRepository: DebitRepository,
    private val logbookRepository: LogbookRepository,
    private val debitPredictionRepository: DebitPredictionRepository,
    private val shareRepository: ShareRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(FavoritesUiState())
    val uiState: StateFlow<FavoritesUiState> = _uiState.asStateFlow()
    private var unsorted: List<CanyonSummary> = emptyList()
    private var removedFavoriteFolders: Set<Int> = emptySet()

    init {
        loadFavorites()
        observeFolders()
        observeEstimates()
        viewModelScope.launch {
            shareRepository.observeAvailable().collect { available -> _uiState.update { it.copy(canShareList = available) } }
        }
        viewModelScope.launch {
            logbookRepository.observeDescendedCanyonIds().collect { ids ->
                _uiState.update { it.copy(descendedIds = ids).withShownFavorites() }
            }
        }
    }

    /** A short link of the favorites shown (the filter and order on screen), for a stage, a club, a friend. */
    fun shareList() {
        val state = _uiState.value
        val ids = state.favorites.map { it.id }
        if (ids.isEmpty() || state.isSharingList) return
        val folderTitle = state.selectedFolderId?.let { id -> state.folders.firstOrNull { it.id == id }?.name }.orEmpty()
        _uiState.update { it.copy(isSharingList = true, shareListFailed = false) }
        viewModelScope.launch {
            val published = shareRepository.publish(SharedContent.CanyonList(title = folderTitle, canyonIds = ids)).getOrNull()
            _uiState.update { it.copy(isSharingList = false, sharedListUrl = published?.url, shareListFailed = published == null) }
        }
    }

    fun sharedListHandled() = _uiState.update { it.copy(sharedListUrl = null, shareListFailed = false) }

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun loadFavorites() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            favoritesRepository.getFavorites()
                .flatMapLatest { favorites ->
                    // Last report known on the device: tells at a glance which favorites run.
                    debitRepository.observeLatestKnownDebits(favorites.map { it.id }.toSet()).map { latest ->
                        favorites.map { canyon ->
                            latest[canyon.id]?.let { debit -> canyon.copy(dernierDebit = debit.niveau, dernierDebitDate = debit.date) }
                                ?: canyon
                        }
                    }
                }
                .collect { favorites ->
                    unsorted = favorites
                    _uiState.update { it.copy(isLoading = false, error = null).withShownFavorites() }
                }
        }
    }

    private fun observeFolders() {
        viewModelScope.launch {
            favoritesRepository.getFolders().collect { folders ->
                _uiState.update { state ->
                    val validSelectedId = state.selectedFolderId?.takeIf { selected -> folders.any { it.id == selected } }
                    state.copy(folders = folders, selectedFolderId = validSelectedId).withShownFavorites()
                }
            }
        }
        viewModelScope.launch {
            favoritesRepository.getAllCanyonFolderMap().collect { folderMap ->
                _uiState.update { it.copy(canyonFolderMap = folderMap).withShownFavorites() }
            }
        }
    }

    /** Today's estimate of each favorite, from the server's file kept, then from a fresher one. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeEstimates() {
        viewModelScope.launch {
            favoritesRepository.getFavorites()
                .map { favorites -> favorites.map { it.id } }
                .distinctUntilChanged()
                .flatMapLatest { ids -> debitPredictionRepository.observeEstimates(ids) }
                .collect { estimates ->
                    val today = estimates.mapNotNull { (id, predictions) ->
                        predictions.predictions.firstOrNull { it.horizonDays == 0 }?.let { id to it }
                    }.toMap()
                    _uiState.update { it.copy(estimates = today) }
                }
        }
    }

    fun selectSort(sort: FavoritesSort) {
        _uiState.update { it.copy(sort = sort).withShownFavorites() }
    }

    fun toggleToDoOnly() {
        _uiState.update { it.copy(toDoOnly = !it.toDoOnly).withShownFavorites() }
    }

    fun selectFolder(folderId: Int?) {
        _uiState.update { it.copy(selectedFolderId = folderId).withShownFavorites() }
    }

    fun createFolder(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            suspendRunCatching { favoritesRepository.createFolder(trimmed) }
        }
    }

    fun deleteFolder(folderId: Int) {
        viewModelScope.launch {
            suspendRunCatching { favoritesRepository.deleteFolder(folderId) }
            if (_uiState.value.selectedFolderId == folderId) {
                selectFolder(null)
            }
        }
    }

    fun toggleCanyonInFolder(canyonId: Int, folderId: Int) {
        val currentlyAssigned = _uiState.value.canyonFolderMap[canyonId]?.contains(folderId) == true
        viewModelScope.launch {
            suspendRunCatching {
                if (currentlyAssigned) {
                    favoritesRepository.removeCanyonFromFolder(canyonId, folderId)
                } else {
                    favoritesRepository.addCanyonToFolder(canyonId, folderId)
                }
            }
        }
    }

    private fun FavoritesUiState.withShownFavorites(): FavoritesUiState = copy(
        favorites = unsorted
            .filter { canyon ->
                val matchesFolder = selectedFolderId == null || canyonFolderMap[canyon.id]?.contains(selectedFolderId) == true
                val matchesTodo = !toDoOnly || canyon.id !in descendedIds
                matchesFolder && matchesTodo
            }
            .sortedFor(sort),
        totalCount = unsorted.size,
    )

    fun removeFavorite(canyon: CanyonSummary) {
        val previousFolders = _uiState.value.canyonFolderMap[canyon.id].orEmpty()
        viewModelScope.launch {
            suspendRunCatching { favoritesRepository.removeFavorite(canyon.id) }
                .onSuccess {
                    removedFavoriteFolders = previousFolders
                    _uiState.update { it.copy(removedFavorite = canyon) }
                }
                .onFailure { _uiState.update { it.copy(error = UiText.res(R.string.favorite_remove_error)) } }
        }
    }

    fun undoRemoveFavorite() {
        val removed = _uiState.value.removedFavorite ?: return
        val foldersToRestore = removedFavoriteFolders
        removedFavoriteFolders = emptySet()
        _uiState.update { it.copy(removedFavorite = null) }
        viewModelScope.launch {
            suspendRunCatching {
                favoritesRepository.addFavorite(removed.id)
                foldersToRestore.forEach { folderId ->
                    favoritesRepository.addCanyonToFolder(removed.id, folderId)
                }
            }
        }
    }

    fun onRemovedFavoriteShown() {
        removedFavoriteFolders = emptySet()
        _uiState.update { it.copy(removedFavorite = null) }
    }

    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }
}
