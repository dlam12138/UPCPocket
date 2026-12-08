package com.upcpocket.app.serviceportal

import com.upcpocket.app.upcauth.UpcServicePortalCookie
import okhttp3.*

internal enum class ServicePortalEndpoint(val path: String) { CATALOG(""), GUIDE(""), TODOS(""), APPLICATIONS(""), SESSION_CHECK("") }
@Suppress("UNUSED_PARAMETER")
internal class ServicePortalSession(cookies: List<UpcServicePortalCookie>, val owner: ServicePortalOwner) : CookieJar {
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = Unit
    override fun loadForRequest(url: HttpUrl): List<Cookie> = emptyList()
    fun clear() = Unit
    override fun toString() = "ServicePortalSession([REDACTED])"
}
internal interface ServicePortalDataSource {
    suspend fun catalog(session: ServicePortalSession?): ServicePortalCatalog
    suspend fun guide(session: ServicePortalSession?, item: ServicePortalItem): ServicePortalGuide
    suspend fun todos(session: ServicePortalSession, page: Int, pageSize: Int): ServicePortalDataPage<ServicePortalTodo>
    suspend fun applications(session: ServicePortalSession, page: Int, pageSize: Int): ServicePortalDataPage<ServicePortalApplication>
}
@Suppress("UNUSED_PARAMETER")
internal class ServicePortalApi(private val baseClient: OkHttpClient = OkHttpClient()) : ServicePortalDataSource {
    override suspend fun catalog(session: ServicePortalSession?): ServicePortalCatalog = throw ServicePortalException(ServicePortalFailure.ACCESS_DENIED)
    override suspend fun guide(session: ServicePortalSession?, item: ServicePortalItem): ServicePortalGuide = throw ServicePortalException(ServicePortalFailure.ACCESS_DENIED)
    override suspend fun todos(session: ServicePortalSession, page: Int, pageSize: Int): ServicePortalDataPage<ServicePortalTodo> = throw ServicePortalException(ServicePortalFailure.ACCESS_DENIED)
    override suspend fun applications(session: ServicePortalSession, page: Int, pageSize: Int): ServicePortalDataPage<ServicePortalApplication> = throw ServicePortalException(ServicePortalFailure.ACCESS_DENIED)
    internal fun requestFor(endpoint: ServicePortalEndpoint, parameters: Map<String, String> = emptyMap()): Request = throw ServicePortalException(ServicePortalFailure.ACCESS_DENIED)
    internal fun personalParams(page: Int, pageSize: Int): Map<String, String> = throw ServicePortalException(ServicePortalFailure.ACCESS_DENIED)
}
