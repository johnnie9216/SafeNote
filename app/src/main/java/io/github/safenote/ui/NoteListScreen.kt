package io.github.safenote.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import io.github.safenote.data.ImportResult
import io.github.safenote.data.Note
import io.github.safenote.data.NoteCrypto
import io.github.safenote.data.NoteKey
import io.github.safenote.data.NoteRepository
import io.github.safenote.data.WrongPasswordException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun NoteListScreen(
    repo: NoteRepository,
    onOpen: (File, String, NoteKey?) -> Unit,
    onNew: () -> Unit,
    onTrash: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var notes by remember { mutableStateOf<List<Note>>(emptyList()) }
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var sortByTitle by rememberSaveable { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    var menuOpen by remember { mutableStateOf(false) }
    var showPath by remember { mutableStateOf(false) }
    var unlockTarget by remember { mutableStateOf<Note?>(null) }
    var deleteTarget by remember { mutableStateOf<Note?>(null) }
    var showMoveHelp by remember { mutableStateOf(false) }
    val context = LocalContext.current

    // 匯出：讓使用者選位置（下載、雲端硬碟、隨身碟…）存成 zip
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) scope.launch {
            val msg = runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { repo.exportZip(it) } ?: error("無法寫入")
                }
            }.fold({ "已匯出 $it 篇筆記（含歷史版本與回收桶）" }, { "匯出失敗：${it.message}" })
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }
    }

    // 匯入：可一次選多個 zip / .txt / .hcke
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            val result = ImportResult()
            val msg = runCatching {
                withContext(Dispatchers.IO) {
                    uris.forEach { uri ->
                        val name = displayName(context, uri)
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            if (name.lowercase().endsWith(".zip")) repo.importZip(input, result)
                            else repo.importSingle(name, input.readBytes(), result)
                        }
                    }
                }
            }.fold({ result.toString() }, { "匯入失敗：${it.message}" })
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            reload++
        }
    }

    LaunchedEffect(query, sortByTitle, reload) {
        if (query.isNotBlank()) delay(250)
        notes = withContext(Dispatchers.IO) {
            val all = repo.list().filter { repo.matches(it, query) }
            if (sortByTitle) all.sortedBy { it.title.lowercase() } else all.sortedByDescending { it.modified }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (searching) {
                        TextField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = { Text("搜尋標題或內文") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                            ),
                        )
                    } else {
                        Text("安全記事本")
                    }
                },
                actions = {
                    IconButton(onClick = { searching = !searching; if (!searching) query = "" }) {
                        Icon(if (searching) Icons.Default.Close else Icons.Default.Search, contentDescription = "搜尋")
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreVert, contentDescription = "選單") }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(if (sortByTitle) "改為依修改日期排序" else "改為依標題排序") },
                                onClick = { sortByTitle = !sortByTitle; menuOpen = false },
                            )
                            DropdownMenuItem(text = { Text("回收桶") }, onClick = { menuOpen = false; onTrash() })
                            DropdownMenuItem(text = { Text("匯出全部（打包 zip）") }, onClick = {
                                menuOpen = false
                                val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
                                exportLauncher.launch("SafeNote-備份-$stamp.zip")
                            })
                            DropdownMenuItem(text = { Text("匯入（zip / txt / hcke）") }, onClick = {
                                menuOpen = false
                                importLauncher.launch(arrayOf("*/*"))
                            })
                            DropdownMenuItem(text = { Text("換機說明") }, onClick = { menuOpen = false; showMoveHelp = true })
                            DropdownMenuItem(text = { Text("檔案儲存位置") }, onClick = { menuOpen = false; showPath = true })
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onNew) { Icon(Icons.Default.Add, contentDescription = "新增筆記") }
        },
    ) { pad ->
        if (notes.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) {
                Text(if (query.isBlank()) "還沒有筆記，按右下角 + 新增" else "找不到符合的筆記")
            }
        } else {
            LazyColumn(Modifier.fillMaxSize().padding(pad)) {
                items(notes, key = { it.file.path }) { n ->
                    ListItem(
                        overlineContent = { Text(formatDate(n.modified)) },
                        headlineContent = { Text(n.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = {
                            Text(
                                if (n.encrypted) "已加密" else n.preview.ifBlank { "（空白）" },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        trailingContent = { if (n.encrypted) Icon(Icons.Default.Lock, contentDescription = "已加密") },
                        modifier = Modifier.combinedClickable(
                            onClick = {
                                if (n.encrypted) {
                                    unlockTarget = n
                                } else {
                                    scope.launch {
                                        val text = withContext(Dispatchers.IO) { repo.readPlain(n.file) }
                                        onOpen(n.file, text, null)
                                    }
                                }
                            },
                            onLongClick = { deleteTarget = n },
                        ),
                    )
                    HorizontalDivider()
                }
            }
        }
    }

    unlockTarget?.let { n ->
        PasswordDialog(
            title = "解鎖「${n.title}」",
            confirm = false,
            onDismiss = { unlockTarget = null },
            onSubmit = { pw ->
                try {
                    val (key, text) = withContext(Dispatchers.Default) {
                        val data = n.file.readBytes()
                        val k = NoteCrypto.keyForFile(data, pw)
                        k to NoteCrypto.decrypt(data, k)
                    }
                    unlockTarget = null
                    onOpen(n.file, text, key)
                    null
                } catch (e: WrongPasswordException) {
                    "密碼錯誤"
                }
            },
        )
    }

    deleteTarget?.let { n ->
        ConfirmDialog(
            title = "刪除筆記",
            text = "要把「${n.title}」移到回收桶嗎？之後可以在回收桶還原。",
            confirmText = "移到回收桶",
            onDismiss = { deleteTarget = null },
            onConfirm = {
                repo.moveToTrash(n.file)
                deleteTarget = null
                reload++
            },
        )
    }

    if (showMoveHelp) {
        AlertDialog(
            onDismissRequest = { showMoveHelp = false },
            title = { Text("換機步驟") },
            text = {
                Text(
                    "1. 舊手機：選單 →「匯出全部」，存到雲端硬碟、下載資料夾或傳給自己。\n" +
                        "2. 把 zip 檔移到新手機（雲端、USB、藍牙、LINE 傳檔都可以）。\n" +
                        "3. 新手機安裝本 App：選單 →「匯入」→ 選這個 zip。\n\n" +
                        "加密筆記在 zip 裡仍是加密狀態，換機後用原本的密碼開啟。\n" +
                        "同名但內容不同的筆記會自動改名，不會覆蓋；完全相同的會略過。"
                )
            },
            confirmButton = { TextButton(onClick = { showMoveHelp = false }) { Text("好") } },
        )
    }

    if (showPath) {
        AlertDialog(
            onDismissRequest = { showPath = false },
            title = { Text("檔案儲存位置") },
            text = { Text(repo.root.absolutePath + "\n\n一般筆記為 .txt，加密筆記為 .hcke（內容是密文）。\n解除安裝 App 不會刪除這個資料夾，重新安裝後會自動讀回。") },
            confirmButton = { TextButton(onClick = { showPath = false }) { Text("好") } },
        )
    }
}

private fun displayName(context: Context, uri: Uri): String =
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "匯入.txt"
