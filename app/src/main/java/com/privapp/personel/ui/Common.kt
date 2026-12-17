package com.privapp.personel.ui

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import com.privapp.personel.App
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

val Application.graph: App get() = this as App

/** Hataları kullanıcıya gösterilecek kısa bir Türkçe iletiye çevirir. */
fun Throwable.mesaj(): String {
    var t: Throwable? = this
    while (t != null) {
        when (t) {
            is UnknownHostException -> return "Sunucu bulunamadı. Adresi ve internet bağlantısını kontrol edin."
            is ConnectException -> return "Sunucuya bağlanılamadı. Adres, port ve güvenlik duvarını kontrol edin."
            is SocketTimeoutException -> return "Sunucu zamanında yanıt vermedi."
        }
        t = t.cause.takeIf { it !== t }
    }
    return message?.takeIf { it.isNotBlank() } ?: javaClass.simpleName
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Baslik(title: String, onBack: (() -> Unit)? = null, actions: @Composable () -> Unit = {}) {
    TopAppBar(
        title = { Text(title) },
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri")
                }
            }
        },
        actions = { actions() },
    )
}

@Composable
fun Yukleniyor(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
fun HataKutusu(
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String = "Yeniden dene",
    onAction: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null,
) {
    Column(
        modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(message, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (onAction != null) Button(onClick = onAction) { Text(actionLabel) }
        if (secondaryLabel != null && onSecondary != null) {
            androidx.compose.material3.TextButton(onClick = onSecondary) { Text(secondaryLabel) }
        }
    }
}

/** Yuvarlak personel fotoğrafı. [model] Drive adresi, bayt dizisi ya da null olabilir. */
@Composable
fun Avatar(model: Any?, size: Dp, modifier: Modifier = Modifier) {
    val bg = MaterialTheme.colorScheme.secondaryContainer
    val fg = MaterialTheme.colorScheme.onSecondaryContainer
    val placeholder: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize().background(bg), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Person, contentDescription = null, tint = fg, modifier = Modifier.size(size * 0.55f))
        }
    }
    Box(modifier.size(size).clip(CircleShape).background(bg)) {
        if (model == null) {
            placeholder()
        } else {
            SubcomposeAsyncImage(
                model = model,
                contentDescription = "Fotoğraf",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                loading = { placeholder() },
                error = { placeholder() },
            )
        }
    }
}

/** Seçeneklerden birini seçtiren açılır kutu. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> Secim(
    label: String,
    options: List<T>,
    selected: T?,
    text: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = modifier) {
        OutlinedTextField(
            value = selected?.let(text) ?: "",
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(label) },
            supportingText = supportingText?.let { { Text(it) } },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(text(option)) },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    },
                )
            }
        }
    }
}
