package com.example

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.res.XmlResourceParser
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30, 36])
class BackupConfigurationTest {
    private data class ExcludeRule(
        val domain: String?,
        val path: String?,
    )

    @Test
    fun mergedManifestDisablesBackupAndRetainsExclusionRuleReferences() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        assertEquals(
            "Merged manifest must disable Android backup via android:allowBackup=\"false\"",
            0,
            context.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP,
        )

        var foundApplicationTag = false
        var allowBackupAttr: Boolean? = null
        var fullBackupContentResId = 0
        var dataExtractionRulesResId = 0

        context.assets.openXmlResourceParser("AndroidManifest.xml").use { parser ->
            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                if (eventType == XmlPullParser.START_TAG && parser.name == "application") {
                    foundApplicationTag = true
                    allowBackupAttr = parser.getAttributeBooleanValue(ANDROID_NAMESPACE, "allowBackup", true)
                    fullBackupContentResId =
                        parser.getAttributeResourceValue(ANDROID_NAMESPACE, "fullBackupContent", 0)
                    dataExtractionRulesResId =
                        parser.getAttributeResourceValue(ANDROID_NAMESPACE, "dataExtractionRules", 0)
                    break
                }
                eventType = parser.next()
            }
        }

        assertTrue("Expected <application> element in merged AndroidManifest.xml", foundApplicationTag)
        assertFalse(
            "Merged AndroidManifest.xml must explicitly set android:allowBackup=\"false\"",
            allowBackupAttr ?: true,
        )
        assertEquals(
            "Merged AndroidManifest.xml must keep android:fullBackupContent=\"@xml/backup_rules\"",
            R.xml.backup_rules,
            fullBackupContentResId,
        )
        assertEquals(
            "Merged AndroidManifest.xml must keep android:dataExtractionRules=\"@xml/data_extraction_rules\"",
            R.xml.data_extraction_rules,
            dataExtractionRulesResId,
        )
    }

    @Test
    fun backupRulesExcludeDatabasesAndSharedPrefs() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val rulesBySection = parseExcludeRulesBySection(context.resources.getXml(R.xml.backup_rules))

        val fullBackupRules = rulesBySection["full-backup-content"].orEmpty()
        assertTrue(
            "backup_rules.xml must exclude all databases inside <full-backup-content>",
            ExcludeRule(domain = "database", path = ".") in fullBackupRules,
        )
        assertTrue(
            "backup_rules.xml must exclude all shared preferences inside <full-backup-content>",
            ExcludeRule(domain = "sharedpref", path = ".") in fullBackupRules,
        )
    }

    @Test
    fun dataExtractionRulesExcludeDatabasesAndSharedPrefsForCloudAndDeviceTransfer() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val rulesBySection = parseExcludeRulesBySection(context.resources.getXml(R.xml.data_extraction_rules))

        val cloudBackupRules = rulesBySection["cloud-backup"].orEmpty()
        assertTrue(
            "data_extraction_rules.xml must exclude all databases inside <cloud-backup>",
            ExcludeRule(domain = "database", path = ".") in cloudBackupRules,
        )
        assertTrue(
            "data_extraction_rules.xml must exclude all shared preferences inside <cloud-backup>",
            ExcludeRule(domain = "sharedpref", path = ".") in cloudBackupRules,
        )

        val deviceTransferRules = rulesBySection["device-transfer"].orEmpty()
        assertTrue(
            "data_extraction_rules.xml must exclude all databases inside <device-transfer>",
            ExcludeRule(domain = "database", path = ".") in deviceTransferRules,
        )
        assertTrue(
            "data_extraction_rules.xml must exclude all shared preferences inside <device-transfer>",
            ExcludeRule(domain = "sharedpref", path = ".") in deviceTransferRules,
        )
    }

    private fun parseExcludeRulesBySection(parser: XmlResourceParser): Map<String, Set<ExcludeRule>> {
        val rulesBySection = mutableMapOf<String, MutableSet<ExcludeRule>>()
        val tagStack = ArrayDeque<String>()

        parser.use { xml ->
            var eventType = xml.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        val tagName = xml.name
                        if (tagName == "exclude") {
                            val parentSection = tagStack.lastOrNull()
                            if (parentSection != null) {
                                val domain = xml.getAttributeValue(null, "domain")
                                val path = xml.getAttributeValue(null, "path")
                                rulesBySection.getOrPut(parentSection) { mutableSetOf() }.add(
                                    ExcludeRule(domain = domain, path = path),
                                )
                            }
                        }
                        tagStack.addLast(tagName)
                    }

                    XmlPullParser.END_TAG -> {
                        if (tagStack.isNotEmpty()) {
                            tagStack.removeLast()
                        }
                    }
                }
                eventType = xml.next()
            }
        }

        return rulesBySection
    }

    private companion object {
        const val ANDROID_NAMESPACE = "http://schemas.android.com/apk/res/android"
    }
}
