package dev.ddgrcf.docklet.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.ddgrcf.docklet.core.relay.RelayApi
import dev.ddgrcf.docklet.core.relay.RelaySocketManager
import dev.ddgrcf.docklet.core.relay.TokenManager
import dev.ddgrcf.docklet.core.store.SecretStore
import dev.ddgrcf.docklet.core.store.DockletDatabase
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    fun provideOkHttpClient(): OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .pingInterval(30, TimeUnit.SECONDS)
            .build()

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): DockletDatabase =
        DockletDatabase.create(context)

    @Provides
    @Singleton
    fun provideSecretStore(@ApplicationContext context: Context): SecretStore =
        SecretStore.create(context)

    @Provides
    @Singleton
    fun provideRelayApi(client: OkHttpClient): RelayApi = RelayApi(client)

    @Provides
    @Singleton
    fun provideTokenManager(api: RelayApi, secretStore: SecretStore): TokenManager =
        TokenManager(api, secretStore)

    @Provides
    @Singleton
    fun provideRelaySocketManager(
        @ApplicationContext context: Context,
        client: OkHttpClient,
        tokenManager: TokenManager,
        secretStore: SecretStore,
    ): RelaySocketManager = RelaySocketManager(client, tokenManager, secretStore) { state, bytes ->
        (context as? dev.ddgrcf.docklet.DockletApp)?.snapshot?.relay(state, bytes)
    }
}
