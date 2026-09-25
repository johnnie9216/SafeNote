package io.github.safenote.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.safenote.data.Note
import io.github.safenote.data.NoteRepository

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(repo: NoteRepository, onBack: () -> Unit) {
    var items by remember { mutableStateOf(repo.listTrash().sortedByDescending { it.modified }) }
    var target by remember { mutableStateOf<Note?>(null) }
    var confirmEmpty by remember { mutableStateOf(false) }
    fun refresh() { items = repo.listTrash().sortedByDescending { it.modified } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("回收桶") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回") }
                },
                actions = { if (items.isNotEmpty()) TextButton(onClick = { confirmEmpty = true }) { Text("清空") } },
            )
        },
    ) { pad ->
        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) { Text("回收桶是空的") }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(pad)) {
                items(items, key = { it.file.path }) { n ->
                    ListItem(
                        headlineContent = { Text(n.title) },
                        supportingContent = { Text(formatDate(n.modified)) },
                        trailingContent = { if (n.encrypted) Icon(Icons.Default.Lock, contentDescription = "已加密") },
                        modifier = Modifier.clickable { target = n },
                    )
                    HorizontalDivider()
                }
            }
        }
    }

    target?.let { n ->
        AlertDialog(
            onDismissRequest = { target = null },
            title = { Text(n.title) },
            text = { Text("要還原這篇筆記，還是永久刪除？永久刪除後無法救回。") },
            confirmButton = {
                TextButton(onClick = { repo.restore(n.file); target = null; refresh() }) { Text("還原") }
            },
            dismissButton = {
                TextButton(onClick = { repo.deleteForever(n.file); target = null; refresh() }) { Text("永久刪除") }
            },
        )
    }

    if (confirmEmpty) {
        ConfirmDialog(
            title = "清空回收桶",
            text = "回收桶內所有筆記與其歷史版本都會永久刪除。",
            confirmText = "清空",
            onDismiss = { confirmEmpty = false },
            onConfirm = { repo.emptyTrash(); confirmEmpty = false; refresh() },
        )
    }
}
