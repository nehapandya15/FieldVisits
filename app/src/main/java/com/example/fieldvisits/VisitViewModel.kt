package com.example.fieldvisits

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.fieldvisits.data.SyncStatus
import com.example.fieldvisits.data.Visit
import com.example.fieldvisits.data.VisitRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn

class VisitViewModel(
    private val repository: VisitRepository,
    private val endpoint: com.example.fieldvisits.data.FakeVisitEndpoint,
) : ViewModel() {
    val visits: StateFlow<List<Visit>> = repository.observeToday().stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        emptyList(),
    )

    private val _offlineMode = MutableStateFlow(endpoint.offlineMode)
    val offlineMode: StateFlow<Boolean> = _offlineMode.asStateFlow()

    init {
        repository.restartSyncLoop(viewModelScope)
    }

    suspend fun saveVisit(shopName: String, outcome: String, note: String?) {
        repository.saveVisit(shopName, outcome, note)
        repository.restartSyncLoop(viewModelScope)
    }

    fun syncNow() = repository.restartSyncLoop(viewModelScope)

    fun setOfflineMode(offline: Boolean) {
        endpoint.offlineMode = offline
        _offlineMode.value = offline
        if (!offline) syncNow()
    }
}
