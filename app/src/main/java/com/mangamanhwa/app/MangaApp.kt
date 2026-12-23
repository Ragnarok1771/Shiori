package com.mangamanhwa.app

import androidx.core.content.edit
import android.app.Application
import android.content.Context
import androidx.room.Room
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.mangamanhwa.app.data.ContentPrefs
import com.mangamanhwa.app.data.MangaRepository
import com.mangamanhwa.app.data.SettingsRepository
import com.mangamanhwa.app.data.backup.BackupManager
import com.mangamanhwa.app.data.download.DownloadManager
import com.mangamanhwa.app.data.download.DownloadedPageFetcher
import com.mangamanhwa.app.data.extensions.ExtensionCatalog
import com.mangamanhwa.app.data.extensions.ExtOp
import com.mangamanhwa.app.data.extensions.ExtensionHost
import com.mangamanhwa.app.data.extensions.SafeMode
import com.mangamanhwa.app.data.extensions.ExtensionImageFetcher
import com.mangamanhwa.app.data.extensions.ExtensionManager
import com.mangamanhwa.app.data.extensions.ExtensionRepoClient
import com.mangamanhwa.app.data.local.AppDatabase
import com.mangamanhwa.app.data.mal.MalClient
import com.mangamanhwa.app.data.mal.MalSync
import com.mangamanhwa.app.data.remote.MangaDexApi
import com.mangamanhwa.app.data.update.LibraryUpdateWorker
import com.mangamanhwa.app.data.update.UpdateChecker
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.mangamanhwa.app.data.backup.AutoBackupWorker
import com.mangamanhwa.app.data.local.PreMigrationCopy

private const val DB_NAME = "manga.db"

/** Contenedor sencillo de dependencias compartidas por toda la app. */
class AppContainer(context: Context) {
    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
    }

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .header("User-Agent", "Shiori/${BuildConfig.VERSION_NAME} (Android)")
                    .build(),
            )
        }
        // Solo en pruebas: sirve respuestas simuladas (obras de ejemplo) sin salir a la red.
        .addInterceptor { chain -> testInterceptor?.intercept(chain) ?: chain.proceed(chain.request()) }
        .build()

    companion object {
        /** Solo para pruebas (capturas con datos de ejemplo); en la app siempre es null. */
        @Volatile internal var testInterceptor: okhttp3.Interceptor? = null
    }

    /**
     * La copia previa a una migración se hace al abrir la base de datos por primera vez (fuera del hilo principal,
     * justo antes de migrar); si falla, queda anotado y se avisa en Ajustes › Copias.
     */
    val database: AppDatabase = Room.databaseBuilder(context, AppDatabase::class.java, DB_NAME)
        .addMigrations(*AppDatabase.ALL_MIGRATIONS)
        .openHelperFactory(PreMigrationCopy.OpenHelperFactory(context, com.mangamanhwa.app.data.local.DATABASE_VERSION))
        .build()

    val settings = SettingsRepository(context)
    val extensionManager = ExtensionManager(context, ExtensionRepoClient(httpClient, json), httpClient)
    val extensionCatalog = ExtensionCatalog(extensionManager)
    val downloads = DownloadManager(context, database)
    val repository = MangaRepository(MangaDexApi(httpClient, json), database, extensionCatalog, context.filesDir, downloads, context.cacheDir).also { repo ->
        repo.isOnline = { com.mangamanhwa.app.data.Network.isOnline(context) }
        repo.coverVerifier = { url -> com.mangamanhwa.app.data.covers.CoverImageCheck.check(context, url) }
    }
    /** Descargas automáticas por obra (M1), sobre la misma cola que las manuales. */
    val autoDownloads = com.mangamanhwa.app.data.download.AutoDownloads(
        context, database, downloads, settings,
        chaptersOf = { source -> repository.chapters(source) },
        mangaOf = { workId, source ->
            database.libraryDao().get(workId)?.let { entry ->
                com.mangamanhwa.app.data.Manga(
                    id = source, title = entry.title, coverUrl = entry.coverUrl, description = "", status = null,
                    year = null, originalLanguage = entry.originalLanguage, genres = emptyList(), authors = emptyList(),
                )
            } ?: runCatching { repository.manga(source) }.getOrNull()
        },
        isOnline = { com.mangamanhwa.app.data.Network.isOnline(context) },
    ).also { auto ->
        repository.autoDownloads = auto
        repository.onChaptersChecked = { workId, chapters -> auto.reconcile(workId, chapters) }
        // Calendario y avisos (M1.1): qué obras se siguen y cada cuánto se comprueban.
        repository.trackingPrefs = { settings.current().tracking }
        repository.trackingPrefsFlow = settings.settings.map { it.tracking }.distinctUntilChanged()
        // Catálogo público de MangaUpdates (sin cuenta; peticiones espaciadas y en caché).
        repository.mangaUpdates = com.mangamanhwa.app.data.meta.MangaUpdatesApi(httpClient, json)
    }
    val updateChecker = UpdateChecker(httpClient, json)
    val backupManager = BackupManager(context, database, settings, extensionManager).also { backups ->
        backups.afterRestore = { repository.formats.load() }
    }
    val mal = MalClient(context, httpClient)
    val malSync = MalSync(
        context, mal, database, repository, ProcessScope,
        priorityOf = { settings.current().sourcePriority },
        optionsOf = { settings.current().mal },
        onPending = { runCatching { com.mangamanhwa.app.data.mal.MalPushWorker.enqueue(context) } },
    ).also { sync ->
        // Lo que se cambia en la biblioteca se envía a MyAnimeList (si está conectado).
        repository.onLibraryChanged = { ids -> sync.schedulePush(ids) }
        // M4.4 §3.3: una copia anterior puede traer nombres de vinculaciones antiguas: se reparan al restaurarla.
        val formatsReload = backupManager.afterRestore
        backupManager.afterRestore = { formatsReload?.invoke(); sync.identifier.repairAll() }
        // M4: obras nuevas o con otra fuente se identifican en MyAnimeList en segundo plano (sin tocar tu lista).
        repository.onIdentityHint = { id -> sync.identifySoon(id) }
        // Metadatos de MyAnimeList por número conocido: con la cuenta o, sin ella, con el Client ID.
        repository.malMeta.fetcher = { id -> mal.metadata(id) }
        // Capítulos nuevos detectados por cualquier vía: se avisan; al leer uno, su aviso de Android dice lo que queda.
        repository.onPublications = { LibraryUpdateWorker.deliver(context) }
        repository.onSeen = { workId -> com.mangamanhwa.app.data.update.PublicationNotifier.refresh(context, repository.publications, workId) }
        // M9.1 §2.1: borrar avisos (historial, filtros, pruebas o una obra) quita o actualiza lo que se ve en Android.
        com.mangamanhwa.app.data.notices.NoticeCenter.onDeleted = { gone ->
            com.mangamanhwa.app.data.update.PublicationNotifier.afterDelete(context, repository.publications, gone)
        }
    }
}

class MangaApp : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        com.mangamanhwa.app.data.works.ChapterKindOverrides.init(this)
        com.mangamanhwa.app.data.Today.init(this, ProcessScope)
        SafeMode.init(this)
        CrashReporter.install(this)
        // Antes que nada: las extensiones piden sus dependencias a Injekt al crearse.
        ExtensionHost.init(this)
        container = AppContainer(this)
        // Tras varios cierres seguidos, se arranca sin ejecutar extensiones (ver SafeMode).
        SafeMode.evaluateAtStart()
        val manager = container.extensionManager
        CrashReporter.extensions = object : CrashReporter.ExtensionHooks {
            override fun ownerOf(error: Throwable): String? = manager.ownerOf(error)
            override fun record(pkg: String, error: Throwable, sync: Boolean) {
                manager.contain(null, ExtOp.BACKGROUND, error, pkg = pkg, sync = sync)
            }
        }
        // Aviso de progreso de las descargas (M1.2): sigue la cola mientras la app esté en marcha.
        com.mangamanhwa.app.data.download.DownloadNotifier.watch(this)
        // El filtro +18 se aplica en toda la app (búsquedas, extensiones, géneros).
        ProcessScope.launch { runCatching { container.repository.formats.load() } }
        // M5.1: lo que guardaba Descubrir (retirado) se borra una vez; sin esas claves, DataStore no reescribe nada.
        ProcessScope.launch { runCatching { container.settings.forgetRetired() } }
        ProcessScope.launch {
            container.settings.settings.collect {
                ContentPrefs.adult.value = it.adultContent
                ContentPrefs.showAdult.value = it.adultFilter != com.mangamanhwa.app.data.AdultFilter.EXCLUDE
                ContentPrefs.onlyAdult.value = it.adultFilter == com.mangamanhwa.app.data.AdultFilter.ONLY
                ContentPrefs.strict.value = it.adultMode == com.mangamanhwa.app.data.AdultMode.STRICT
            }
        }
        ProcessScope.launch {
            container.settings.settings.map { it.backupFrequency }.distinctUntilChanged().collect { frequency ->
                runCatching { AutoBackupWorker.schedule(this@MangaApp, frequency) }
            }
        }
        container.extensionManager.start()
        // Arreglos de datos de una sola vez (se apuntan para no repetirlos).
        ProcessScope.launch {
            val repairs = getSharedPreferences("repairs", MODE_PRIVATE)
            if (!repairs.getBoolean(REPAIR_ORIGINS, false)) {
                runCatching { container.repository.repairGuessedOrigins() }
                    .onSuccess { repairs.edit { putBoolean(REPAIR_ORIGINS, true) } }
            }
            if (!repairs.getBoolean(REPAIR_GENERIC_ADULT, false)) {
                runCatching { container.repository.extMeta.reviseGenericAdultRatings() }
                    .onSuccess { repairs.edit { putBoolean(REPAIR_GENERIC_ADULT, true) } }
            }
            // M4.4 §3.3: nombres y números de MyAnimeList que dejaron las vinculaciones cambiadas en versiones anteriores.
            if (!repairs.getBoolean(REPAIR_MAL_TITLES, false)) {
                runCatching { container.malSync.identifier.repairAll() }
                    .onSuccess { if (!container.malSync.identifier.repairPending) repairs.edit { putBoolean(REPAIR_MAL_TITLES, true) } }
            }
            if (!repairs.getBoolean(REPAIR_ADULT_SIGNALS, false)) {
                runCatching { container.repository.extMeta.reviseAdultRatingsV1074() }
                    .onSuccess { repairs.edit { putBoolean(REPAIR_ADULT_SIGNALS, true) } }
            }
        }
        // Si la app se cerró con descargas pendientes, siguen solas.
        ProcessScope.launch {
            runCatching { container.downloads.resume() }
            runCatching { container.autoDownloads.resumePaused() }
        }
        // MyAnimeList: si hace más de unas horas de la última sincronización, se hace al rato de abrir.
        ProcessScope.launch {
            kotlinx.coroutines.delay(20_000)
            runCatching { container.malSync.afterAppStart() }
        }
        // Si el sistema no pudiera programar la revisión periódica, la app sigue funcionando
        // y las novedades se revisan al deslizar hacia abajo en la biblioteca.
        runCatching { LibraryUpdateWorker.schedule(this) }
        // Lo detectado que no se llegó a avisar (la app se cerró antes) se avisa al abrir.
        ProcessScope.launch {
            runCatching { LibraryUpdateWorker.deliver(this@MangaApp) }
            runCatching { container.repository.publications.prune() }
            runCatching { container.repository.tracking.prune() }
            // Viaje con cambio de zona horaria: los días previstos se rehacen con el historial guardado.
            runCatching { container.repository.tracking.recomputeIfZoneChanged() }
            // Tras actualizar Shiori (cierre de M1.1 §2): el día de antes se conserva como provisional y las
            // obras sin historial importado se revisan ya (con su progreso a la vista en el Calendario).
            runCatching { container.repository.recoverPreviousSchedules(PreMigrationCopy.list(this@MangaApp)) }
            kotlinx.coroutines.delay(3_000)
            if (com.mangamanhwa.app.data.Network.isOnline(this@MangaApp)) {
                runCatching { container.repository.priorityCheck() }
            }
        }
    }

    /** Cargador de imágenes con caché limitada para que la app no crezca sin control. */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(ExtensionImageFetcher.Factory { container.extensionCatalog })
                add(DownloadedPageFetcher.Factory())
                add(OkHttpNetworkFetcherFactory(callFactory = { container.httpClient }))
            }
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.2).build() }
            .diskCache {
                DiskCache.Builder()
                    .directory(context.cacheDir.resolve("image_cache"))
                    .maxSizeBytes(com.mangamanhwa.app.data.ImageCacheSize.bytes(context))
                    .build()
            }
            .crossfade(true)
            .build()

    companion object {
        const val IMAGE_CACHE_BYTES = 200L * 1024 * 1024
        private const val REPAIR_ORIGINS = "origins_from_source_names"
        private const val REPAIR_GENERIC_ADULT = "adult_generic_labels_v1062"
        private const val REPAIR_ADULT_SIGNALS = "adult_signals_mal_v1074"
        private const val REPAIR_MAL_TITLES = "mal_titles_provenance_m44"
    }
}

/** Tareas de fondo que duran lo que dura la app. */
val ProcessScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)

val Context.appContainer: AppContainer
    get() = (applicationContext as MangaApp).container
