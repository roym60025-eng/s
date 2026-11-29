package com.example.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.repository.AuditLogRepository
import com.example.data.repository.AuthAndUserRepository
import com.example.domain.model.AdminMember
import com.example.domain.model.AuditCategory
import com.example.domain.model.AuditLogEntry
import com.example.domain.model.UiState
import com.example.domain.model.UserProfile
import com.example.security.unwrapFirestoreError
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class AdminTab {
    ALL, LOGINS, DELETIONS, USERS
}

data class AdminDashboardSummary(
    val totalLogins: Int = 0,
    val totalDeletions: Int = 0,
    val totalUsers: Int = 0,
    val onlineUsers: Int = 0
)

@OptIn(ExperimentalCoroutinesApi::class)
class AdminViewModel(
    val currentUserId: String,
    private val authRepository: AuthAndUserRepository,
    private val auditLogRepository: AuditLogRepository
) : ViewModel() {

    val superAdminEmail: String = AuditLogRepository.SUPER_ADMIN_EMAIL
    val currentUserEmail: String? = authRepository.currentUser()?.email
    val isSuperAdmin: Boolean = auditLogRepository.isSuperAdminCurrentUser()

    val isAdminState: StateFlow<Boolean?> = auditLogRepository.observeIsAppAdmin()
        .map<Boolean, Boolean?> { it }
        .catch { emit(isSuperAdmin) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), if (isSuperAdmin) true else null)

    private val _selectedTab = MutableStateFlow(AdminTab.ALL)
    val selectedTab: StateFlow<AdminTab> = _selectedTab.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _actionMessage = MutableStateFlow<String?>(null)
    val actionMessage: StateFlow<String?> = _actionMessage.asStateFlow()

    private val _isActionError = MutableStateFlow(false)
    val isActionError: StateFlow<Boolean> = _isActionError.asStateFlow()

    val auditLogsState: StateFlow<UiState<List<AuditLogEntry>>> = isAdminState
        .flatMapLatest { isAdmin ->
            if (isAdmin != true) {
                flowOf(UiState.Success(emptyList()))
            } else {
                auditLogRepository.observeAuditLogs(limit = 200L)
                    .map<List<AuditLogEntry>, UiState<List<AuditLogEntry>>> { UiState.Success(it) }
                    .catch { error ->
                        val root = unwrapFirestoreError(error)
                        emit(UiState.Error(root.localizedMessage ?: "Failed to load activity logs."))
                    }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val usersState: StateFlow<UiState<List<UserProfile>>> = isAdminState
        .flatMapLatest { isAdmin ->
            if (isAdmin != true) {
                flowOf(UiState.Success(emptyList()))
            } else {
                auditLogRepository.observeAllUsersForAdmin()
                    .map<List<UserProfile>, UiState<List<UserProfile>>> { UiState.Success(it) }
                    .catch { error ->
                        val root = unwrapFirestoreError(error)
                        emit(UiState.Error(root.localizedMessage ?: "Failed to load users."))
                    }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val adminMembers: StateFlow<List<AdminMember>> = isAdminState
        .flatMapLatest { isAdmin ->
            if (isAdmin != true) flowOf(emptyList())
            else auditLogRepository.observeAdminMembers()
        }
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val summary: StateFlow<AdminDashboardSummary> = combine(auditLogsState, usersState) { logsUi, usersUi ->
        val logs = (logsUi as? UiState.Success)?.data.orEmpty()
        val users = (usersUi as? UiState.Success)?.data.orEmpty()
        AdminDashboardSummary(
            totalLogins = logs.count { it.categoryEnum == AuditCategory.LOGIN },
            totalDeletions = logs.count { it.categoryEnum == AuditCategory.DELETE },
            totalUsers = users.size,
            onlineUsers = users.count { it.online }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), AdminDashboardSummary())

    val filteredLogs: StateFlow<List<AuditLogEntry>> = combine(
        auditLogsState,
        _selectedTab,
        _searchQuery
    ) { logsUi, tab, query ->
        val logs = (logsUi as? UiState.Success)?.data.orEmpty()
        val needle = query.trim().lowercase()
        logs.filter { entry ->
            val tabMatches = when (tab) {
                AdminTab.ALL -> true
                AdminTab.LOGINS -> entry.categoryEnum == AuditCategory.LOGIN
                AdminTab.DELETIONS -> entry.categoryEnum == AuditCategory.DELETE
                AdminTab.USERS -> false
            }
            if (!tabMatches) return@filter false
            if (needle.isEmpty()) return@filter true
            entry.actorName.lowercase().contains(needle) ||
                (entry.actorEmail?.lowercase()?.contains(needle) == true) ||
                (entry.actorPhone?.lowercase()?.contains(needle) == true) ||
                entry.actorUid.lowercase().contains(needle) ||
                entry.actionTypeEnum.label.lowercase().contains(needle) ||
                (entry.targetName?.lowercase()?.contains(needle) == true) ||
                (entry.previewText?.lowercase()?.contains(needle) == true) ||
                (entry.deviceInfo?.lowercase()?.contains(needle) == true)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val filteredUsers: StateFlow<List<UserProfile>> = combine(
        usersState,
        _searchQuery
    ) { usersUi, query ->
        val users = (usersUi as? UiState.Success)?.data.orEmpty()
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) users
        else users.filter { user ->
            user.displayName.lowercase().contains(needle) ||
                user.uid.lowercase().contains(needle) ||
                user.about.lowercase().contains(needle)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    fun selectTab(tab: AdminTab) {
        _selectedTab.value = tab
    }

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun toggleAdminAccess(user: UserProfile, makeAdmin: Boolean) {
        viewModelScope.launch {
            auditLogRepository.setAdminAccess(user, makeAdmin).fold(
                onSuccess = {
                    _isActionError.value = false
                    _actionMessage.value = if (makeAdmin) {
                        "Granted admin access to ${user.displayName}"
                    } else {
                        "Removed admin access from ${user.displayName}"
                    }
                },
                onFailure = { err ->
                    _isActionError.value = true
                    _actionMessage.value = err.localizedMessage ?: "Failed to update admin access."
                }
            )
        }
    }

    fun deleteAuditLog(logId: String) {
        viewModelScope.launch {
            auditLogRepository.deleteAuditLog(logId).fold(
                onSuccess = {
                    _isActionError.value = false
                    _actionMessage.value = "Activity log entry removed"
                },
                onFailure = { err ->
                    _isActionError.value = true
                    _actionMessage.value = err.localizedMessage ?: "Could not delete log entry."
                }
            )
        }
    }

    fun clearActionMessage() {
        _actionMessage.value = null
        _isActionError.value = false
    }
}
