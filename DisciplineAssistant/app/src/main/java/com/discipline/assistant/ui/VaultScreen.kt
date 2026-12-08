package com.discipline.assistant.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.discipline.assistant.vault.Vault
import com.discipline.assistant.vault.VaultDoc
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@Composable
fun VaultScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val vault = remember { Vault(ctx) }
    val scope = rememberCoroutineScope()
    var docs by remember { mutableStateOf(emptyList<VaultDoc>()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf<VaultDoc?>(null) }
    var openText by remember { mutableStateOf("") }

    fun reload() = scope.launch { docs = withContext(Dispatchers.IO) { vault.list() } }
    LaunchedEffect(Unit) { reload() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            message = try {
                val d = vault.import(uri)
                if (d.chars == 0) "Stored \"${d.name}\", but no text could be extracted (scanned PDFs are not OCR'd)."
                else "Stored \"${d.name}\" (${d.chars} characters indexed)."
            } catch (e: Exception) {
                "Import failed: ${e.message}"
            }
            busy = false
            reload()
        }
    }

    Column(Modifier.fillMaxSize().background(Ink).statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = if (open != null) ({ open = null }) else onBack) { Text("←  Back", color = TextLo) }
        }
        Text(open?.name ?: "Vault", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            if (open == null) "Encrypted on this device. Extracted text is used as context when you ask Jarvis questions."
            else "Extracted text",
            style = MaterialTheme.typography.bodyMedium, color = TextLo
        )
        Spacer(Modifier.height(20.dp))

        if (open != null) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Text(openText.ifBlank { "(no text extracted)" }.take(20_000), style = MaterialTheme.typography.bodyMedium)
            }
            return@Column
        }

        OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text(if (busy) "Extracting text…" else "Add document")
        }
        message?.let { Text(it, color = Accent, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 12.dp)) }
        Spacer(Modifier.height(12.dp))

        LazyColumn(Modifier.fillMaxSize()) {
            items(docs, key = { it.id }) { d ->
                Row(
                    Modifier.fillMaxWidth().clickable {
                        scope.launch {
                            openText = withContext(Dispatchers.IO) { vault.readText(d.id) }
                            open = d
                        }
                    }.padding(vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(d.name, maxLines = 1, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(d.addedAt))} · " +
                                if (d.chars > 0) "${d.chars} chars" else "no text",
                            style = MaterialTheme.typography.bodyMedium, color = if (d.chars > 0) TextLo else Warn
                        )
                    }
                    IconButton(onClick = {
                        scope.launch { withContext(Dispatchers.IO) { vault.delete(d.id) }; reload() }
                    }) { Icon(Icons.Default.Delete, "Delete", tint = TextLo) }
                }
                HorizontalDivider(color = Line)
            }
        }
    }
}
