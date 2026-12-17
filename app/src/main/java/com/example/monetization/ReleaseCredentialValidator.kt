package com.example.monetization

import org.json.JSONObject

/**
 * Validates production Firebase (`google-services.json`) and AdMob credentials
 * so placeholder or Google test IDs cannot ship in release builds.
 */
object ReleaseCredentialValidator {
    const val GOOGLE_TEST_ADMOB_PREFIX = "ca-app-pub-3940256099942544"
    const val PLACEHOLDER_PROJECT_ID = "atom-strike-dev"
    const val PLACEHOLDER_PROJECT_NUMBER = "100000000000"

    val requiredAdMobKeys: List<String> =
        listOf(
            "ADMOB_APP_ID",
            "ADMOB_REWARDED_REVIVE_AD_UNIT_ID",
            "ADMOB_REWARDED_DOUBLE_CORES_AD_UNIT_ID",
            "ADMOB_REWARDED_REROLL_AD_UNIT_ID",
        )

    fun validate(
        googleServicesJson: String?,
        adMobConfig: Map<String, String>,
    ): List<String> {
        val violations = mutableListOf<String>()
        violations += validateGoogleServicesJson(googleServicesJson)
        violations += validateAdMobConfig(adMobConfig)
        return violations
    }

    fun validateGoogleServicesJson(rawJson: String?): List<String> {
        if (rawJson.isNullOrBlank()) {
            return listOf("app/google-services.json is missing or empty.")
        }
        val root =
            runCatching { JSONObject(rawJson) }.getOrElse {
                return listOf("app/google-services.json is not valid JSON.")
            }

        val violations = mutableListOf<String>()
        val projectInfo = root.optJSONObject("project_info")
        val projectId = projectInfo?.optString("project_id").orEmpty().trim()
        val projectNumber = projectInfo?.optString("project_number").orEmpty().trim()

        if (projectId.isBlank() ||
            projectId.equals(PLACEHOLDER_PROJECT_ID, ignoreCase = true) ||
            projectId.contains("placeholder", ignoreCase = true)
        ) {
            violations += "app/google-services.json contains placeholder project_id ('$projectId')."
        }

        if (projectNumber.isBlank() || projectNumber == PLACEHOLDER_PROJECT_NUMBER) {
            violations += "app/google-services.json contains placeholder project_number ('$projectNumber')."
        }

        val clients = root.optJSONArray("client")
        if (clients == null || clients.length() == 0) {
            violations += "app/google-services.json does not define any Firebase Android clients."
            return violations
        }

        for (i in 0 until clients.length()) {
            val client = clients.optJSONObject(i) ?: continue
            val clientInfo = client.optJSONObject("client_info")
            val mobileSdkAppId = clientInfo?.optString("mobilesdk_app_id").orEmpty().trim()
            if (mobileSdkAppId.isBlank() ||
                mobileSdkAppId.contains("0000000000000000000001") ||
                mobileSdkAppId.startsWith("1:$PLACEHOLDER_PROJECT_NUMBER:")
            ) {
                violations += "app/google-services.json contains placeholder mobilesdk_app_id."
            }

            val apiKeys = client.optJSONArray("api_key")
            if (apiKeys == null || apiKeys.length() == 0) {
                violations += "app/google-services.json client[$i] is missing api_key."
            } else {
                for (k in 0 until apiKeys.length()) {
                    val key =
                        apiKeys
                            .optJSONObject(k)
                            ?.optString("current_key")
                            .orEmpty()
                            .trim()
                    if (key.isBlank() ||
                        key.contains("placeholder", ignoreCase = true) ||
                        key.contains("0000000")
                    ) {
                        violations += "app/google-services.json contains placeholder API key."
                    }
                }
            }

            val oauthClients = client.optJSONArray("oauth_client")
            if (oauthClients != null) {
                for (o in 0 until oauthClients.length()) {
                    val clientId =
                        oauthClients
                            .optJSONObject(o)
                            ?.optString("client_id")
                            .orEmpty()
                            .trim()
                    if (clientId.contains("placeholder", ignoreCase = true) ||
                        clientId.startsWith("$PLACEHOLDER_PROJECT_NUMBER-")
                    ) {
                        violations += "app/google-services.json contains placeholder OAuth client_id."
                    }
                }
            }

            val otherOauthClients =
                client
                    .optJSONObject("services")
                    ?.optJSONObject("appinvite_service")
                    ?.optJSONArray("other_platform_oauth_client")
            if (otherOauthClients != null) {
                for (o in 0 until otherOauthClients.length()) {
                    val clientId =
                        otherOauthClients
                            .optJSONObject(o)
                            ?.optString("client_id")
                            .orEmpty()
                            .trim()
                    if (clientId.contains("placeholder", ignoreCase = true) ||
                        clientId.startsWith("$PLACEHOLDER_PROJECT_NUMBER-")
                    ) {
                        violations += "app/google-services.json contains placeholder other_platform_oauth_client."
                    }
                }
            }
        }

        return violations.distinct()
    }

    fun validateAdMobConfig(adMobConfig: Map<String, String>): List<String> {
        val violations = mutableListOf<String>()
        for (key in requiredAdMobKeys) {
            val value = adMobConfig[key]?.trim().orEmpty()
            when {
                value.isBlank() -> {
                    violations += "$key is missing or blank."
                }

                value.startsWith(GOOGLE_TEST_ADMOB_PREFIX) ||
                    value.contains(GOOGLE_TEST_ADMOB_PREFIX) -> {
                    violations += "$key uses Google test AdMob ID prefix ($GOOGLE_TEST_ADMOB_PREFIX)."
                }

                value.contains("placeholder", ignoreCase = true) -> {
                    violations += "$key contains a placeholder value."
                }
            }
        }
        return violations
    }
}
