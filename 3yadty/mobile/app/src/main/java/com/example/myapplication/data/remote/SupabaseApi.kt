package com.example.myapplication.data.remote

import com.google.gson.JsonElement
import com.google.gson.annotations.SerializedName
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Headers
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.QueryMap

data class SupabaseUserDto(
    val id: String,
    val email: String? = null,
    val phone: String? = null,
    @SerializedName("user_metadata") val userMetadata: Map<String, Any?>? = null
)
data class SupabaseAuthDto(
    @SerializedName("access_token") val accessToken: String? = null,
    @SerializedName("refresh_token") val refreshToken: String? = null,
    @SerializedName("expires_in") val expiresIn: Long? = null,
    val user: SupabaseUserDto? = null
)
data class SupabaseProfileDto(
    val id: String,
    val role: String,
    @SerializedName("full_name") val fullName: String,
    val phone: String
)
interface SupabaseApi {
    @POST("storage/v1/object/{bucket}/{owner}/{file}")
    suspend fun uploadImage(@Path("bucket") bucket: String, @Path("owner") owner: String,
        @Path("file") file: String, @Body body: okhttp3.RequestBody): Response<okhttp3.ResponseBody>

    @GET("storage/v1/object/authenticated/{bucket}/{owner}/{file}")
    suspend fun readImage(@Path("bucket") bucket: String, @Path("owner") owner: String,
        @Path("file") file: String): Response<okhttp3.ResponseBody>

    @DELETE("storage/v1/object/{bucket}/{owner}/{file}")
    suspend fun deleteImage(@Path("bucket") bucket: String, @Path("owner") owner: String,
        @Path("file") file: String): Response<okhttp3.ResponseBody>

    @POST("rest/v1/rpc/{function}")
    suspend fun callRpc(
        @Path("function") function: String,
        @Body body: Map<String, @JvmSuppressWildcards Any?>
    ): Response<JsonElement>
    @POST("auth/v1/token?grant_type=password")
    suspend fun signIn(@Body body: Map<String, String>): Response<SupabaseAuthDto>
    @POST("auth/v1/token?grant_type=refresh_token")
    suspend fun refresh(@Body body: Map<String, String>): Response<SupabaseAuthDto>
    @POST("auth/v1/signup")
    suspend fun signUp(@Body body: JsonElement): Response<SupabaseAuthDto>
    @POST("auth/v1/recover")
    suspend fun recover(@Body body: Map<String, String>): Response<Unit>
    @GET("rest/v1/profiles")
    suspend fun getProfile(
        @Query("id") idFilter: String,
        @Query("select") select: String = "id,role,full_name,phone"
    ): Response<List<SupabaseProfileDto>>
    @POST("rest/v1/profiles")
    suspend fun createProfile(
        @Body body: Map<String, @JvmSuppressWildcards Any?>,
        @Header("Prefer") prefer: String = "resolution=ignore-duplicates,return=minimal"
    ): Response<Unit>
    @GET("rest/v1/{table}")
    suspend fun selectRows(
        @Path("table") table: String,
        @QueryMap(encoded = true) filters: Map<String, String>
    ): Response<List<Map<String, Any?>>>
    @Headers("Content-Type: application/json")
    @POST("rest/v1/{table}")
    @JvmSuppressWildcards
    suspend fun insertRows(
        @Path("table") table: String,
        @Body rows: List<Map<String, @JvmSuppressWildcards Any?>>,
        @Header("Prefer") prefer: String = "return=representation"
    ): Response<List<Map<String, Any?>>>
    @Headers("Content-Type: application/json")
    @PATCH("rest/v1/{table}")
    @JvmSuppressWildcards
    suspend fun updateRows(
        @Path("table") table: String,
        @QueryMap(encoded = true) filters: Map<String, String>,
        @Body values: Map<String, @JvmSuppressWildcards Any?>,
        @Header("Prefer") prefer: String = "return=representation"
    ): Response<List<Map<String, Any?>>>
    @DELETE("rest/v1/{table}")
    suspend fun deleteRows(
        @Path("table") table: String,
        @QueryMap(encoded = true) filters: Map<String, String>,
        @Header("Prefer") prefer: String = "return=representation"
    ): Response<List<Map<String, Any?>>>
}
