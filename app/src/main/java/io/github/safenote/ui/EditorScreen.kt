package io.github.safenote.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import io.github.safenote.data.TextSearch
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.safenote.data.NoteCrypto
import io.github.safenote.data.NoteKey
import io.github.safenote.data.NoteRepository
import io.github.safenote.data.WrongPasswordException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private data class Saved(val title: String, val content: String, val key: NoteKey?)

private enum class EditorDialog { SetPassword, ChangePassword, RemovePassword, History, Delete, ExportPlain }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditorScreen(
    repo: NoteRepository,
    initialFile: File?,
    initialContent: String,
    initialKey: NoteKey?,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    var file by remember { mutableStateOf(initialFile) }
    var title by remember { mutableStateOf(initialFile?.nameWithoutExtension ?: NoteRepository.defaultTitle()) }
    var text by remember { mutableStateOf(TextFieldValue(initialContent)) }
    var key by remember { mutableStateOf(initialKey) }
    var readOnly by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(Saved(title, initialContent, initialKey)) }
    val undoStack = remember { mutableStateListOf<String>() }
    var lastEdit by remember { mutableLongStateOf(0L) }
    var menuOpen by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<EditorDialog?>(null) }

    fun isDirty() = saved.title != title || saved.content != text.text || saved.key !== key

    fun saveNow() {
        if (!isDirty()) return
        if (file == null && text.text.isBlank()) return // 空白的新筆記不建立檔案
        try {
            val f = repo.save(file, title, text.text, key)
            file = f
            title = f.nameWithoutExtension
            saved = Saved(title, text.text, key)
        } catch (e: Exception) {
            Toast.makeText(context, "儲存失敗：${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    fun pushUndo(previous: String) {
        undoStack.add(previous)
        if (undoStack.size > 200) undoStack.removeAt(0)
    }

    fun onTextChange(v: TextFieldValue) {
        if (v.text != text.text) {
            val now = System.currentTimeMillis()
            // 連續輸入視為同一步；停頓超過 1 秒後的修改才記成新的一步
            if (now - lastEdit > 1000 || undoStack.isEmpty()) pushUndo(text.text)
            lastEdit = now
        }
        text = v
    }

    fun undo() {
        if (undoStack.isEmpty()) return
        val prev = undoStack.removeAt(undoStack.lastIndex)
        text = TextFieldValue(prev, TextRange(prev.length))
        lastEdit = 0L
    }

    // 離開 App、切換程式時自動儲存
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) saveNow()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val encrypted = key != null
    val scope = rememberCoroutineScope()

    fun writeTo(uri: Uri, bytes: ByteArray) {
        scope.launch {
            val ok = runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("無法寫入")
                }
            }.isSuccess
            Toast.makeText(context, if (ok) "已匯出" else "匯出失敗", Toast.LENGTH_SHORT).show()
        }
    }

    // 匯出成純文字（一般筆記，或加密筆記解密後）
    val exportTxt = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) writeTo(uri, text.text.toByteArray(Charsets.UTF_8))
    }

    // 匯出加密檔（保持密文，可再匯入本 App）
    val exportEnc = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val f = file
        if (uri != null && f != null) writeTo(uri, f.readBytes())
    }

    // ---- 編輯區捲動：讓游標永遠在看得到的地方 ----
    val scrollState = rememberScrollState()
    val density = LocalDensity.current
    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var viewportHeight by remember { mutableIntStateOf(0) }
    LaunchedEffect(text.selection, textLayout, viewportHeight) {
        val layout = textLayout ?: return@LaunchedEffect
        if (viewportHeight <= 0) return@LaunchedEffect
        val offset = text.selection.end.coerceIn(0, layout.layoutInput.text.length)
        val rect = layout.getCursorRect(offset)
        val inset = with(density) { 16.dp.toPx() }   // 文字區的內距
        val margin = with(density) { 32.dp.toPx() }  // 游標上下保留空間
        val top = rect.top + inset
        val bottom = rect.bottom + inset
        when {
            bottom + margin > scrollState.value + viewportHeight ->
                scrollState.animateScrollTo((bottom + margin - viewportHeight).toInt().coerceAtLeast(0))
            top < scrollState.value ->
                scrollState.animateScrollTo((top - margin).toInt().coerceAtLeast(0))
        }
    }

    // ---- 查找（類似 Ctrl+F），簡繁互通、不分大小寫 ----
    var findOpen by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var findIndex by remember { mutableIntStateOf(0) }
    val findFocus = remember { FocusRequester() }
    val matches = remember(text.text, findQuery, findOpen) {
        if (findOpen) TextSearch.findAll(text.text, findQuery) else emptyList()
    }
    // 長度用原始查詢字數（簡繁轉換字數不變）
    val matchLen = findQuery.length

    fun gotoMatch(i: Int) {
        if (matches.isEmpty()) return
        findIndex = ((i % matches.size) + matches.size) % matches.size
        val start = matches[findIndex]
        // 移動游標到這個結果，上面的捲動程式會自動把它捲進畫面
        text = text.copy(selection = TextRange(start, start + matchLen))
    }

    // 查詢字改變時，從目前游標位置往後找第一個結果
    LaunchedEffect(findQuery, findOpen) {
        if (!findOpen || matches.isEmpty()) return@LaunchedEffect
        val cursor = text.selection.start
        val first = matches.indexOfFirst { it >= cursor }.let { if (it < 0) 0 else it }
        gotoMatch(first)
    }
    LaunchedEffect(findOpen) { if (findOpen) findFocus.requestFocus() }

    // 標示所有結果：其他結果淡黃底，目前這個藍底白字（色弱也分得清楚）
    val highlight = remember(matches, findIndex, matchLen) {
        if (matches.isEmpty()) VisualTransformation.None
        else VisualTransformation { src ->
            val b = AnnotatedString.Builder(src)
            matches.forEachIndexed { i, start ->
                val end = (start + matchLen).coerceAtMost(src.length)
                val style = if (i == findIndex) {
                    SpanStyle(background = Color(0xFF1565C0), color = Color.White)
                } else {
                    SpanStyle(background = Color(0xFFFFE082), color = Color.Black)
                }
                b.addStyle(style, start, end)
            }
            TransformedText(b.toAnnotatedString(), OffsetMapping.Identity)
        }
    }

    BackHandler(enabled = findOpen) { findOpen = false }
    BackHandler { saveNow(); onClose() }

    val textColor = MaterialTheme.colorScheme.onSurface
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = { saveNow(); onClose() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回並儲存")
                    }
                },
                title = {
                    BasicTextField(
                        value = title,
                        onValueChange = { title = it },
                        singleLine = true,
                        readOnly = readOnly,
                        textStyle = MaterialTheme.typography.titleLarge.copy(color = textColor),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
                actions = {
                    if (encrypted) Icon(Icons.Default.Lock, contentDescription = "已加密", modifier = Modifier.padding(end = 4.dp))
                    IconButton(onClick = { findOpen = !findOpen }) { Icon(Icons.Default.Search, contentDescription = "查找") }
                    TextButton(enabled = undoStack.isNotEmpty() && !readOnly, onClick = { undo() }) { Text("復原") }
                    Box {
                        IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreVert, contentDescription = "選單") }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(if (readOnly) "結束唯讀模式" else "唯讀模式") },
                                onClick = { readOnly = !readOnly; menuOpen = false },
                            )
                            if (encrypted) {
                                DropdownMenuItem(text = { Text("變更密碼") }, onClick = { menuOpen = false; dialog = EditorDialog.ChangePassword })
                                DropdownMenuItem(text = { Text("移除加密") }, onClick = { menuOpen = false; dialog = EditorDialog.RemovePassword })
                            } else {
                                DropdownMenuItem(text = { Text("設定密碼（加密）") }, onClick = { menuOpen = false; dialog = EditorDialog.SetPassword })
                            }
                            if (encrypted) {
                                DropdownMenuItem(text = { Text("匯出（保持加密 .hcke）") }, onClick = {
                                    menuOpen = false
                                    saveNow()
                                    if (file == null) Toast.makeText(context, "筆記是空的，尚未建立", Toast.LENGTH_SHORT).show()
                                    else exportEnc.launch("$title.hcke")
                                })
                                DropdownMenuItem(text = { Text("匯出為純文字（解密）") }, onClick = {
                                    menuOpen = false
                                    dialog = EditorDialog.ExportPlain
                                })
                            } else {
                                DropdownMenuItem(text = { Text("匯出為 .txt") }, onClick = {
                                    menuOpen = false
                                    saveNow()
                                    exportTxt.launch("$title.txt")
                                })
                            }
                            DropdownMenuItem(
                                text = { Text("歷史版本") },
                                enabled = file != null,
                                onClick = { menuOpen = false; saveNow(); dialog = EditorDialog.History },
                            )
                            DropdownMenuItem(text = { Text("立即儲存") }, onClick = {
                                menuOpen = false
                                saveNow()
                                Toast.makeText(context, "已儲存", Toast.LENGTH_SHORT).show()
                            })
                            DropdownMenuItem(text = { Text("不儲存離開") }, onClick = { menuOpen = false; onClose() })
                            DropdownMenuItem(text = { Text("刪除") }, onClick = { menuOpen = false; dialog = EditorDialog.Delete })
                        }
                    }
                },
            )
        },
    ) { pad ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(pad)
                .consumeWindowInsets(pad)
                .imePadding(),
        ) {
            if (findOpen) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = findQuery,
                        onValueChange = { findQuery = it },
                        placeholder = { Text("查找（簡繁皆可）") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { gotoMatch(findIndex + 1) }),
                        modifier = Modifier.weight(1f).focusRequester(findFocus),
                    )
                    Text(
                        when {
                            findQuery.isEmpty() -> ""
                            matches.isEmpty() -> "0/0"
                            else -> "${findIndex + 1}/${matches.size}"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                    IconButton(enabled = matches.isNotEmpty(), onClick = { gotoMatch(findIndex - 1) }) {
                        Icon(Icons.Default.KeyboardArrowUp, contentDescription = "上一個")
                    }
                    IconButton(enabled = matches.isNotEmpty(), onClick = { gotoMatch(findIndex + 1) }) {
                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = "下一個")
                    }
                    IconButton(onClick = { findOpen = false }) { Icon(Icons.Default.Close, contentDescription = "關閉查找") }
                }
            }
            if (readOnly) {
                Text(
                    "唯讀模式：可選取、複製，不能修改",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            // 由外層負責捲動，並自行把游標捲進可視範圍。
            // 原本讓 BasicTextField 在固定高度內自己捲動，鍵盤彈出、可視高度縮小時捲動位置被重設，畫面跳回最上面。
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onSizeChanged { viewportHeight = it.height }
                    .verticalScroll(scrollState),
            ) {
                BasicTextField(
                    value = text,
                    onValueChange = { onTextChange(it) },
                    readOnly = readOnly,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = textColor),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    onTextLayout = { textLayout = it },
                    visualTransformation = highlight,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = with(density) { viewportHeight.toDp() }),
                    decorationBox = { inner ->
                        Box(Modifier.padding(16.dp)) {
                            if (text.text.isEmpty()) {
                                Text("開始輸入…", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
                            }
                            inner()
                        }
                    },
                )
            }
        }
    }

    when (dialog) {
        EditorDialog.SetPassword, EditorDialog.ChangePassword -> {
            val changing = dialog == EditorDialog.ChangePassword
            PasswordDialog(
                title = if (changing) "變更密碼" else "設定密碼",
                confirm = true,
                message = if (changing) {
                    "變更後，舊版本備份會一併清除（它們是用舊密碼加密的）。"
                } else {
                    "加密後，檔案在資料夾或電腦中打開也只會看到亂碼。忘記密碼就無法救回內容！"
                },
                onDismiss = { dialog = null },
                onSubmit = { pw ->
                    val newKey = withContext(Dispatchers.Default) { NoteCrypto.newKey(pw) }
                    if (changing) file?.let { repo.purgeBackups(it.nameWithoutExtension) }
                    key = newKey
                    saveNow()
                    dialog = null
                    null
                },
            )
        }
        EditorDialog.RemovePassword -> ConfirmDialog(
            title = "移除加密",
            text = "這篇筆記會改存成一般的 .txt 純文字檔，任何人打開檔案都看得到內容。確定嗎？",
            confirmText = "移除加密",
            onDismiss = { dialog = null },
            onConfirm = { key = null; saveNow(); dialog = null },
        )
        EditorDialog.History -> {
            val backups = remember(file) { file?.let { repo.backupsOf(it.nameWithoutExtension) } ?: emptyList() }
            AlertDialog(
                onDismissRequest = { dialog = null },
                title = { Text("歷史版本") },
                text = {
                    if (backups.isEmpty()) {
                        Text("目前沒有舊版本。每次內容變更並儲存時，會自動保留前一版（最多 ${NoteRepository.MAX_BACKUPS} 個）。")
                    } else {
                        LazyColumn {
                            items(backups) { b ->
                                ListItem(
                                    headlineContent = { Text(prettyStamp(b.name)) },
                                    modifier = Modifier.clickable {
                                        try {
                                            val old = repo.readBackup(b, key)
                                            pushUndo(text.text)
                                            text = TextFieldValue(old, TextRange(old.length))
                                            dialog = null
                                            Toast.makeText(context, "已載入舊版本，可按「復原」回到目前內容", Toast.LENGTH_LONG).show()
                                        } catch (e: WrongPasswordException) {
                                            Toast.makeText(context, "這個版本使用不同的加密狀態或密碼，無法在此開啟", Toast.LENGTH_LONG).show()
                                        }
                                    },
                                )
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { dialog = null }) { Text("關閉") } },
            )
        }
        EditorDialog.Delete -> ConfirmDialog(
            title = "刪除筆記",
            text = "要把這篇筆記移到回收桶嗎？",
            confirmText = "移到回收桶",
            onDismiss = { dialog = null },
            onConfirm = {
                file?.let { repo.moveToTrash(it) }
                dialog = null
                onClose()
            },
        )
        EditorDialog.ExportPlain -> ConfirmDialog(
            title = "匯出為純文字",
            text = "匯出的 .txt 檔不會加密，任何人都能看到內容。確定要匯出嗎？",
            confirmText = "匯出",
            onDismiss = { dialog = null },
            onConfirm = {
                dialog = null
                exportTxt.launch("$title.txt")
            },
        )
        null -> Unit
    }
}

private fun prettyStamp(fileName: String): String = runCatching {
    val s = fileName.substringAfterLast('@').substringBefore('.')
    "${s.substring(0, 4)}-${s.substring(4, 6)}-${s.substring(6, 8)} ${s.substring(9, 11)}:${s.substring(11, 13)}:${s.substring(13, 15)}"
}.getOrDefault(fileName)
