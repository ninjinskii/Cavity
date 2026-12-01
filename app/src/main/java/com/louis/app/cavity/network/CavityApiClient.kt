package com.louis.app.cavity.network

import android.util.Log
import com.louis.app.cavity.BuildConfig
import com.louis.app.cavity.db.HistoryEntryTypeAdapter
import com.louis.app.cavity.domain.repository.PrefsRepository
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.io.IOException

object CavityApiClient {
    private const val API_URL = "https://cavity.fr"

    // Android Emulator's stable alias for the development machine.
    private const val DEV_API_URL = "http://10.0.2.2:8000"

    private val moshiConverter: MoshiConverterFactory by lazy {
        val moshi = Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .add(HistoryEntryTypeAdapter())
            .build()

        MoshiConverterFactory.create(moshi)
    }

    fun buildRetrofitInstance(locale: String, prefsRepository: PrefsRepository): Retrofit {
        val httpClient = OkHttpClient.Builder()
            .addInterceptor {
                val token = runBlocking { prefsRepository.apiToken.first() }
                val request = it.request().newBuilder()
                    .addHeader("Authorization", "Bearer $token")
                    .addHeader("Accept-Language", locale)
                    .build()

                it.proceed(request)
            }

        if (BuildConfig.DEBUG) {
            httpClient.addInterceptor { chain ->
                val request = chain.request()
                val route = "${request.method} ${request.url.encodedPath}"
                try {
                    chain.proceed(request).also { response ->
                        Log.d("CavityNetwork", "$route -> ${response.code}")
                    }
                } catch (error: IOException) {
                    Log.e("CavityNetwork", "$route -> ${error.javaClass.simpleName}")
                    throw error
                }
            }
        }

        val client = httpClient.build()

        val apiUrl = if (BuildConfig.DEBUG) DEV_API_URL else API_URL

        return Retrofit.Builder()
            .baseUrl(apiUrl)
            .client(client)
            .addConverterFactory(moshiConverter.withNullSerialization())
            .build()
    }
}
