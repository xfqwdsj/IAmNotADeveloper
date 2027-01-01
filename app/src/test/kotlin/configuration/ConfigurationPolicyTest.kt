package top.ltfan.notdeveloper.configuration

import java.sql.Connection
import java.sql.DriverManager
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import top.ltfan.notdeveloper.database.EFFECTIVE_DETECTION_QUERY
import top.ltfan.notdeveloper.database.REPLACE_STALE_INSTALL

/**
 * Runs the exact Room resolution SQL against SQLite, including persisted force and user scoping.
 */
class ConfigurationPolicyTest {
    private lateinit var db: Connection

    @BeforeTest
    fun open() {
        db = DriverManager.getConnection("jdbc:sqlite::memory:")
        execute("PRAGMA foreign_keys = ON")
        execute(
            "CREATE TABLE PackageInfo (packageName TEXT NOT NULL, userId INTEGER NOT NULL, appId INTEGER NOT NULL, PRIMARY KEY(packageName, userId))",
        )
        execute(
            "CREATE TABLE Detection (packageName TEXT NOT NULL, userId INTEGER NOT NULL, methodName TEXT NOT NULL, enabled INTEGER NOT NULL, PRIMARY KEY(packageName,userId,methodName), FOREIGN KEY(packageName,userId) REFERENCES PackageInfo(packageName,userId) ON DELETE CASCADE)",
        )
        execute(
            "CREATE TABLE GlobalDetection (methodName TEXT PRIMARY KEY NOT NULL, enabled INTEGER NOT NULL)",
        )
        execute(
            "CREATE TABLE ConfigurationPolicy (id INTEGER PRIMARY KEY NOT NULL, forceGlobal INTEGER NOT NULL)",
        )
    }

    @AfterTest fun close() = db.close()

    @Test
    fun allPolicyCombinationsMatchPersistedResolution() {
        for (global in listOf(false, true)) for (override in
            listOf(null, false, true)) for (force in listOf(false, true)) {
            setGlobal(global)
            setOverride(0, override)
            execute("INSERT OR REPLACE INTO ConfigurationPolicy VALUES (0, ${force.bit})")
            assertEquals(ConfigurationPolicy.resolve(global, override, force), resolve(0))
        }
    }

    @Test
    fun changingGlobalDefaultsCannotReleaseAnExplicitlyHiddenApp() {
        setGlobal(true)
        setOverride(0, true)
        setGlobal(false)
        assertTrue(resolve(0))
        assertFalse(resolve(10))
    }

    @Test
    fun forceDoesNotRewriteOverridesAndTurningItOffRestoresThem() {
        setGlobal(false)
        setOverride(0, true)
        execute("INSERT INTO ConfigurationPolicy VALUES (0, 1)")
        assertFalse(resolve(0))
        execute("UPDATE ConfigurationPolicy SET forceGlobal = 0")
        assertTrue(resolve(0))
    }

    @Test
    fun twoUsersOfTheSamePackageRemainIndependentAndClearInherits() {
        setGlobal(false)
        setOverride(0, true)
        setOverride(10, false)
        assertTrue(resolve(0))
        assertFalse(resolve(10))
        execute("DELETE FROM PackageInfo WHERE packageName = 'example.app' AND userId = 0")
        assertFalse(resolve(0))
        setGlobal(true)
        assertTrue(resolve(0))
        assertFalse(resolve(10))
    }

    @Test
    fun restoringOneItemToInheritanceKeepsOtherOverrides() {
        setGlobal(false)
        setOverride(0, true)
        execute("INSERT INTO Detection VALUES ('example.app',0,'development_settings_enabled',1)")
        setOverride(0, null)
        assertFalse(resolve(0))
        assertTrue(resolve(0, "development_settings_enabled"))
    }

    @Test
    fun reinstalledAppInheritsGlobalInsteadOfPreviousInstall() {
        setOverride(0, false)
        assertTrue(resolve(0, appId = 10002))
    }

    @Test
    fun writingNewInstallRemovesOldSiblingsButNotAnotherUser() {
        setOverride(0, false)
        setOverride(10, false)
        fun clean(app: Int) =
            execute(
                REPLACE_STALE_INSTALL.replace(":packageName", "'example.app'")
                    .replace(":userId", "0")
                    .replace(":appId", "$app"),
            )
        clean(10001)
        assertFalse(resolve(0))
        clean(10002)
        execute("INSERT INTO PackageInfo VALUES ('example.app', 0, 10002)")
        assertTrue(resolve(0, appId = 10002))
        assertFalse(resolve(10))
    }

    @Test
    fun emptyDatabaseDefaultsToHiding() {
        assertTrue(resolve(0))
    }

    @Test
    fun legacyAndModernProvidersKeepTheirOwnCachePaths() {
        assertTrue(requiresTableCacheBypass(setOf(2)))
        assertFalse(requiresTableCacheBypass(setOf(5)))
        assertFalse(requiresTableCacheBypass(setOf(6)))
        assertTrue(requiresTableCacheBypass(emptySet()))
        assertTrue(requiresTableCacheBypass(setOf(2, 5)))
    }

    private fun setGlobal(value: Boolean) =
        execute("INSERT OR REPLACE INTO GlobalDetection VALUES ('adb_enabled', ${value.bit})")

    private fun setOverride(user: Int, value: Boolean?) {
        execute("INSERT OR IGNORE INTO PackageInfo VALUES ('example.app',$user,10001)")
        if (value == null)
            execute(
                "DELETE FROM Detection WHERE packageName = 'example.app' AND userId = $user AND methodName = 'adb_enabled'",
            )
        else
            execute(
                "INSERT OR REPLACE INTO Detection VALUES ('example.app',$user,'adb_enabled',${value.bit})",
            )
    }

    private fun resolve(user: Int, method: String = "adb_enabled", appId: Int = 10001): Boolean {
        val sql =
            EFFECTIVE_DETECTION_QUERY.replace(":methodName", "'$method'")
                .replace(":packageName", "'example.app'")
                .replace(":userId", "$user")
                .replace(":appId", "$appId")
        return db.createStatement().use { statement ->
            statement.executeQuery(sql).use {
                it.next()
                it.getBoolean(1)
            }
        }
    }

    private fun execute(sql: String) {
        db.createStatement().use { it.execute(sql) }
    }

    private val Boolean.bit
        get() = if (this) 1 else 0
}
