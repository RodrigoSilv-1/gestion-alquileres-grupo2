package com.example.gestionalquileres.di

/*
 * De qué va este archivo:
 * Configura la inyección de dependencias de red con Hilt (OkHttpClient, Retrofit y ApiService)
 * apuntando al endpoint REST de Supabase.
 *
 * Cómo se relaciona con otros archivos:
 * - ApiService: este módulo crea su implementación concreta mediante `retrofit.create(...)` para que
 *   Hilt pueda inyectarla automáticamente donde se necesite.
 * - Repositorios (como ReciboRepositoryImpl): reciben `ApiService` por constructor vía Hilt sin
 *   tener que instanciar Retrofit ni configurar cabeceras de red manualmente.
 */

import com.example.gestionalquileres.data.remote.ApiService
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import javax.inject.Singleton

@Module // Marca este objeto como un módulo de Dagger/Hilt que provee dependencias externas o construidas a mano.
@InstallIn(SingletonComponent::class) // Define que estas instancias viven a nivel de aplicación (SingletonComponent).
object NetworkModule {

    private const val SUPABASE_URL = "https://kutixczsjjbemjofnfwo.supabase.co/rest/v1/" // URL base de la API REST de Supabase.
    private const val SUPABASE_ANON_KEY = "sb_publishable_UuHcW9QkffJxPK9DCs422A_a8mtUviC"
    @Provides
    @Singleton // Reutiliza una única instancia de OkHttpClient durante todo el ciclo de vida de la app.
    fun provideOkHttpClient(): OkHttpClient {
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BODY // Registra en log cabeceras y cuerpo JSON de peticiones y respuestas para depuración.
        }

        return OkHttpClient.Builder()
            .addInterceptor { chain -> // Intercepta cada petición saliente para adjuntar cabeceras obligatorias de Supabase.
                val request = chain.request().newBuilder()
                    .addHeader("apikey", SUPABASE_ANON_KEY) // Identifica el proyecto ante Supabase.
                    .addHeader("Authorization", "Bearer $SUPABASE_ANON_KEY") // Envía la credencial de autorización en cada llamada.
                    .addHeader("Content-Type", "application/json")
                    .addHeader("Prefer", "return=representation") // Pide a Supabase que devuelva los registros creados/actualizados.
                    .build()
                chain.proceed(request) // Continúa la cadena de red con la petición ya modificada.
            }
            .addInterceptor(logging) // Añade el interceptor de logging al cliente HTTP.
            .build()
    }

    @Provides
    @Singleton
    fun provideRetrofit(okHttpClient: OkHttpClient): Retrofit {
        return Retrofit.Builder()
            .baseUrl(SUPABASE_URL)
            .client(okHttpClient) // Conecta el cliente OkHttp personalizado con sus interceptores.
            .addConverterFactory(GsonConverterFactory.create()) // Convierte automáticamente entre JSON y DTOs (como ReciboDto) usando Gson.
            .build()
    }

    @Provides
    @Singleton
    fun provideApiService(retrofit: Retrofit): ApiService {
        return retrofit.create(ApiService::class.java) // Genera la implementación en tiempo de ejecución de la interfaz ApiService.
    }
}