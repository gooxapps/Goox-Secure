package com.example.data.api

import retrofit2.Call
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path

interface GooxApiService {

    // Server connectivity probe
    @GET("v1/health")
    suspend fun checkHealth(): Response<HealthCheckResponse>

    // Unauthenticated pairing endpoints (use short-lived pairing code / QR payload)
    @POST("v1/auth/sign-in")
    suspend fun signIn(@Body request: SignInRequest): Response<PairingClaimResponse>

    @POST("v1/pairing-sessions/claim")
    suspend fun claimManualPairingCode(
        @Body request: PairingClaimRequest,
    ): Response<PairingClaimResponse>

    @POST("v1/pairing-sessions/{id}/claim")
    suspend fun claimPairingSession(
        @Path("id") pairingSessionId: String,
        @Body request: PairingClaimRequest,
    ): Response<PairingClaimResponse>

    @POST("v1/pairing-sessions/{id}/confirm")
    suspend fun confirmPairingSession(
        @Path("id") pairingSessionId: String,
        @Body request: PairingConfirmRequest,
    ): Response<PairingConfirmResponse>

    @POST("v1/auth/refresh")
    fun refreshTokenSync(@Body request: RefreshTokenRequest): Call<AuthTokenResponse>

    // Authenticated endpoints (require Authorization: Bearer <deviceToken>)
    @POST("v1/auth/logout")
    suspend fun revokeSession(@Body request: RevokeSessionRequest): Response<Unit>

    @GET("v1/devices/{deviceId}/status")
    suspend fun getDeviceStatus(@Path("deviceId") deviceId: String): Response<DeviceStatusResponse>

    @PUT("v1/devices/{deviceId}/consents")
    suspend fun updateConsents(
        @Path("deviceId") deviceId: String,
        @Body request: ConsentSettingsDto,
    ): Response<ConsentSettingsDto>

    @GET("v1/enterprise/devices/{deviceId}/policies")
    suspend fun getEnterprisePolicies(
        @Path("deviceId") deviceId: String,
    ): Response<EnterprisePolicyDto>

    @PUT("v1/enterprise/devices/{deviceId}/policies")
    suspend fun reportEnterprisePolicyState(
        @Path("deviceId") deviceId: String,
        @Body request: EnterprisePolicyDto,
    ): Response<EnterprisePolicyDto>

    @POST("v1/devices/{deviceId}/telemetry")
    suspend fun uploadTelemetryEvent(
        @Path("deviceId") deviceId: String,
        @Body request: TelemetryEventRequest,
    ): Response<Unit>

    @GET("v1/devices/{deviceId}/commands")
    suspend fun getPendingCommands(
        @Path("deviceId") deviceId: String,
    ): Response<List<BackendCommandItemDto>>

    @POST("v1/devices/{deviceId}/commands/{commandId}/acknowledge")
    suspend fun acknowledgeCommand(
        @Path("deviceId") deviceId: String,
        @Path("commandId") commandId: String,
        @Body request: CommandAckRequest,
    ): Response<CommandAckResponse>

    @POST("v1/devices/{deviceId}/audit-events")
    suspend fun uploadAuditEvents(
        @Path("deviceId") deviceId: String,
        @Body request: AuditEventBatchRequest,
    ): Response<Unit>

    @POST("v1/devices/{deviceId}/unlink")
    suspend fun unlinkDevice(
        @Path("deviceId") deviceId: String,
        @Body request: UnlinkDeviceRequest,
    ): Response<Unit>

    @POST("v1/devices/{deviceId}/data/delete-request")
    suspend fun requestDeleteData(
        @Path("deviceId") deviceId: String,
        @Body request: DeleteDataRequest,
    ): Response<DeleteDataResponse>

    @GET("v1/devices/{deviceId}/data/export-instructions")
    suspend fun getExportInstructions(
        @Path("deviceId") deviceId: String,
    ): Response<ExportDataInstructionsResponse>

    @POST("v1/devices/{deviceId}/push-token")
    suspend fun registerPushToken(
        @Path("deviceId") deviceId: String,
        @Body request: PushTokenRequest,
    ): Response<Unit>
}
