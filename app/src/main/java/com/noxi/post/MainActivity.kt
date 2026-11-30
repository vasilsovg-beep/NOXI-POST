package com.noxi.post

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private val bg = Color(0xFF0B0D12)
private val panel = Color(0xFF151923)
private val accent = Color(0xFF9B7BFF)
private val muted = Color(0xFF9299AA)

data class ParcelItem(val carrier: String, val number: String, val status: String = "Добавлено — нажми обновить", val details: String = "")

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { NoxiPost(this) }
    }
}

private fun loadItems(ctx: Context): List<ParcelItem> {
    val raw = ctx.getSharedPreferences("noxi_post", 0).getString("items", "[]") ?: "[]"
    return try {
        val a = JSONArray(raw)
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            ParcelItem(o.optString("carrier"), o.optString("number"), o.optString("status"), o.optString("details"))
        }
    } catch (_: Exception) { emptyList() }
}

private fun saveItems(ctx: Context, list: List<ParcelItem>) {
    val a = JSONArray()
    list.forEach { p ->
        a.put(JSONObject().put("carrier", p.carrier).put("number", p.number).put("status", p.status).put("details", p.details))
    }
    ctx.getSharedPreferences("noxi_post", 0).edit().putString("items", a.toString()).apply()
}

private suspend fun trackNova(key: String, number: String): Pair<String, String> = withContext(Dispatchers.IO) {
    val body = JSONObject()
        .put("apiKey", key)
        .put("modelName", "TrackingDocument")
        .put("calledMethod", "getStatusDocuments")
        .put("methodProperties", JSONObject().put("Documents", JSONArray().put(JSONObject().put("DocumentNumber", number))))
    val c = URL("https://api.novaposhta.ua/v2.0/json/").openConnection() as HttpURLConnection
    try {
        c.requestMethod = "POST"
        c.connectTimeout = 15000
        c.readTimeout = 15000
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val stream = if (c.responseCode in 200..299) c.inputStream else c.errorStream
        val root = JSONObject(stream.bufferedReader().use { it.readText() })
        val data = root.optJSONArray("data")
        if (!root.optBoolean("success") || data == null || data.length() == 0) {
            val errors = root.optJSONArray("errors")
            throw IllegalStateException(if (errors != null && errors.length() > 0) errors.optString(0) else "Не удалось получить статус")
        }
        val d = data.getJSONObject(0)
        val status = d.optString("Status", "Статус не указан")
        val details = listOf(d.optString("CityRecipient"), d.optString("WarehouseRecipient"), d.optString("DateCreated"))
            .filter { it.isNotBlank() && it != "null" }.joinToString(" • ")
        Pair(status, details)
    } finally { c.disconnect() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoxiPost(ctx: Context) {
    val prefs = remember { ctx.getSharedPreferences("noxi_post", 0) }
    var parcels by remember { mutableStateOf(loadItems(ctx)) }
    var carrier by remember { mutableStateOf("Новая почта") }
    var number by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    var apiKey by remember { mutableStateOf(prefs.getString("nova_key", "") ?: "") }
    var message by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val carriers = listOf("Новая почта", "Meest", "Укрпочта")
    fun persist(list: List<ParcelItem>) { parcels = list; saveItems(ctx, list) }

    MaterialTheme(colorScheme = darkColorScheme(primary = accent, background = bg, surface = panel, onSurface = Color.White)) {
        Scaffold(containerColor = bg) { inset ->
            LazyColumn(Modifier.fillMaxSize().padding(inset), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(46.dp).background(accent, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Inventory2, null, tint = Color.White)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("NOXI POST", fontSize = 23.sp, fontWeight = FontWeight.Black)
                            Text("ТВОИ ПОСЫЛКИ В ОДНОМ МЕСТЕ", fontSize = 9.sp, color = muted)
                        }
                        IconButton(onClick = { settings = true }) { Icon(Icons.Default.Settings, "Настройки", tint = muted) }
                    }
                }
                item {
                    Column(Modifier.fillMaxWidth().background(panel, RoundedCornerShape(22.dp)).padding(17.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                        Text("Отследить посылку", fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }) {
                            OutlinedTextField(value = carrier, onValueChange = {}, readOnly = true, label = { Text("Перевозчик") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) }, modifier = Modifier.fillMaxWidth().menuAnchor())
                            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                carriers.forEach { c -> DropdownMenuItem(text = { Text(c) }, onClick = { carrier = c; expanded = false }) }
                            }
                        }
                        OutlinedTextField(value = number, onValueChange = { number = it }, modifier = Modifier.fillMaxWidth(),
                            label = { Text("Номер накладной") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii))
                        Button(onClick = {
                            val n = number.trim()
                            if (n.length < 5) message = "Проверь номер накладной."
                            else if (parcels.any { it.carrier == carrier && it.number == n }) message = "Уже добавлено."
                            else { persist(listOf(ParcelItem(carrier, n)) + parcels); number = ""; message = "Посылка сохранена на телефоне." }
                        }, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp)) {
                            Icon(Icons.Default.Add, null); Spacer(Modifier.width(7.dp)); Text("Добавить посылку")
                        }
                        if (message.isNotBlank()) Text(message, color = muted, fontSize = 12.sp)
                    }
                }
                item { Row(verticalAlignment = Alignment.CenterVertically) { Text("Мои посылки", fontSize = 20.sp, fontWeight = FontWeight.Bold); Spacer(Modifier.weight(1f)); Text(parcels.size.toString(), color = accent) } }
                if (parcels.isEmpty()) {
                    item {
                        Column(Modifier.fillMaxWidth().background(panel, RoundedCornerShape(20.dp)).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.LocalShipping, null, tint = accent, modifier = Modifier.size(34.dp))
                            Text("Пока здесь пусто", fontWeight = FontWeight.SemiBold)
                            Text("Добавленные отправления появятся здесь.", color = muted, fontSize = 13.sp)
                        }
                    }
                } else {
                    items(parcels, key = { it.carrier + it.number }) { p ->
                        Column(Modifier.fillMaxWidth().background(panel, RoundedCornerShape(18.dp)).padding(15.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) { Text(p.carrier, fontWeight = FontWeight.Bold); Text(p.number, color = muted, fontSize = 12.sp) }
                                IconButton(enabled = loading != p.number, onClick = {
                                    if (p.carrier != "Новая почта") message = "API этого перевозчика добавим в следующем обновлении."
                                    else if (apiKey.isBlank()) { settings = true; message = "Добавь API-ключ Новой почты." }
                                    else scope.launch {
                                        loading = p.number
                                        try {
                                            val result = trackNova(apiKey, p.number)
                                            persist(parcels.map { if (it.carrier == p.carrier && it.number == p.number) it.copy(status = result.first, details = result.second) else it })
                                            message = "Статус обновлён."
                                        } catch (e: Exception) { message = "Ошибка: " + (e.message ?: "запрос не выполнен") }
                                        finally { loading = "" }
                                    }
                                }) {
                                    if (loading == p.number) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                    else Icon(Icons.Default.Refresh, "Обновить", tint = accent)
                                }
                            }
                            Text(p.status, color = accent, fontSize = 13.sp)
                            if (p.details.isNotBlank()) Text(p.details, color = muted, fontSize = 11.sp)
                            TextButton(onClick = { persist(parcels.filterNot { it.carrier == p.carrier && it.number == p.number }) }) { Text("Удалить", color = muted) }
                        }
                    }
                }
                item { Text("Версия 0.2.0 • Локальное сохранение • API Новой почты", color = muted, fontSize = 11.sp) }
            }
        }
        if (settings) {
            var keyText by remember { mutableStateOf(apiKey) }
            AlertDialog(
                onDismissRequest = { settings = false },
                title = { Text("API Новой почты") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Вставь личный API-ключ из кабинета Новой почты → Настройки → Безопасность → API 2.0.", fontSize = 13.sp)
                        OutlinedTextField(value = keyText, onValueChange = { keyText = it }, label = { Text("API-ключ") },
                            visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth())
                        Text("Ключ хранится в настройках приложения на этом телефоне. Не публикуй его.", color = muted, fontSize = 11.sp)
                    }
                },
                confirmButton = { TextButton(onClick = { apiKey = keyText.trim(); prefs.edit().putString("nova_key", apiKey).apply(); settings = false }) { Text("Сохранить") } },
                dismissButton = { TextButton(onClick = { settings = false }) { Text("Отмена") } }
            )
        }
    }
}
