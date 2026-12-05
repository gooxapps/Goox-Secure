package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.ConsentState
import com.example.domain.EnterprisePolicyState
import com.example.domain.LocalAuditRecord
import com.example.domain.LocationPrecision
import com.example.domain.ManagementMode
import com.example.domain.ScreenLockPolicyLevel
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.gooxPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "goox_companion_prefs",
)

data class StoredAppPreferences(
    val disclosureAccepted: Boolean = false,
    val disclosureAcceptedAtEpochMs: Long? = null,
    val managementMode: ManagementMode = ManagementMode.PERSONAL_COMPANION,
    val consentState: ConsentState = ConsentState(),
    val enterprisePolicyState: EnterprisePolicyState = EnterprisePolicyState(),
    val lastSuccessfulSyncEpochMs: Long? = null,
    val recentAuditRecords: List<LocalAuditRecord> = emptyList(),
    val customServerUrl: String? = null,
)

/**
 * Stores non-sensitive user preferences (mode, stepped onboarding completion, consent toggles,
 * enterprise policy summaries, last sync time, redacted local audit summaries).
 * Never stores tokens, passwords, Wi-Fi passphrases, or raw telemetry.
 */
class UserPreferencesStore(
    private val context: Context,
    moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build(),
) {
    private val auditListType = Types.newParameterizedType(List::class.java, LocalAuditRecord::class.java)
    private val auditAdapter = moshi.adapter<List<LocalAuditRecord>>(auditListType)
    private val stringListType = Types.newParameterizedType(List::class.java, String::class.java)
    private val stringListAdapter = moshi.adapter<List<String>>(stringListType)

    val preferencesFlow: Flow<StoredAppPreferences> = context.gooxPreferencesDataStore.data.map { prefs ->
        val mode = runCatching {
            ManagementMode.valueOf(prefs[KEY_MANAGEMENT_MODE] ?: ManagementMode.PERSONAL_COMPANION.name)
        }.getOrDefault(ManagementMode.PERSONAL_COMPANION)

        val precision = runCatching {
            LocationPrecision.valueOf(prefs[KEY_LOCATION_PRECISION] ?: LocationPrecision.APPROXIMATE.name)
        }.getOrDefault(LocationPrecision.APPROXIMATE)

        val consent = ConsentState(
            deviceHealthEnabled = prefs[KEY_CONSENT_HEALTH] ?: true,
            locationEnabled = prefs[KEY_CONSENT_LOCATION] ?: false,
            locationPrecision = precision,
            continuousLocationEnabled = prefs[KEY_CONSENT_CONTINUOUS_LOCATION] ?: false,
            appInventoryEnabled = prefs[KEY_CONSENT_APP_INVENTORY] ?: false,
            securityEventsEnabled = prefs[KEY_CONSENT_SECURITY_EVENTS] ?: true,
            collectionPaused = prefs[KEY_COLLECTION_PAUSED] ?: false,
        ).normalized()

        val screenLock = runCatching {
            ScreenLockPolicyLevel.valueOf(prefs[KEY_ENT_SCREEN_LOCK] ?: ScreenLockPolicyLevel.NONE.name)
        }.getOrDefault(ScreenLockPolicyLevel.NONE)

        val restrictedPackages = prefs[KEY_ENT_RESTRICTED_PKGS]?.let { raw ->
            runCatching { stringListAdapter.fromJson(raw).orEmpty() }.getOrDefault(emptyList())
        }.orEmpty()

        val enterprisePolicy = EnterprisePolicyState(
            organizationId = prefs[KEY_ENT_ORG_ID],
            organizationName = prefs[KEY_ENT_ORG_NAME] ?: "",
            screenLockLevel = screenLock,
            cameraRestricted = prefs[KEY_ENT_CAMERA_RESTRICTED] ?: false,
            usbTransferRestricted = prefs[KEY_ENT_USB_RESTRICTED] ?: false,
            managedWifiSsid = prefs[KEY_ENT_WIFI_SSID],
            restrictedPackages = restrictedPackages,
        )

        val auditJson = prefs[KEY_RECENT_AUDITS]
        val audits = if (auditJson.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching { auditAdapter.fromJson(auditJson).orEmpty() }.getOrDefault(emptyList())
        }

        StoredAppPreferences(
            disclosureAccepted = prefs[KEY_DISCLOSURE_ACCEPTED] ?: false,
            disclosureAcceptedAtEpochMs = prefs[KEY_DISCLOSURE_ACCEPTED_AT],
            managementMode = mode,
            consentState = consent,
            enterprisePolicyState = enterprisePolicy,
            lastSuccessfulSyncEpochMs = prefs[KEY_LAST_SUCCESSFUL_SYNC],
            recentAuditRecords = audits,
            customServerUrl = prefs[KEY_CUSTOM_SERVER_URL],
        )
    }

    private val syncUrlPrefs by lazy {
        context.getSharedPreferences(SYNC_URL_PREFS, Context.MODE_PRIVATE)
    }

    fun getServerUrlSync(defaultUrl: String): String {
        return syncUrlPrefs.getString(KEY_SYNC_SERVER_URL, null)
            ?.takeIf { it.isNotBlank() }
            ?: defaultUrl
    }

    suspend fun setCustomServerUrl(url: String) {
        syncUrlPrefs.edit().putString(KEY_SYNC_SERVER_URL, url).apply()
        context.gooxPreferencesDataStore.edit { prefs ->
            prefs[KEY_CUSTOM_SERVER_URL] = url
        }
    }

    suspend fun setManagementMode(mode: ManagementMode) {
        context.gooxPreferencesDataStore.edit { prefs ->
            prefs[KEY_MANAGEMENT_MODE] = mode.name
        }
    }

    suspend fun setDisclosureAccepted(timestampEpochMs: Long = System.currentTimeMillis()) {
        context.gooxPreferencesDataStore.edit { prefs ->
            prefs[KEY_DISCLOSURE_ACCEPTED] = true
            prefs[KEY_DISCLOSURE_ACCEPTED_AT] = timestampEpochMs
        }
    }

    suspend fun saveConsentState(state: ConsentState) {
        val normalized = state.normalized()
        context.gooxPreferencesDataStore.edit { prefs ->
            prefs[KEY_CONSENT_HEALTH] = normalized.deviceHealthEnabled
            prefs[KEY_CONSENT_LOCATION] = normalized.locationEnabled
            prefs[KEY_LOCATION_PRECISION] = normalized.locationPrecision.name
            prefs[KEY_CONSENT_CONTINUOUS_LOCATION] = normalized.continuousLocationEnabled
            prefs[KEY_CONSENT_APP_INVENTORY] = normalized.appInventoryEnabled
            prefs[KEY_CONSENT_SECURITY_EVENTS] = normalized.securityEventsEnabled
            prefs[KEY_COLLECTION_PAUSED] = normalized.collectionPaused
        }
    }

    suspend fun saveEnterprisePolicyState(policy: EnterprisePolicyState) {
        context.gooxPreferencesDataStore.edit { prefs ->
            if (policy.organizationId != null) prefs[KEY_ENT_ORG_ID] = policy.organizationId else prefs.remove(KEY_ENT_ORG_ID)
            prefs[KEY_ENT_ORG_NAME] = policy.organizationName
            prefs[KEY_ENT_SCREEN_LOCK] = policy.screenLockLevel.name
            prefs[KEY_ENT_CAMERA_RESTRICTED] = policy.cameraRestricted
            prefs[KEY_ENT_USB_RESTRICTED] = policy.usbTransferRestricted
            if (policy.managedWifiSsid != null) prefs[KEY_ENT_WIFI_SSID] = policy.managedWifiSsid else prefs.remove(KEY_ENT_WIFI_SSID)
            prefs[KEY_ENT_RESTRICTED_PKGS] = stringListAdapter.toJson(policy.restrictedPackages)
        }
    }

    suspend fun setLastSuccessfulSync(timestampEpochMs: Long) {
        context.gooxPreferencesDataStore.edit { prefs ->
            prefs[KEY_LAST_SUCCESSFUL_SYNC] = timestampEpochMs
        }
    }

    suspend fun appendAuditRecord(record: LocalAuditRecord) {
        context.gooxPreferencesDataStore.edit { prefs ->
            val currentJson = prefs[KEY_RECENT_AUDITS]
            val current = if (currentJson.isNullOrBlank()) {
                emptyList()
            } else {
                runCatching { auditAdapter.fromJson(currentJson).orEmpty() }.getOrDefault(emptyList())
            }
            val updated = (listOf(record) + current).take(MAX_LOCAL_AUDIT_RECORDS)
            prefs[KEY_RECENT_AUDITS] = auditAdapter.toJson(updated)
        }
    }

    suspend fun resetDeviceStatePreservingDisclosure() {
        context.gooxPreferencesDataStore.edit { prefs ->
            prefs.remove(KEY_LAST_SUCCESSFUL_SYNC)
            prefs[KEY_CONSENT_LOCATION] = false
            prefs[KEY_CONSENT_CONTINUOUS_LOCATION] = false
            prefs[KEY_CONSENT_APP_INVENTORY] = false
            prefs[KEY_LOCATION_PRECISION] = LocationPrecision.APPROXIMATE.name
            prefs[KEY_COLLECTION_PAUSED] = false
            prefs.remove(KEY_ENT_WIFI_SSID)
            prefs.remove(KEY_ENT_RESTRICTED_PKGS)
            prefs[KEY_ENT_SCREEN_LOCK] = ScreenLockPolicyLevel.NONE.name
            prefs[KEY_ENT_CAMERA_RESTRICTED] = false
            prefs[KEY_ENT_USB_RESTRICTED] = false
        }
    }

    companion object {
        private const val MAX_LOCAL_AUDIT_RECORDS = 80

        private val KEY_DISCLOSURE_ACCEPTED = booleanPreferencesKey("disclosure_accepted")
        private val KEY_DISCLOSURE_ACCEPTED_AT = longPreferencesKey("disclosure_accepted_at")
        private val KEY_MANAGEMENT_MODE = stringPreferencesKey("management_mode")
        private val KEY_CONSENT_HEALTH = booleanPreferencesKey("consent_health")
        private val KEY_CONSENT_LOCATION = booleanPreferencesKey("consent_location")
        private val KEY_LOCATION_PRECISION = stringPreferencesKey("consent_location_precision")
        private val KEY_CONSENT_CONTINUOUS_LOCATION = booleanPreferencesKey("consent_continuous_location")
        private val KEY_CONSENT_APP_INVENTORY = booleanPreferencesKey("consent_app_inventory")
        private val KEY_CONSENT_SECURITY_EVENTS = booleanPreferencesKey("consent_security_events")
        private val KEY_COLLECTION_PAUSED = booleanPreferencesKey("collection_paused")
        private val KEY_LAST_SUCCESSFUL_SYNC = longPreferencesKey("last_successful_sync")
        private val KEY_RECENT_AUDITS = stringPreferencesKey("recent_audit_records")

        private val KEY_ENT_ORG_ID = stringPreferencesKey("ent_org_id")
        private val KEY_ENT_ORG_NAME = stringPreferencesKey("ent_org_name")
        private val KEY_ENT_SCREEN_LOCK = stringPreferencesKey("ent_screen_lock")
        private val KEY_ENT_CAMERA_RESTRICTED = booleanPreferencesKey("ent_camera_restricted")
        private val KEY_ENT_USB_RESTRICTED = booleanPreferencesKey("ent_usb_restricted")
        private val KEY_ENT_WIFI_SSID = stringPreferencesKey("ent_wifi_ssid")
        private val KEY_ENT_RESTRICTED_PKGS = stringPreferencesKey("ent_restricted_pkgs")
        private val KEY_CUSTOM_SERVER_URL = stringPreferencesKey("custom_server_url")
        private const val SYNC_URL_PREFS = "goox_server_endpoint"
        private const val KEY_SYNC_SERVER_URL = "server_url"
    }
}
