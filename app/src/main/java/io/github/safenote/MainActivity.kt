package io.github.safenote

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
        val repo = NoteRepository(applicationContext)
        setContent { SafeNoteTheme { SafeNoteApp(repo) } }
    }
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
