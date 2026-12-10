package com.rikodev.business.book.android.app.di

import android.content.Context
import androidx.room.Room
import com.rikodev.business.book.android.core.common.Clock
import com.rikodev.business.book.android.core.common.SystemClock
import com.rikodev.business.book.android.core.database.HisabDatabase
import com.rikodev.business.book.android.core.database.ledger.DeviceCodeProvider
import com.rikodev.business.book.android.core.hardware.sms.FlavorSmsSender
import com.rikodev.business.book.android.core.hardware.sms.FlavorSmsTransport
import com.rikodev.business.book.android.core.network.steadfast.CourierProvider
import com.rikodev.business.book.android.core.network.steadfast.SteadfastApiClient
import com.rikodev.business.book.android.core.security.DeviceIdentity
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): HisabDatabase =
        Room.databaseBuilder(context, HisabDatabase::class.java, HisabDatabase.NAME)
            // Never use fallbackToDestructiveMigration on financial data.
            .build()

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        encodeDefaults = true
    }

    @Provides
    @Singleton
    fun provideHttpClient(json: Json): HttpClient = HttpClient(OkHttp) {
        install(ContentNegotiation) {
            json(json)
        }
        engine {
            config {
                connectTimeout(15, TimeUnit.SECONDS)
                readTimeout(25, TimeUnit.SECONDS)
                writeTimeout(25, TimeUnit.SECONDS)
                retryOnConnectionFailure(false) // Zero-Duplicate state machine controls retries explicitly!
            }
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class CoreBindings {
    @Binds
    abstract fun bindClock(impl: SystemClock): Clock

    @Binds
    abstract fun bindDeviceCode(impl: DeviceIdentity): DeviceCodeProvider

    @Binds
    abstract fun bindCourierProvider(impl: SteadfastApiClient): CourierProvider

    @Binds
    abstract fun bindFlavorSmsTransport(impl: FlavorSmsSender): FlavorSmsTransport
}
