package ru.lingua.app.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import ru.lingua.app.BuildConfig
import ru.lingua.app.data.APP_REPO_URL
import ru.lingua.app.data.WORDS_REPO_URL

/** Окно «О приложении»: версия и ссылки на GitHub. Открывается нажатием на название. */
@Composable
fun AboutDialog(onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Lingua") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Версия ${BuildConfig.VERSION_NAME} (сборка ${BuildConfig.VERSION_CODE})")

                Column {
                    Text("Код приложения:", style = MaterialTheme.typography.bodySmall)
                    LinkText(APP_REPO_URL)
                }
                Column {
                    Text("Списки слов:", style = MaterialTheme.typography.bodySmall)
                    LinkText(WORDS_REPO_URL)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Закрыть") }
        },
    )
}

/** Ссылка, которая открывается в браузере телефона. */
@Composable
private fun LinkText(url: String) {
    val uriHandler = LocalUriHandler.current
    Text(
        text = url,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.primary,
        textDecoration = TextDecoration.Underline,
        modifier = Modifier.clickable { uriHandler.openUri(url) },
    )
}
