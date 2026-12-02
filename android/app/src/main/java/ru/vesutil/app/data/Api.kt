package ru.vesutil.app.data

import ru.vesutil.app.BuildConfig
import com.google.gson.annotations.SerializedName
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Interceptor
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.*

data class ApiEnvelope<T>(val data: T? = null, val meta: ApiMeta? = null, val error: String? = null, val message: String? = null)
data class ApiMeta(val source: String? = null, val demo: Boolean? = null, val count: Int? = null)
data class Category(val id: String? = null, val kind: String? = null, val name: String = "", val slug: String? = null)
data class Offer(
    val id: String = "",
    val kind: String = "material",
    val title: String = "",
    val category: String = "",
    @SerializedName("categorySlug") val categorySlug: String? = null,
    val location: String = "",
    @SerializedName("priceLabel") val priceLabel: String = "По запросу",
    val unit: String? = null,
    val description: String = "",
    @SerializedName("pickupAvailable") val pickupAvailable: Boolean = false,
    val icon: String? = null,
    val imageUrl: String? = null,
    val demo: Boolean? = null
)
data class User(val id: String? = null, val email: String? = null, @SerializedName("displayName") val displayName: String? = null, val status: String? = null)
data class MeResponse(val authenticated: Boolean = false, val user: User? = null, val error: String? = null)
data class AuthResponse(val success: Boolean? = null, val message: String? = null, val error: String? = null)
data class Company(val id: String? = null, val legalName: String = "", val displayName: String = "", val taxId: String? = null, val description: String? = null, val role: String? = null, val status: String = "draft")
data class Branch(val id: String = "", val name: String = "", val address: String = "", val city: String = "", val region: String? = null, val status: String = "draft")
data class CompanyResponse(val company: Company? = null, val role: String? = null, val branches: List<Branch> = emptyList(), val error: String? = null)
data class CompanyListResponse(val data: List<Branch> = emptyList(), val error: String? = null)
data class ManagedOffer(val id: String = "", val branchId: String = "", val kind: String = "", val title: String = "", val description: String? = null, val priceType: String? = null, val priceMin: Double? = null, val priceMax: Double? = null, val priceUnit: String? = null, val minimumQuantity: Double? = null, val quantityUnit: String? = null, val status: String = "draft", val category: String? = null, val imageUrl: String? = null)
data class ManagedOffersResponse(val data: List<ManagedOffer> = emptyList(), val error: String? = null)
data class CatalogOption(val slug: String = "", val name: String = "")
data class CompanyOptions(val materials: List<CatalogOption> = emptyList(), val services: List<CatalogOption> = emptyList())
data class MutationResponse(val success: Boolean? = null, val id: String? = null, val companyId: String? = null, val status: String? = null, val error: String? = null)

interface VesutilApi {
    @GET("api/catalog/offers") suspend fun offers(@Query("kind") kind: String, @Query("q") query: String? = null, @Query("city") city: String? = null, @Query("category") category: String? = null, @Query("pickup") pickup: Boolean? = null): ApiEnvelope<List<Offer>>
    @GET("api/catalog/categories") suspend fun categories(@Query("kind") kind: String): ApiEnvelope<List<Category>>
    @GET("api/auth/me") suspend fun me(): MeResponse
    @POST("api/auth/login") suspend fun login(@Body body: Map<String, String>): AuthResponse
    @POST("api/auth/register") suspend fun register(@Body body: Map<String, String>): AuthResponse
    @POST("api/auth/logout") suspend fun logout(): AuthResponse
    @GET("api/company") suspend fun company(): CompanyResponse
    @POST("api/company") suspend fun createCompany(@Body body: Map<String, String>): MutationResponse
    @PATCH("api/company") suspend fun updateCompany(@Body body: Map<String, String>): MutationResponse
    @GET("api/company/branches") suspend fun branches(): CompanyListResponse
    @POST("api/company/branches") suspend fun createBranch(@Body body: Map<String, String>): MutationResponse
    @PATCH("api/company/branches") suspend fun updateBranch(@Body body: Map<String, String>): MutationResponse
    @GET("api/company/offers") suspend fun managedOffers(): ManagedOffersResponse
    @GET("api/company/options") suspend fun companyOptions(): CompanyOptions
    @POST("api/company/offers") suspend fun createOffer(@Body body: Map<String, Any>): MutationResponse
    @PATCH("api/company/offers") suspend fun updateOffer(@Body body: Map<String, Any>): MutationResponse
    @Multipart @POST("api/company/offers/{offerId}/images") suspend fun uploadOfferImage(@Path("offerId") offerId: String, @Part file: MultipartBody.Part): MutationResponse
}

object ApiClient {
    private val cookieJar = object : CookieJar {
        private val cookies = mutableListOf<Cookie>()
        override fun saveFromResponse(url: HttpUrl, newCookies: List<Cookie>) {
            synchronized(cookies) {
                cookies.removeAll { old -> newCookies.any { it.name == old.name } }
                cookies.addAll(newCookies.filterNot { it.expiresAt < System.currentTimeMillis() })
            }
        }
        override fun loadForRequest(url: HttpUrl): List<Cookie> = synchronized(cookies) {
            cookies.removeAll { it.expiresAt < System.currentTimeMillis() }
            cookies.filter { it.matches(url) }
        }
    }
    private val originInterceptor = Interceptor { chain ->
        val request = chain.request().newBuilder()
            .header("Origin", chain.request().url.newBuilder().encodedPath("/").build().toString().trimEnd('/'))
            .build()
        chain.proceed(request)
    }
    fun absoluteUrl(path: String): String = BuildConfig.API_BASE_URL.trimEnd('/') + "/" + path.trimStart('/')
    val api: VesutilApi by lazy {
        require(!BuildConfig.API_BASE_URL.contains("YOUR-VESUTIL-DOMAIN")) {
            "Укажите VESUTIL_API_BASE_URL в android/gradle.properties"
        }
        val client = OkHttpClient.Builder().cookieJar(cookieJar).addInterceptor(originInterceptor).build()
        Retrofit.Builder().baseUrl(BuildConfig.API_BASE_URL).client(client)
            .addConverterFactory(GsonConverterFactory.create()).build().create(VesutilApi::class.java)
    }
}
