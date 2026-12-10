package io.github.safenote

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.safenote.data.NoteKey
import io.github.safenote.data.NoteRepository
import io.github.safenote.ui.EditorScreen
import io.github.safenote.ui.NoteListScreen
import io.github.safenote.ui.SafeNoteTheme
import io.github.safenote.ui.TrashScreen
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { SafeNoteTheme { Surface { StorageGate() } } }
    }
}

/** 是否已取得存取 Documents/SafeNote 的權限 */
fun hasStoragePermission(context: Context): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED
    }

/**
 * 沒有權限時顯示說明畫面；有權限才打開記事本。
 * 不提供「先存在 App 內」的退路，避免筆記分散在兩個地方。
 */
@Composable
fun StorageGate() {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(hasStoragePermission(context)) }

    // 從系統設定頁回來時重新檢查
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) granted = hasStoragePermission(context) }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    val legacyLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = hasStoragePermission(context)
    }

    if (!granted) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text("需要檔案存取權", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(16.dp))
            Text(
                "筆記會存放在手機的「Documents/SafeNote」資料夾。\n\n" +
                    "這樣即使解除安裝 App、或手機重灌 App，筆記都會留在手機裡；重新安裝後會自動讀回來。\n\n" +
                    "請在下一個畫面開啟「允許存取所有檔案」。",
            )
            Spacer(Modifier.height(24.dp))
            Button(onClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val pkg = Uri.parse("package:${context.packageName}")
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, pkg))
                    }.onFailure {
                        context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                    }
                } else {
                    legacyLauncher.launch(
                        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE),
                    )
                }
            }) { Text("前往開啟") }
        }
        return
    }

    val repo = remember {
        NoteRepository(NoteRepository.publicRoot()).also { r ->
            // 舊版（v0.3.0 以前）存在 App 私有資料夾的筆記，自動搬到新位置
            val moved = runCatching { r.migrateFrom(NoteRepository.legacyRoot(context)) }.getOrDefault(0)
            if (moved > 0) Toast.makeText(context, "已把 $moved 篇筆記搬到 Documents/SafeNote", Toast.LENGTH_LONG).show()
        }
    }
    SafeNoteApp(repo)
}

sealed interface Screen {
    data object Home : Screen
    data object Trash : Screen
    class Editor(val file: File?, val content: String, val key: NoteKey?) : Screen
}

@Composable
fun SafeNoteApp(repo: NoteRepository) {
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    when (val s = screen) {
        Screen.Home -> NoteListScreen(
            repo = repo,
            onOpen = { f, c, k -> screen = Screen.Editor(f, c, k) },
            onNew = { screen = Screen.Editor(null, "", null) },
            onTrash = { screen = Screen.Trash },
        )
        Screen.Trash -> {
            BackHandler { screen = Screen.Home }
            TrashScreen(repo, onBack = { screen = Screen.Home })
        }
        is Screen.Editor -> EditorScreen(repo, s.file, s.content, s.key, onClose = { screen = Screen.Home })
    }
}
