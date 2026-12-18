package com.example.fieldvisits

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.fieldvisits.data.SyncStatus
import com.example.fieldvisits.data.Visit
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class MainActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as VisitApplication
        val viewModel = ViewModelProvider(
            this,
            VisitViewModelFactory(app.repository, app.endpoint),
        )[VisitViewModel::class.java]

        setContent {
            MaterialTheme {
                val navController = rememberNavController()
                NavHost(navController = navController, startDestination = "today") {
                    composable("today") {
                        TodayScreen(
                            viewModel = viewModel,
                            onAddVisit = { navController.navigate("form") },
                        )
                    }
                    composable("form") {
                        VisitFormScreen(
                            onBack = { navController.popBackStack() },
                            onSave = { shopName, outcome, note ->
                                viewModel.saveVisit(shopName, outcome, note)
                                navController.popBackStack()
                            },
                        )
                    }
                }
            }
        }
    }
}

class VisitViewModelFactory(
    private val repository: com.example.fieldvisits.data.VisitRepository,
    private val endpoint: com.example.fieldvisits.data.FakeVisitEndpoint,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(VisitViewModel::class.java))
        return VisitViewModel(repository, endpoint) as T
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TodayScreen(viewModel: VisitViewModel, onAddVisit: () -> Unit) {
    val visits by viewModel.visits.collectAsStateWithLifecycle()
    val offline by viewModel.offlineMode.collectAsStateWithLifecycle()

    Scaffold(
        topBar = { TopAppBar(title = { Text("Today's visits") }) },
        floatingActionButton = {
            FloatingActionButton(onClick = onAddVisit) { Text("+") }
        },
    ) { insets ->
        Column(Modifier.fillMaxSize().padding(insets).padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Offline mode")
                    Switch(checked = offline, onCheckedChange = viewModel::setOfflineMode)
                }
                Button(onClick = viewModel::syncNow) { Text("Sync now") }
            }
            Spacer(Modifier.height(8.dp))
            if (visits.isEmpty()) {
                Text("No visits yet today.", modifier = Modifier.padding(top = 24.dp))
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(visits, key = { it.id }) { visit -> VisitRow(visit) }
                }
            }
        }
    }
}

@Composable
private fun VisitRow(visit: Visit) {
    val time = remember(visit.createdAt) {
        Instant.ofEpochMilli(visit.createdAt)
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("HH:mm"))
    }
    val badge = when (visit.status) {
        SyncStatus.PENDING -> "Pending"
        SyncStatus.SYNCED -> "Synced"
        SyncStatus.FAILED -> "Failed (${visit.attempts} ${if (visit.attempts == 1) "try" else "tries"})"
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(visit.shopName, style = MaterialTheme.typography.titleMedium)
                Text(time, style = MaterialTheme.typography.bodyMedium)
            }
            Text(visit.outcome)
            Text(badge, style = MaterialTheme.typography.labelMedium)
            if (visit.status == SyncStatus.FAILED && !visit.lastError.isNullOrBlank()) {
                Text(visit.lastError, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VisitFormScreen(
    onBack: () -> Unit,
    onSave: suspend (String, String, String?) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var shopName by rememberSaveable { mutableStateOf("") }
    var outcome by rememberSaveable { mutableStateOf("Sale") }
    var note by rememberSaveable { mutableStateOf("") }
    var shopNameError by rememberSaveable { mutableStateOf(false) }
    var dropdownExpanded by remember { mutableStateOf(false) }
    val outcomes = listOf("Sale", "Follow-up", "No interest", "Closed")

    Scaffold(topBar = {
        TopAppBar(title = { Text("Log a visit") }, navigationIcon = {
            TextButton(onClick = onBack) { Text("Back") }
        })
    }) { insets ->
        Column(
            Modifier.fillMaxSize().padding(insets).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = shopName,
                onValueChange = { shopName = it; shopNameError = false },
                label = { Text("Shop name") },
                isError = shopNameError,
                supportingText = if (shopNameError) ({ Text("Shop name is required") }) else null,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Column {
                OutlinedButton(onClick = { dropdownExpanded = true }) {
                    Text("Outcome: $outcome")
                }
                DropdownMenu(expanded = dropdownExpanded, onDismissRequest = { dropdownExpanded = false }) {
                    outcomes.forEach { choice ->
                        DropdownMenuItem(
                            text = { Text(choice) },
                            onClick = { outcome = choice; dropdownExpanded = false },
                        )
                    }
                }
            }
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("Note (optional)") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
            )
            Button(
                onClick = {
                    if (shopName.isBlank()) shopNameError = true
                    else scope.launch { onSave(shopName.trim(), outcome, note.trim().ifBlank { null }) }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Save visit") }
        }
    }
}
