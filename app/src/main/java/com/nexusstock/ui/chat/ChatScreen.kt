package com.nexusstock.ui.chat

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nexusstock.data.model.ChatMessage
import com.nexusstock.data.model.Sender
import com.nexusstock.ui.AppViewModelProvider
import com.nexusstock.ui.csv.rememberCsvExportActions
import com.nexusstock.ui.csv.CsvFiles
import kotlinx.coroutines.launch

private val suggestions = listOf("ayuda", "lista", "stock bajo", "añade 10 tornillos", "cuántos tornillos hay", "exportar CSV")

@Composable
fun ChatScreen(viewModel: ChatViewModel = viewModel(factory = AppViewModelProvider.Factory)) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pickCsv = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { viewModel.onCsvSelected(runCatching { CsvFiles.read(context, uri) }) }
    }

    val exportActions = rememberCsvExportActions()


    LaunchedEffect(state.messages.size, state.isTyping) {
        if (state.messages.isNotEmpty()) listState.animateScrollToItem(listState.layoutInfo.totalItemsCount.coerceAtLeast(1) - 1)
    }


    Column(Modifier.fillMaxSize().imePadding()) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Outlined.AutoAwesome, null, tint = MaterialTheme.colorScheme.secondary) }
            Column(Modifier.padding(start = 12.dp)) {
                Text("Nexus", style = MaterialTheme.typography.titleLarge)
                Text(
                    when {
                        state.isTyping -> "escribiendo…"
                        state.isAiEnabled -> "IA · Groq"
                        else -> "Modo básico (sin API key)"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(state.messages, key = { it.id }) { MessageBubble(it) }
            if (state.isTyping) item { MessageBubble(ChatMessage(text = "…", sender = Sender.NEXUS)) }
        }

        if (state.offerCsvPicker) {
            Button(
                onClick = {
                    viewModel.onCsvPickerOpened()
                    pickCsv.launch(CsvFiles.MIME_TYPES)
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Icon(Icons.Outlined.AttachFile, contentDescription = null)
                Text("Elegir archivo CSV", Modifier.padding(start = 8.dp))
            }
        }

        state.export?.let { export ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        exportActions.save(export)
                        viewModel.onExportHandled()
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Guardar archivo") }
                Button(
                    onClick = {
                        exportActions.share(export)
                        viewModel.onExportHandled()
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Compartir") }
            }
        }

        state.pendingImport?.let { plan ->
            if (plan.toUpdate.isNotEmpty() && !state.repeatedShown) {
                TextButton(onClick = viewModel::showRepeated, modifier = Modifier.padding(horizontal = 8.dp)) {
                    Text("Ver cuáles se repiten (${plan.toUpdate.size})")
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(onClick = viewModel::cancelImport, modifier = Modifier.weight(1f)) { Text("Cancelar") }
                Button(onClick = viewModel::confirmImport, modifier = Modifier.weight(1f)) {
                    Text("Importar ${plan.products.size}")
                }
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(suggestions) { suggestion ->
                AssistChip(
                    onClick = { viewModel.send(suggestion) },
                    label = { Text(suggestion) },
                    colors = AssistChipDefaults.assistChipColors(labelColor = MaterialTheme.colorScheme.onSurface)
                )
            }
        }

        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = { pickCsv.launch(CsvFiles.MIME_TYPES) },
                enabled = !state.isTyping,
                modifier = Modifier.padding(end = 4.dp)
            ) { Icon(Icons.Outlined.AttachFile, contentDescription = "Importar inventario desde un archivo CSV") }
            OutlinedTextField(
                value = state.input,
                onValueChange = viewModel::onInputChange,
                modifier = Modifier.weight(1f),
                placeholder = { Text("Pídele algo a Nexus…") },
                shape = RoundedCornerShape(24.dp),
                maxLines = 4,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { viewModel.send() }),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedContainerColor = MaterialTheme.colorScheme.surface
                )
            )
            FilledIconButton(
                onClick = { viewModel.send() },
                enabled = state.input.isNotBlank() && !state.isTyping,
                modifier = Modifier.padding(start = 8.dp).size(52.dp)
            ) { Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "Enviar") }
        }
    }
}

@Composable
private fun MessageBubble(message: ChatMessage) {
    val isUser = message.sender == Sender.USER
    val shape = RoundedCornerShape(
        topStart = 18.dp, topEnd = 18.dp,
        bottomStart = if (isUser) 18.dp else 4.dp,
        bottomEnd = if (isUser) 4.dp else 18.dp
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start) {
        Text(
            text = message.text.withBold(),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .widthIn(max = 300.dp)
                .background(if (isUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface, shape)
                .then(if (isUser) Modifier else Modifier.border(1.dp, MaterialTheme.colorScheme.outline, shape))
                .padding(horizontal = 14.dp, vertical = 10.dp)
        )
    }
}

/** Convierte los fragmentos **así** en negrita. */
private fun String.withBold(): AnnotatedString = buildAnnotatedString {
    split("**").forEachIndexed { index, part ->
        if (index % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(part) } else append(part)
    }
}
