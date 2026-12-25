package com.sintonia.iptv.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.sintonia.iptv.data.local.CatalogDao
import com.sintonia.iptv.data.local.CurationDao
import com.sintonia.iptv.data.local.DefaultIds
import com.sintonia.iptv.data.local.EpgDao
import com.sintonia.iptv.data.local.EpgReminderDao
import com.sintonia.iptv.data.local.LanPeerDao
import com.sintonia.iptv.data.local.LibraryDao
import com.sintonia.iptv.data.local.MIGRATION_1_2
import com.sintonia.iptv.data.local.MIGRATION_2_3
import com.sintonia.iptv.data.local.MIGRATION_3_4
import com.sintonia.iptv.data.local.ProfileDao
import com.sintonia.iptv.data.local.ProviderDao
import com.sintonia.iptv.data.local.SearchDao
import com.sintonia.iptv.data.local.SintoniaDatabase
import com.sintonia.iptv.data.local.UserStateDao
import com.sintonia.iptv.data.prefs.UserSettings
import com.sintonia.iptv.data.remote.xtream.XtreamApi
import com.sintonia.iptv.data.security.CredentialCipher
import com.sintonia.iptv.data.security.SecretCipher
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
    }

    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(8, 5, TimeUnit.MINUTES))
        .retryOnConnectionFailure(true)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .addInterceptor { chain ->
            val req = chain.request()
            val updated = if (req.header("User-Agent") == null) {
                req.newBuilder().header("User-Agent", UserSettings.DEFAULT_USER_AGENT).build()
            } else {
                req
            }
            chain.proceed(updated)
        }
        .build()

    @Provides
    @Singleton
    fun provideXtreamApi(okHttpClient: OkHttpClient, json: Json): XtreamApi {
        val contentType = "application/json".toMediaType()
        return Retrofit.Builder()
            .baseUrl("http://localhost/")
            .client(okHttpClient)
            .addConverterFactory(json.asConverterFactory(contentType))
            .build()
            .create(XtreamApi::class.java)
    }

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): SintoniaDatabase =
        Room.databaseBuilder(context, SintoniaDatabase::class.java, "sintonia.db")
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
            .addCallback(object : RoomDatabase.Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    super.onCreate(db)
                    val now = System.currentTimeMillis()
                    db.execSQL(
                        """
                        INSERT OR IGNORE INTO `profiles` (`id`, `uuid`, `name`, `avatarKey`, `isKids`, `createdAt`, `updatedAt`, `isDeleted`)
                        VALUES (1, '${DefaultIds.DEFAULT_PROFILE_UUID}', 'Principal', 'default', 0, $now, $now, 0)
                        """.trimIndent()
                    )
                }

                override fun onOpen(db: SupportSQLiteDatabase) {
                    super.onOpen(db)
                    // Crash-safe WAL tuning for slow Android TV stick eMMC storage & low RAM
                    runCatching { db.query("PRAGMA synchronous = NORMAL").close() }
                    runCatching { db.query("PRAGMA temp_store = MEMORY").close() }
                    runCatching { db.query("PRAGMA cache_size = -8000").close() }
                    runCatching { db.query("PRAGMA busy_timeout = 5000").close() }
                    runCatching { db.query("PRAGMA mmap_size = 0").close() }
                }
            })
            .build()

    @Provides
    fun provideProviderDao(db: SintoniaDatabase): ProviderDao = db.providerDao()

    @Provides
    fun provideProfileDao(db: SintoniaDatabase): ProfileDao = db.profileDao()

    @Provides
    fun provideCurationDao(db: SintoniaDatabase): CurationDao = db.curationDao()

    @Provides
    fun provideLibraryDao(db: SintoniaDatabase): LibraryDao = db.libraryDao()

    @Provides
    fun provideLanPeerDao(db: SintoniaDatabase): LanPeerDao = db.lanPeerDao()

    @Provides
    fun provideCatalogDao(db: SintoniaDatabase): CatalogDao = db.catalogDao()

    @Provides
    fun provideEpgDao(db: SintoniaDatabase): EpgDao = db.epgDao()

    @Provides
    fun provideUserStateDao(db: SintoniaDatabase): UserStateDao = db.userStateDao()

    @Provides
    fun provideSearchDao(db: SintoniaDatabase): SearchDao = db.searchDao()

    @Provides
    fun provideEpgReminderDao(db: SintoniaDatabase): EpgReminderDao = db.epgReminderDao()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class SecurityModule {
    @Binds
    @Singleton
    abstract fun bindSecretCipher(impl: CredentialCipher): SecretCipher
}
