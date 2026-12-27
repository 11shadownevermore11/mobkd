package ru.kodnovorossii.app

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ru.kodnovorossii.app.data.Api
import ru.kodnovorossii.app.data.ApiException
import ru.kodnovorossii.app.data.ApiConfig
import ru.kodnovorossii.app.data.BundleDto
import ru.kodnovorossii.app.data.CacheEntity
import ru.kodnovorossii.app.data.CategoryDto
import ru.kodnovorossii.app.data.FavoriteEntity
import ru.kodnovorossii.app.data.Geo
import ru.kodnovorossii.app.data.KodDb
import ru.kodnovorossii.app.data.LoginResponse
import ru.kodnovorossii.app.data.PendingEntity
import ru.kodnovorossii.app.data.PlaceDto
import ru.kodnovorossii.app.data.Prefs
import ru.kodnovorossii.app.data.UserDto
import ru.kodnovorossii.app.data.VerticalDto
import ru.kodnovorossii.app.geo.GeoWorker
import java.util.concurrent.TimeUnit
import java.util.UUID
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.kodnovorossii.app.data.LocalCompanyRecord
import ru.kodnovorossii.app.data.SavedRouteDto
import ru.kodnovorossii.app.data.SavedStopDto
import ru.kodnovorossii.app.data.RefDto
import ru.kodnovorossii.app.data.PlaceExtra

/** Единое состояние приложения. Данные берутся из офлайн-пакета (Room), сеть — только для обновления и отправки. */
class AppViewModel(app: Application) : AndroidViewModel(app) {
    val prefs = Prefs(app)
    val api = Api(prefs)
    private val db = KodDb.get(app)
    private val gson = api.gson

    private val localLock = Mutex()
    private var baseBundle: BundleDto? = null
    val localCompanies = MutableStateFlow<List<LocalCompanyRecord>>(emptyList())
    val localRoutes = MutableStateFlow<List<SavedRouteDto>>(emptyList())
    val localProfile = MutableStateFlow(prefs.localProfileName)
    val bundle = MutableStateFlow<BundleDto?>(null)
    val syncing = MutableStateFlow(false)
    val online = MutableStateFlow(false)
    val server = MutableStateFlow(prefs.server)
    val user = MutableStateFlow<UserDto?>(prefs.userJson?.let { runCatching { gson.fromJson(it, UserDto::class.java) }.getOrNull() })
    val theme = MutableStateFlow(prefs.theme)
    val proMode = MutableStateFlow(prefs.proMode)
    val location = MutableStateFlow<Pair<Double, Double>?>(null)
    val locationSearching = MutableStateFlow(false)
    val locationAccuracy = MutableStateFlow<Float?>(null)
    val locationStatus = MutableStateFlow("Местоположение не определено")
    private fun applyFix(l: android.location.Location) {
        location.value = l.latitude to l.longitude
        locationAccuracy.value = l.accuracy.takeIf { l.hasAccuracy() }
        val accuracy = locationAccuracy.value?.let { " · ±${it.toInt().coerceAtLeast(1)} м" }.orEmpty()
        locationStatus.value = (if (Geo.isCached(l)) "Последняя известная позиция" else "Местоположение определено") + accuracy
    }
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 8)

    val favorites: StateFlow<List<FavoriteEntity>> = db.favorites().observe().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val favoriteIds: StateFlow<Set<Int>> = favorites.map { l -> l.map { it.placeId }.toSet() }.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())
    val pendingCount: StateFlow<Int> = combine(db.pending().observe(), server, user) { entries, origin, account ->
        entries.count { origin.isNotEmpty() && it.server == origin && it.accountId == (account?.id ?: 0) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, 0)

    private val connectivity = app.getSystemService(ConnectivityManager::class.java)
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { sync(silent = true) }
    }

    init {
        viewModelScope.launch {
            loadLocal()
            loadCatalog(server.value)
            sync(silent = true)
            runCatching { connectivity?.registerDefaultNetworkCallback(networkCallback) }
        }
        Geo.lastKnown(app)?.let(::applyFix)
        scheduleGeo()
    }

    override fun onCleared() {
        runCatching { connectivity?.unregisterNetworkCallback(networkCallback) }
        super.onCleared()
    }

    // ---------- Справочники ----------
    fun verticals(): List<VerticalDto> = bundle.value?.config?.verticals.orEmpty().filter { it.enabled }
    fun vertical(slug: String?): VerticalDto? = verticals().firstOrNull { it.slug == slug }
    fun categories(): Map<Int, CategoryDto> = verticals().flatMap { it.categories.orEmpty() }.associateBy { it.id }
    fun places(): List<PlaceDto> = bundle.value?.places.orEmpty()
    fun place(id: Int): PlaceDto? = places().firstOrNull { it.id == id }
    fun say(msg: String) { messages.tryEmit(msg) }

    private suspend fun loadLocal() {
        localCompanies.value = db.cache().get("local:companies:v1")?.let {
            runCatching { gson.fromJson<List<LocalCompanyRecord>>(it.json, object : TypeToken<List<LocalCompanyRecord>>() {}.type) }.getOrNull()
        }.orEmpty()
        localRoutes.value = db.cache().get("local:routes:v1")?.let {
            runCatching { gson.fromJson<List<SavedRouteDto>>(it.json, object : TypeToken<List<SavedRouteDto>>() {}.type) }.getOrNull()
        }.orEmpty()
    }

    private fun mergeCatalog() {
        val b = baseBundle ?: return
        val personal = localCompanies.value.map { it.place }
        val config = b.config?.let { cfg ->
            cfg.copy(verticals = cfg.verticals?.map { v ->
                v.copy(count = v.count + personal.count { it.vertical?.slug == v.slug })
            })
        }
        bundle.value = b.copy(places = b.places.orEmpty() + personal, config = config)
    }

    private suspend fun loadCatalog(origin: String) {
        val cached = db.cache().get("bundle:$origin")?.json?.let {
            runCatching { gson.fromJson(it, BundleDto::class.java) }.getOrNull()
        }?.takeIf { it.places != null }
        val loaded = cached ?: getApplication<Application>().assets.open("bundle.json").bufferedReader().use {
            gson.fromJson(it, BundleDto::class.java)
        }
        if (origin == server.value) {
            baseBundle = loaded
            mergeCatalog()
        }
    }

    fun setLocalProfile(name: String) {
        val value = name.trim().take(80)
        prefs.localProfileName = value
        localProfile.value = value
    }

    suspend fun saveLocalCompany(name: String, categoryId: Int, city: String, address: String,
                                 description: String, contact: String, website: String,
                                 lat: Double, lng: Double, owner: String?): Int = localLock.withLock {
        val category = categories()[categoryId] ?: error("Выберите категорию")
        val vertical = verticals().firstOrNull { v -> v.categories.orEmpty().any { it.id == categoryId } }
            ?: error("Выберите направление")
        require(name.trim().length >= 2 && city.trim().length >= 2 && address.trim().length >= 3)
        require(description.trim().length >= 10 && lat in -85.0..85.0 && lng in -180.0..180.0 && (lat != 0.0 || lng != 0.0))
        val id = (localCompanies.value.maxOfOrNull { it.place.id } ?: 10_000_000) + 1
        val p = PlaceDto(id = id, slug = "local-$id", name = name.trim(),
            city = city.trim(), address = address.trim(), short = description.trim().take(140),
            description = description.trim(), lat = lat, lng = lng, status = "open",
            vertical = RefDto(vertical.id, vertical.slug, vertical.name, vertical.color, vertical.icon),
            category = RefDto(category.id, category.slug, category.name, icon = category.icon),
            labels = listOf("На устройстве"), website = website.trim().ifBlank { null },
            phone = contact.trim().takeIf { it.isNotBlank() && '@' !in it },
            email = contact.trim().takeIf { '@' in it })
        val records = localCompanies.value + LocalCompanyRecord(p, owner?.trim()?.ifBlank { null }, System.currentTimeMillis())
        db.cache().put(CacheEntity("local:companies:v1", gson.toJson(records), System.currentTimeMillis()))
        localCompanies.value = records
        mergeCatalog()
        id
    }

    fun saveLocalRoute(title: String, places: List<PlaceDto>, car: Boolean) = viewModelScope.launch {
        if (places.isEmpty()) return@launch
        try {
            localLock.withLock {
                val id = (localRoutes.value.maxOfOrNull { it.id } ?: 0) + 1
                val records = localRoutes.value + SavedRouteDto(id, title.trim().ifBlank { "Мой маршрут" },
                    if (car) "car" else "walk", places.map { SavedStopDto(it.id) })
                db.cache().put(CacheEntity("local:routes:v1", gson.toJson(records), System.currentTimeMillis()))
                localRoutes.value = records
            }
            say("Маршрут сохранён на устройстве")
        } catch (_: Exception) { say("Не удалось сохранить маршрут") }
    }

    fun isLocalPlace(id: Int) = localCompanies.value.any { it.place.id == id }

    fun changeServer(input: String) = viewModelScope.launch {
        val origin = ApiConfig.normalize(input)
        if (origin == null) {
            say("Укажите HTTPS-адрес без порта и пути")
            return@launch
        }
        if (syncing.value) return@launch
        syncing.value = true
        try {
            if (origin.isNotEmpty()) {
                val status = api.raw("GET", "/health", server = origin, token = "")
                if (gson.fromJson(status, Map::class.java)["service"] != "kod-mobile") {
                    say("По этому адресу не найден мобильный сервер")
                    return@launch
                }
            }
            prefs.server = origin
            server.value = origin
            online.value = false
            user.value = prefs.userJson?.let { gson.fromJson(it, UserDto::class.java) }
            loadCatalog(origin)
        } catch (_: Exception) {
            say("Не удалось подключиться к мобильному серверу")
            return@launch
        } finally {
            syncing.value = false
        }
        sync()
    }

    // ---------- Синхронизация ----------
    fun sync(silent: Boolean = false) = viewModelScope.launch {
        val origin = server.value
        if (syncing.value) return@launch
        if (origin.isEmpty()) {
            if (!silent) { loadCatalog(origin); say("Локальный каталог обновлён") }
            return@launch
        }
        syncing.value = true
        try {
            val text = api.raw("GET", "/api/sync/bundle", token = "", server = origin)
            val b = gson.fromJson(text, BundleDto::class.java)
            if (b.places == null) throw IllegalStateException("Некорректный каталог")
            db.cache().put(CacheEntity("bundle:$origin", text, System.currentTimeMillis()))
            baseBundle = b
            mergeCatalog()
            prefs.lastSync = System.currentTimeMillis()
            online.value = true
            refreshUser()
            flushPending(origin)
            syncFavorites()
            if (!silent) say("Данные обновлены: ${b.places.size} мест, ${b.events?.size ?: 0} событий")
        } catch (e: Exception) {
            online.value = false
            if (!silent) say("Нет связи с сервером — работаем на сохранённых данных")
        } finally {
            syncing.value = false
        }
    }

    private suspend fun flushPending(origin: String) {
        val token = prefs.token
        val accountId = user.value?.id ?: 0
        val queued = db.pending().all(origin, accountId).let {
            if (accountId == 0) it else (it + db.pending().all(origin, 0)).sortedBy { entry -> entry.id }
        }
        for (p in queued) {
            if (prefs.token != token || server.value != origin) return
            try {
                api.raw(p.method, p.path, p.body, token = if (p.accountId == 0) "" else token,
                    server = origin, requestId = p.requestId)
                db.pending().remove(p)
            } catch (e: ApiException) {
                if (e.code in listOf(0, 401, 429) || e.code >= 500) return
                db.pending().remove(p)
                if (p.path != "/api/analytics/event") say(e.message ?: "Отложенное действие отклонено")
            }
        }
    }

    fun sendOrQueue(method: String, path: String, body: Any, okMessage: String) = viewModelScope.launch {
        val origin = server.value
        if (origin.isEmpty()) {
            if (okMessage.isNotBlank()) say("Это действие требует сервера; каталог, карта и личные данные доступны офлайн")
            return@launch
        }
        val token = prefs.token.orEmpty()
        val accountId = user.value?.id ?: 0
        val json = gson.toJson(body)
        val requestId = UUID.randomUUID().toString()
        try {
            api.raw(method, path, json, token = token, server = origin, requestId = requestId)
            if (okMessage.isNotBlank()) say(okMessage)
        } catch (e: ApiException) {
            if (e.code == 0) {
                db.pending().add(PendingEntity(method = method, path = path, body = json,
                    createdAt = System.currentTimeMillis(), server = origin, accountId = accountId, requestId = requestId))
                if (okMessage.isNotBlank()) say("Нет сети — отправим после восстановления связи")
            } else say(e.message ?: "Ошибка")
        }
    }

    // ---------- Избранное (локально, без входа и без сети) ----------
    fun toggleFavorite(p: PlaceDto) = viewModelScope.launch {
        val existing = db.favorites().all().firstOrNull { it.placeId == p.id && !it.deleted }
        if (existing != null) {
            if (prefs.token != null && !isLocalPlace(p.id)) db.favorites().upsert(existing.copy(deleted = true, synced = false)) else db.favorites().hardDelete(p.id)
            say("Убрано из избранного")
        } else {
            db.favorites().upsert(FavoriteEntity(p.id, gson.toJson(p), System.currentTimeMillis()))
            say(if (online.value) "Добавлено в избранное" else "Добавлено в избранное офлайн")
        }
        if (prefs.token != null && !isLocalPlace(p.id)) runCatching { syncFavorites() }
    }

    private suspend fun syncFavorites() {
        val token = prefs.token ?: return
        val origin = server.value
        val all = db.favorites().all().filterNot { isLocalPlace(it.placeId) }
        val ids = all.filter { !it.deleted }.map { it.placeId }
        val removed = all.filter { it.deleted }.map { it.placeId }
        try {
            val r: Map<String, List<Double>> = api.post("/api/me/favorites/sync", mapOf("ids" to ids, "removed" to removed), token, origin)
            if (server.value != origin || prefs.token != token) return
            removed.forEach { db.favorites().hardDelete(it) }
            val server = r["ids"].orEmpty().map { it.toInt() }
            for (id in server) if (id !in ids) place(id)?.let { db.favorites().upsert(FavoriteEntity(id, gson.toJson(it), System.currentTimeMillis(), synced = true)) }
        } catch (_: Exception) { }
    }

    fun favoritePlaces(): List<PlaceDto> = favorites.value.mapNotNull { f -> place(f.placeId) ?: runCatching { gson.fromJson(f.json, PlaceDto::class.java) }.getOrNull() }

    // ---------- Аккаунт ----------
    suspend fun login(email: String, password: String, totp: String?): LoginResponse {
        val origin = server.value
        val r: LoginResponse = api.post("/api/auth/login", mapOf("email" to email, "password" to password, "totp" to totp?.ifBlank { null }))
        if (origin == server.value && r.token != null && r.user != null) setAuth(r.token, r.user)
        return r
    }

    suspend fun register(email: String, password: String, name: String) {
        val origin = server.value
        val r: LoginResponse = api.post("/api/auth/register", mapOf("email" to email, "password" to password, "name" to name))
        if (origin == server.value && r.token != null && r.user != null) setAuth(r.token, r.user)
    }

    suspend fun setup2fa(): Map<String, String> = api.post("/api/auth/2fa/setup")

    suspend fun enable2fa(secret: String, code: String) {
        val origin = server.value
        val r: LoginResponse = api.post("/api/auth/2fa/enable", mapOf("secret" to secret, "code" to code))
        if (origin == server.value && r.token != null && r.user != null) setAuth(r.token, r.user)
    }

    private fun setAuth(token: String, u: UserDto) {
        prefs.token = token
        prefs.userJson = gson.toJson(u)
        user.value = u
        sync(silent = true)
    }

    private suspend fun refreshUser() {
        if (prefs.token == null) return
        try {
            val u: UserDto = api.get("/api/auth/me")
            user.value = u; prefs.userJson = gson.toJson(u)
        } catch (e: ApiException) { if (e.code == 401) logout() }
    }

    fun logout() {
        val token = prefs.token
        val origin = server.value
        prefs.token = null
        prefs.userJson = null
        user.value = null
        if (token != null) viewModelScope.launch {
            runCatching { api.raw("POST", "/api/auth/logout", token = token, server = origin) }
        }
    }

    // ---------- Настройки ----------
    fun setTheme(t: String) { prefs.theme = t; theme.value = t }
    fun setPro(v: Boolean) { prefs.proMode = v; proMode.value = v }

    fun scheduleGeo() {
        val wm = WorkManager.getInstance(getApplication())
        if (prefs.geoEnabled) {
            val req = PeriodicWorkRequestBuilder<GeoWorker>(15, TimeUnit.MINUTES).build()
            wm.enqueueUniquePeriodicWork("geo", ExistingPeriodicWorkPolicy.UPDATE, req)
        } else wm.cancelUniqueWork("geo")
    }

    fun refreshLocation() {
        if (locationSearching.value) return
        val context = getApplication<Application>()
        if (!Geo.hasPermission(context)) {
            location.value = null
            locationAccuracy.value = null
            locationStatus.value = "Разрешите доступ к местоположению"
            say(locationStatus.value)
            return
        }
        if (!Geo.isEnabled(context)) {
            location.value = null
            locationAccuracy.value = null
            locationStatus.value = "Включите геолокацию в настройках Android"
            say(locationStatus.value)
            return
        }
        locationSearching.value = true
        locationStatus.value = "Ищем GPS…"
        viewModelScope.launch {
            try {
                val fix = Geo.current(context)
                if (fix != null) applyFix(fix) else {
                    location.value = null
                    locationAccuracy.value = null
                    locationStatus.value = if (Geo.finePermission(context)) "Нет сигнала GPS — попробуйте на открытом месте"
                        else "Для GPS без сети разрешите точное местоположение"
                    say(locationStatus.value)
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) {
                location.value = null
                locationAccuracy.value = null
                locationStatus.value = "Не удалось получить местоположение"
                say(locationStatus.value)
            } finally { locationSearching.value = false }
        }
    }

    /** Карточка: сначала сеть (свежие отзывы, слоты), при отсутствии сети — последний сохранённый ответ. */
    suspend fun placeExtra(id: Int): ru.kodnovorossii.app.data.PlaceExtra? {
        if (server.value.isBlank() || isLocalPlace(id)) {
            val b = bundle.value
            val p = place(id)
            return PlaceExtra(promos = b?.promos.orEmpty().filter { it.place_id == id },
                stories = b?.heritage.orEmpty().filter { it.place_id == id },
                events = b?.events.orEmpty().filter { it.place?.id == id },
                rating = p?.rating ?: 0.0, reviews_count = p?.reviews_count ?: 0)
        }
        val key = "place:${server.value}:${user.value?.id ?: 0}:$id"
        return try {
            val text = api.raw("GET", "/api/places/$id")
            db.cache().put(CacheEntity(key, text, System.currentTimeMillis()))
            gson.fromJson(text, ru.kodnovorossii.app.data.PlaceExtra::class.java)
        } catch (e: Exception) {
            db.cache().get(key)?.let { runCatching { gson.fromJson(it.json, ru.kodnovorossii.app.data.PlaceExtra::class.java) }.getOrNull() }
        }
    }

    suspend fun cachedGet(key: String, path: String): String? {
        val cacheKey = "$key:${server.value}:${user.value?.id ?: 0}"
        if (server.value.isBlank()) return null
        return try {
            val text = api.raw("GET", path)
            db.cache().put(CacheEntity(cacheKey, text, System.currentTimeMillis()))
            text
        } catch (_: Exception) { db.cache().get(cacheKey)?.json }
    }

    fun distanceTo(p: PlaceDto): Double? = location.value?.let { ru.kodnovorossii.app.data.Logic.haversine(it.first, it.second, p.lat, p.lng) }
}
