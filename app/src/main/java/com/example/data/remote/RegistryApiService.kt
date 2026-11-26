package com.example.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Headers
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class MavenSearchResponse(
    val response: MavenResponseBody? = null
)

@JsonClass(generateAdapter = true)
data class MavenResponseBody(
    val docs: List<MavenDoc> = emptyList()
)

@JsonClass(generateAdapter = true)
data class MavenDoc(
    val id: String = "",
    @Json(name = "g") val group: String = "",
    @Json(name = "a") val artifact: String = "",
    val latestVersion: String = "",
    val p: String = "jar"
)

interface MavenCentralApi {
    @GET("solrsearch/select")
    suspend fun searchArtifacts(
        @Query("q") query: String,
        @Query("rows") rows: Int = 12,
        @Query("wt") wt: String = "json"
    ): MavenSearchResponse
}

@JsonClass(generateAdapter = true)
data class NpmSearchResponse(
    val objects: List<NpmSearchObject> = emptyList()
)

@JsonClass(generateAdapter = true)
data class NpmSearchObject(
    @Json(name = "package") val pkg: NpmPackageInfo? = null
)

@JsonClass(generateAdapter = true)
data class NpmPackageInfo(
    val name: String = "",
    val version: String = "",
    val description: String? = null,
    val links: NpmLinks? = null,
    val publisher: NpmPublisher? = null
)

@JsonClass(generateAdapter = true)
data class NpmLinks(
    val npm: String? = null,
    val repository: String? = null
)

@JsonClass(generateAdapter = true)
data class NpmPublisher(
    val username: String? = null
)

interface NpmRegistryApi {
    @GET("-/v1/search")
    suspend fun searchPackages(
        @Query("text") text: String,
        @Query("size") size: Int = 12
    ): NpmSearchResponse
}

@JsonClass(generateAdapter = true)
data class GitHubSearchResponse(
    val items: List<GitHubRepo> = emptyList()
)

@JsonClass(generateAdapter = true)
data class GitHubRepo(
    val id: Long = 0L,
    val name: String = "",
    @Json(name = "full_name") val fullName: String = "",
    val description: String? = null,
    @Json(name = "html_url") val htmlUrl: String = "",
    @Json(name = "stargazers_count") val stars: Int = 0,
    val language: String? = null,
    val license: GitHubLicense? = null,
    @Json(name = "default_branch") val defaultBranch: String = "main"
)

@JsonClass(generateAdapter = true)
data class GitHubLicense(
    @Json(name = "spdx_id") val spdxId: String? = null
)

interface GitHubApi {
    @Headers("Accept: application/vnd.github+json", "User-Agent: DevForge-Android")
    @GET("search/repositories")
    suspend fun searchRepositories(
        @Query("q") query: String,
        @Query("sort") sort: String = "stars",
        @Query("per_page") perPage: Int = 12
    ): GitHubSearchResponse
}

object RegistryNetworkClient {
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .addInterceptor(
            HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BASIC
            }
        )
        .build()

    val mavenApi: MavenCentralApi by lazy {
        Retrofit.Builder()
            .baseUrl("https://search.maven.org/")
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(MavenCentralApi::class.java)
    }

    val npmApi: NpmRegistryApi by lazy {
        Retrofit.Builder()
            .baseUrl("https://registry.npmjs.org/")
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(NpmRegistryApi::class.java)
    }

    val githubApi: GitHubApi by lazy {
        Retrofit.Builder()
            .baseUrl("https://api.github.com/")
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(GitHubApi::class.java)
    }
}
