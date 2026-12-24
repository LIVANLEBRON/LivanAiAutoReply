package com.livan.ai.autoreply.presentation.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.livan.ai.autoreply.data.AiProvider
import com.livan.ai.autoreply.data.AppSettings
import com.livan.ai.autoreply.networking.OllamaTestResult
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerTab(
    settings: AppSettings,
    ollamaStatus: OllamaTestResult?,
    isTestingOllama: Boolean,
    availableModels: List<String>,
    onUpdateSettings: (AppSettings) -> Unit,
    onTestOllama: () -> Unit
) {
    val scrollState = rememberScrollState()
    val provider = settings.resolvedProvider()

    var geminiKey by remember(settings.geminiApiKey) { mutableStateOf(settings.geminiApiKey) }
    var geminiModel by remember(settings.geminiModel) { mutableStateOf(settings.geminiModel) }
    var showGeminiKey by remember { mutableStateOf(false) }

    var openAiUrl by remember(settings.openAiBaseUrl) { mutableStateOf(settings.openAiBaseUrl) }
    var openAiKey by remember(settings.openAiApiKey) { mutableStateOf(settings.openAiApiKey) }
    var openAiModel by remember(settings.openAiModel) { mutableStateOf(settings.openAiModel) }
    var showOpenAiKey by remember { mutableStateOf(false) }

    var host by remember(settings.serverHost) { mutableStateOf(settings.serverHost) }
    var port by remember(settings.serverPort) { mutableStateOf(settings.serverPort.toString()) }
    var endpoint by remember(settings.apiEndpoint) { mutableStateOf(settings.apiEndpoint) }
    var model by remember(settings.selectedModel) { mutableStateOf(settings.selectedModel) }
    var timeoutSeconds by remember(settings.timeoutSeconds) { mutableIntStateOf(settings.timeoutSeconds) }
    var maxContext by remember(settings.maxContextMessages) { mutableIntStateOf(settings.maxContextMessages) }

    var isModelDropdownExpanded by remember { mutableStateOf(false) }

    val defaultGeminiSuggestions = listOf(
        "gemini-3.5-flash-lite",
        "gemini-3.5-flash",
        "gemini-3.1-flash-lite",
        "gemini-flash-lite-latest",
        "gemini-flash-latest"
    )
    val dropdownModels = when (provider) {
        AiProvider.GEMINI -> if (availableModels.isNotEmpty()) availableModels else defaultGeminiSuggestions
        AiProvider.OPENAI_COMPAT -> if (availableModels.isNotEmpty()) availableModels else listOf(
            "llama-3.3-70b-versatile",
            "llama-3.1-8b-instant",
            "gpt-4o-mini"
        )
        AiProvider.OLLAMA -> availableModels
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Motor de IA (Sin PC o Ollama)",
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Elige Google Gemini o Groq/API para responder 24/7 directo desde tu teléfono sin encender la PC, o usa tu servidor Ollama local.",
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // Provider Selector
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AiProvider.entries.forEach { item ->
                val selected = provider == item
                FilterChip(
                    selected = selected,
                    onClick = {
                        if (!selected) {
                            onUpdateSettings(settings.copy(aiProvider = item.name))
                        }
                    },
                    label = {
                        Text(
                            text = item.shortLabel,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Connection Status Banner
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = when {
                    ollamaStatus == null -> MaterialTheme.colorScheme.surfaceVariant
                    ollamaStatus.isSuccess -> Color(0xFFE8F5E9)
                    else -> Color(0xFFFFEBEE)
                }
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = when {
                            ollamaStatus == null -> Icons.Default.Share
                            ollamaStatus.isSuccess -> Icons.Default.CheckCircle
                            else -> Icons.Default.Warning
                        },
                        contentDescription = null,
                        tint = when {
                            ollamaStatus == null -> MaterialTheme.colorScheme.primary
                            ollamaStatus.isSuccess -> Color(0xFF2E7D32)
                            else -> Color(0xFFC62828)
                        }
                    )
                    Column {
                        Text(
                            text = when {
                                ollamaStatus == null -> "${provider.displayName} · Sin verificar"
                                ollamaStatus.isSuccess -> "Conexión Exitosa (${ollamaStatus.latencyMs} ms)"
                                else -> "Fallo de Conexión"
                            },
                            fontWeight = FontWeight.Bold,
                            color = when {
                                ollamaStatus == null -> MaterialTheme.colorScheme.onSurfaceVariant
                                ollamaStatus.isSuccess -> Color(0xFF1B5E20)
                                else -> Color(0xFFB71C1C)
                            }
                        )
                        if (ollamaStatus != null && !ollamaStatus.isSuccess) {
                            Text(
                                text = ollamaStatus.errorMessage ?: "Error desconocido",
                                fontSize = 12.sp,
                                color = Color(0xFFC62828)
                            )
                        } else if (ollamaStatus?.isSuccess == true) {
                            Text(
                                text = "Modelos disponibles: ${ollamaStatus.models.size} · Activo: ${settings.activeModelName()}",
                                fontSize = 12.sp,
                                color = Color(0xFF2E7D32)
                            )
                        }
                    }
                }
            }
        }

        // Provider-specific Configuration Card
        when (provider) {
            AiProvider.GEMINI -> {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = "Google Gemini API (100% en tu teléfono)",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        )
                        Text(
                            text = "Tu clave se guarda únicamente de forma local en este teléfono. No necesitas Tailscale ni PC encendida.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        OutlinedTextField(
                            value = geminiKey,
                            onValueChange = {
                                geminiKey = it
                                onUpdateSettings(settings.copy(geminiApiKey = it.trim()))
                            },
                            label = { Text("API Key de Google Gemini") },
                            placeholder = { Text("AIzaSy...") },
                            singleLine = true,
                            visualTransformation = if (showGeminiKey) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showGeminiKey = !showGeminiKey }) {
                                    Icon(Icons.Default.Lock, contentDescription = "Mostrar/Ocultar clave")
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )

                        ExposedDropdownMenuBox(
                            expanded = isModelDropdownExpanded,
                            onExpandedChange = { isModelDropdownExpanded = it }
                        ) {
                            OutlinedTextField(
                                value = geminiModel,
                                onValueChange = {
                                    geminiModel = it
                                    onUpdateSettings(settings.copy(geminiModel = it.trim()))
                                },
                                label = { Text("Modelo de Gemini") },
                                placeholder = { Text("gemini-3.5-flash-lite") },
                                trailingIcon = {
                                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = isModelDropdownExpanded)
                                },
                                singleLine = true,
                                modifier = Modifier
                                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable)
                                    .fillMaxWidth()
                            )

                            ExposedDropdownMenu(
                                expanded = isModelDropdownExpanded,
                                onDismissRequest = { isModelDropdownExpanded = false }
                            ) {
                                dropdownModels.forEach { modelName ->
                                    DropdownMenuItem(
                                        text = { Text(modelName) },
                                        onClick = {
                                            geminiModel = modelName
                                            onUpdateSettings(settings.copy(geminiModel = modelName))
                                            isModelDropdownExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        Text(
                            text = "Recomendado: gemini-3.5-flash-lite (responde en ~1 segundo con respaldo automático si hay alta demanda).",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            AiProvider.OPENAI_COMPAT -> {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(
                            text = "API Compatible con OpenAI (Groq / OpenRouter)",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp
                        )

                        OutlinedTextField(
                            value = openAiUrl,
                            onValueChange = {
                                openAiUrl = it
                                onUpdateSettings(settings.copy(openAiBaseUrl = it.trim()))
                            },
                            label = { Text("Base URL") },
                            placeholder = { Text("https://api.groq.com/openai/v1") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = openAiKey,
                            onValueChange = {
                                openAiKey = it
                                onUpdateSettings(settings.copy(openAiApiKey = it.trim()))
                            },
                            label = { Text("API Key (Bearer)") },
                            placeholder = { Text("gsk_... o sk-...") },
                            singleLine = true,
                            visualTransformation = if (showOpenAiKey) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showOpenAiKey = !showOpenAiKey }) {
                                    Icon(Icons.Default.Lock, contentDescription = "Mostrar/Ocultar clave")
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )

                        ExposedDropdownMenuBox(
                            expanded = isModelDropdownExpanded,
                            onExpandedChange = { isModelDropdownExpanded = it }
                        ) {
                            OutlinedTextField(
                                value = openAiModel,
                                onValueChange = {
                                    openAiModel = it
                                    onUpdateSettings(settings.copy(openAiModel = it.trim()))
                                },
                                label = { Text("Modelo") },
                                placeholder = { Text("llama-3.3-70b-versatile") },
                                trailingIcon = {
                                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = isModelDropdownExpanded)
                                },
                                singleLine = true,
                                modifier = Modifier
                                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable)
                                    .fillMaxWidth()
                            )

                            ExposedDropdownMenu(
                                expanded = isModelDropdownExpanded,
                                onDismissRequest = { isModelDropdownExpanded = false }
                            ) {
                                dropdownModels.forEach { modelName ->
                                    DropdownMenuItem(
                                        text = { Text(modelName) },
                                        onClick = {
                                            openAiModel = modelName
                                            onUpdateSettings(settings.copy(openAiModel = modelName))
                                            isModelDropdownExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            AiProvider.OLLAMA -> {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        OutlinedTextField(
                            value = host,
                            onValueChange = {
                                host = it
                                onUpdateSettings(settings.copy(serverHost = it))
                            },
                            label = { Text("IP / Host del Servidor (Tailscale o LAN)") },
                            placeholder = { Text("100.64.0.1 o mi-pc.tailscale.net") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedTextField(
                                value = port,
                                onValueChange = {
                                    port = it
                                    val intPort = it.toIntOrNull() ?: settings.serverPort
                                    onUpdateSettings(settings.copy(serverPort = intPort))
                                },
                                label = { Text("Puerto") },
                                placeholder = { Text("11434") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )

                            OutlinedTextField(
                                value = endpoint,
                                onValueChange = {
                                    endpoint = it
                                    onUpdateSettings(settings.copy(apiEndpoint = it))
                                },
                                label = { Text("Endpoint") },
                                placeholder = { Text("/api/chat") },
                                singleLine = true,
                                modifier = Modifier.weight(1.5f)
                            )
                        }

                        Text(
                            text = "URL Completa: ${settings.buildFullUrl()}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        ExposedDropdownMenuBox(
                            expanded = isModelDropdownExpanded,
                            onExpandedChange = { isModelDropdownExpanded = it }
                        ) {
                            OutlinedTextField(
                                value = model,
                                onValueChange = {
                                    model = it
                                    onUpdateSettings(settings.copy(selectedModel = it))
                                },
                                label = { Text("Nombre del Modelo Ollama") },
                                placeholder = { Text("livan:latest, llama3.2...") },
                                trailingIcon = {
                                    if (dropdownModels.isNotEmpty()) {
                                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = isModelDropdownExpanded)
                                    }
                                },
                                singleLine = true,
                                modifier = Modifier
                                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable)
                                    .fillMaxWidth()
                            )

                            if (dropdownModels.isNotEmpty()) {
                                ExposedDropdownMenu(
                                    expanded = isModelDropdownExpanded,
                                    onDismissRequest = { isModelDropdownExpanded = false }
                                ) {
                                    dropdownModels.forEach { modelName ->
                                        DropdownMenuItem(
                                            text = { Text(modelName) },
                                            onClick = {
                                                model = modelName
                                                onUpdateSettings(settings.copy(selectedModel = modelName))
                                                isModelDropdownExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Advanced Options: Timeout & Context
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Tiempo de espera (Timeout)", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("${timeoutSeconds}s", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    }
                    Slider(
                        value = timeoutSeconds.toFloat(),
                        onValueChange = {
                            timeoutSeconds = it.roundToInt()
                            onUpdateSettings(settings.copy(timeoutSeconds = timeoutSeconds))
                        },
                        valueRange = 5f..60f,
                        steps = 10
                    )
                }

                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Mensajes de contexto previo", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("$maxContext", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    }
                    Slider(
                        value = maxContext.toFloat(),
                        onValueChange = {
                            maxContext = it.roundToInt()
                            onUpdateSettings(settings.copy(maxContextMessages = maxContext))
                        },
                        valueRange = 1f..15f,
                        steps = 13
                    )
                }
            }
        }

        // Test & Fetch Button
        Button(
            onClick = onTestOllama,
            enabled = !isTestingOllama,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(14.dp)
        ) {
            if (isTestingOllama) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text("Verificando conexión...")
            } else {
                Icon(Icons.Default.Refresh, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Probar Conexión y Listar Modelos")
            }
        }

        Spacer(modifier = Modifier.height(40.dp))
    }
}
