@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package ru.kodnovorossii.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import ru.kodnovorossii.app.AppViewModel
import ru.kodnovorossii.app.data.ApiException
import ru.kodnovorossii.app.ui.components.*
import ru.kodnovorossii.app.ui.components.Card
import java.util.Locale
import java.util.UUID

private data class CompanyReceipt(val id: Int, val status: String)
private data class CompanyHistory(val id: Int, val name: String, val status: String, val moderation_note: String? = null)

@Composable
fun CompanyScreen(vm: AppViewModel, nav: NavController) {
    val account by vm.user.collectAsStateWithLifecycle()
    val server by vm.server.collectAsStateWithLifecycle()
    val bundle by vm.bundle.collectAsStateWithLifecycle()
    val loc by vm.location.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var guest by rememberSaveable { mutableStateOf(account == null) }
    var name by rememberSaveable { mutableStateOf("") }
    var city by rememberSaveable { mutableStateOf("") }
    var address by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var contact by rememberSaveable { mutableStateOf("") }
    var website by rememberSaveable { mutableStateOf("") }
    var categoryId by rememberSaveable { mutableIntStateOf(0) }
    var lat by rememberSaveable { mutableStateOf("") }
    var lng by rememberSaveable { mutableStateOf("") }
    var consent by rememberSaveable { mutableStateOf(false) }
    var receipt by rememberSaveable { mutableIntStateOf(0) }
    var requestId by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    var fingerprint by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var history by remember { mutableStateOf<List<CompanyHistory>>(emptyList()) }
    var historyError by remember { mutableStateOf<String?>(null) }
    var historyRefresh by remember { mutableIntStateOf(0) }
    var categoryMenu by remember { mutableStateOf(false) }
    var showMap by rememberSaveable { mutableStateOf(false) }
    val categories = remember(bundle) { vm.verticals().flatMap { it.categories.orEmpty() }.distinctBy { it.id } }
    val latitude = lat.trim().replace(',', '.').toDoubleOrNull()
    val longitude = lng.trim().replace(',', '.').toDoubleOrNull()
    val validPoint = latitude != null && longitude != null && latitude in -85.0..85.0 && longitude in -180.0..180.0 &&
        (latitude != 0.0 || longitude != 0.0)
    val selectedPoint = if (validPoint) GeoPoint(latitude!!, longitude!!) else null
    val canSend = server.isNotBlank() && (guest || account != null) && !busy && categoryId in categories.map { it.id } &&
        name.trim().length >= 2 && city.trim().length >= 2 && address.trim().length >= 3 &&
        description.trim().length >= 10 && contact.trim().length >= 5 && validPoint && consent &&
        (website.isBlank() || website.startsWith("https://") || website.startsWith("http://"))

    LaunchedEffect(account?.id, server, receipt, historyRefresh) {
        history = emptyList(); historyError = null
        if (account != null && server.isNotEmpty()) {
            try { history = vm.api.get("/api/me/companies") }
            catch (e: ApiException) { historyError = e.message ?: "Не удалось загрузить заявки" }
        }
    }

    fun resetForm() {
        name = ""; city = ""; address = ""; description = ""; contact = ""; website = ""
        categoryId = 0; lat = ""; lng = ""; consent = false; error = null; receipt = 0
        requestId = UUID.randomUUID().toString(); fingerprint = ""
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 26.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item { BackBar("Добавить компанию", { nav.popBackStack() }) }
        item {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (receipt > 0) {
                    Card {
                        Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
                        Text("Заявка №$receipt принята", style = MaterialTheme.typography.headlineMedium)
                        Text("Компания появится в каталоге после проверки. Сохраните номер заявки.")
                        Button(onClick = { resetForm() }, modifier = Modifier.fillMaxWidth()) { Text("Добавить ещё компанию") }
                    }
                } else {
                    Text("Расскажите о вашем бизнесе", style = MaterialTheme.typography.headlineMedium)
                    Text("Регистрация не обязательна. Перед публикацией данные проверит оператор.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = guest, onClick = { guest = true }, label = { Text("Без регистрации") })
                        FilterChip(selected = !guest, onClick = { guest = false }, label = { Text("С аккаунтом") })
                    }
                    if (!guest) {
                        if (account == null) OutlinedButton(onClick = { nav.navigate("profile") }) { Text("Войти / зарегистрироваться") }
                        else Text("Заявка от: ${account?.name}", style = MaterialTheme.typography.bodyMedium)
                    }
                    if (server.isBlank()) {
                        Card {
                            Text("Сервер не подключён", style = MaterialTheme.typography.titleMedium)
                            Text("Для отправки заявки нужен адрес мобильного API.")
                            OutlinedButton(onClick = { nav.navigate("settings") }) { Text("Настроить сервер") }
                        }
                    }
                    OutlinedTextField(name, { name = it.take(160) }, label = { Text("Название компании *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Box {
                        OutlinedButton(onClick = { categoryMenu = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = RoundedCornerShape(14.dp)) {
                            Text(categories.firstOrNull { it.id == categoryId }?.name ?: "Выбрать категорию *", modifier = Modifier.weight(1f))
                            Icon(Icons.Filled.ArrowDropDown, null)
                        }
                        DropdownMenu(expanded = categoryMenu, onDismissRequest = { categoryMenu = false },
                            modifier = Modifier.heightIn(max = 360.dp)) {
                            categories.forEach { category ->
                                DropdownMenuItem(text = { Text(category.name) }, onClick = { categoryId = category.id; categoryMenu = false })
                            }
                        }
                    }
                    OutlinedTextField(city, { city = it.take(120) }, label = { Text("Город / населённый пункт *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(address, { address = it.take(300) }, label = { Text("Адрес *") }, modifier = Modifier.fillMaxWidth())
                    OutlinedButton(onClick = { showMap = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.Map, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(if (validPoint) "Изменить точку на карте" else "Выбрать точку на карте *")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(lat, { lat = it.take(25) }, label = { Text("Широта") }, singleLine = true, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                        OutlinedTextField(lng, { lng = it.take(25) }, label = { Text("Долгота") }, singleLine = true, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                    }
                    Text("Вне встроенной карты укажите координаты вручную.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(description, { description = it.take(2000) }, label = { Text("Описание и услуги *") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(website, { website = it.take(300) }, label = { Text("Сайт (необязательно)") }, singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                    OutlinedTextField(contact, { contact = it.take(254) }, label = { Text("Телефон или e-mail для связи *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text("Контакт увидит только оператор, он не публикуется в каталоге.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = consent, onCheckedChange = { consent = it })
                        Text("Согласен на передачу данных оператору и публикацию сведений о компании после проверки.", style = MaterialTheme.typography.bodyMedium)
                    }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Button(enabled = canSend, modifier = Modifier.fillMaxWidth().height(54.dp), onClick = {
                        if (!canSend) return@Button
                        if (!guest && vm.prefs.token.isNullOrBlank()) {
                            error = "Сессия истекла. Войдите снова или отправьте как гость."
                            return@Button
                        }
                        val payload = mapOf("name" to name.trim(), "category_id" to categoryId, "city" to city.trim(),
                            "address" to address.trim(), "description" to description.trim(), "contact" to contact.trim(),
                            "website" to website.trim(), "lat" to latitude!!, "lng" to longitude!!, "consent" to true)
                        val json = vm.api.gson.toJson(payload)
                        val key = "${server}:${if (guest) 0 else account?.id}:${java.security.MessageDigest.getInstance("SHA-256").digest(json.toByteArray()).joinToString("") { "%02x".format(it) }}"
                        if (fingerprint != key) { requestId = UUID.randomUUID().toString(); fingerprint = key }
                        busy = true; error = null
                        scope.launch {
                            try {
                                val response = vm.api.raw("POST", "/api/companies/submissions", json,
                                    token = if (guest) "" else vm.prefs.token.orEmpty(), server = server, requestId = requestId)
                                val result = vm.api.gson.fromJson(response, CompanyReceipt::class.java)
                                if (result.id <= 0 || result.status != "pending") throw IllegalStateException("Нет подтверждения от сервера")
                                receipt = result.id
                                vm.say("Заявка отправлена на проверку")
                            } catch (e: ApiException) { error = e.message ?: "Не удалось отправить заявку. Повторите попытку." }
                            catch (e: kotlinx.coroutines.CancellationException) { throw e }
                            catch (e: Exception) { error = "Не удалось получить подтверждение. Повторите попытку." }
                            finally { busy = false }
                        }
                    }) { if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary) else Text("Отправить заявку") }
                }
            }
        }
        if (account != null) {
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Мои заявки", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    IconButton(onClick = { historyRefresh++ }) { Icon(Icons.Filled.Refresh, "Обновить") }
                }
                historyError?.let { Text(it, modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error) }
                if (history.isEmpty() && historyError == null) Text("Нет заявок в аккаунте", modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(history, key = { it.id }) { row ->
                Card(Modifier.padding(horizontal = 16.dp)) {
                    Text(row.name, style = MaterialTheme.typography.titleMedium)
                    Text("№${row.id} · " + when (row.status) { "approved" -> "Опубликована"; "rejected" -> "Отклонена"; else -> "На проверке" })
                    row.moderation_note?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
    }
    if (showMap) {
        val pinColor = MaterialTheme.colorScheme.primary.toArgb()
        ModalBottomSheet(onDismissRequest = { showMap = false }) {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Точка компании", style = MaterialTheme.typography.titleLarge)
                Text("Нажмите на карту в нужном месте. Координаты можно уточнить вручную.")
                AppMap(selectedPoint?.let { listOf(MapPin(1, it.latitude, it.longitude, pinColor, "Компания")) }.orEmpty(),
                    Modifier.fillMaxWidth().height(320.dp), cluster = false, onPick = { point ->
                        lat = String.format(Locale.US, "%.6f", point.latitude); lng = String.format(Locale.US, "%.6f", point.longitude)
                    }, me = loc?.let { GeoPoint(it.first, it.second) })
                if (validPoint) Text("$lat, $lng")
                Button(onClick = { showMap = false }, enabled = validPoint, modifier = Modifier.fillMaxWidth()) { Text("Подтвердить точку") }
                Spacer(Modifier.height(18.dp))
            }
        }
    }
}
