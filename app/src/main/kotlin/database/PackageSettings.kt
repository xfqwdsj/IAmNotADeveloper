package top.ltfan.notdeveloper.database

import android.app.Application
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Database(
    entities =
        [PackageInfo::class, Detection::class, GlobalDetection::class, ConfigurationPolicy::class],
    version = 270100,
    exportSchema = true,
)
abstract class PackageSettingsDatabase : RoomDatabase() {
    abstract fun dao(): PackageSettingsDao

    companion object {
        const val DATABASE_NAME = "module_configuration.db"

        context(application: Application)
        fun get() =
            Room.databaseBuilder(
                    application,
                    PackageSettingsDatabase::class.java,
                    DATABASE_NAME,
                )
                .build()
    }
}

@Entity(primaryKeys = ["packageName", "userId"], indices = [Index("userId")])
data class PackageInfo(
    val packageName: String,
    val userId: Int,
    val appId: Int,
)

@Entity(
    primaryKeys = ["packageName", "userId", "methodName"],
    foreignKeys =
        [
            ForeignKey(
                entity = PackageInfo::class,
                parentColumns = ["packageName", "userId"],
                childColumns = ["packageName", "userId"],
                onDelete = ForeignKey.CASCADE,
            ),
        ],
)
data class Detection(
    val packageName: String,
    val userId: Int,
    val methodName: String,
    val enabled: Boolean,
)

@Entity
data class GlobalDetection(
    @PrimaryKey val methodName: String,
    val enabled: Boolean,
)

@Entity
data class ConfigurationPolicy(@PrimaryKey val id: Int = 0, val forceGlobal: Boolean = false)

internal const val OVERRIDE_QUERY =
    """
SELECT enabled FROM Detection JOIN PackageInfo USING(packageName, userId)
WHERE packageName = :packageName AND userId = :userId AND appId = :appId AND methodName = :methodName
"""

internal const val EFFECTIVE_DETECTION_QUERY =
    """
SELECT CASE WHEN COALESCE((SELECT forceGlobal FROM ConfigurationPolicy WHERE id = 0), 0)
    THEN COALESCE((SELECT enabled FROM GlobalDetection WHERE methodName = :methodName), 1)
    ELSE COALESCE(($OVERRIDE_QUERY), (SELECT enabled FROM GlobalDetection WHERE methodName = :methodName), 1)
END
"""

@Dao
interface PackageSettingsDao {
    @Query("SELECT COALESCE((SELECT forceGlobal FROM ConfigurationPolicy WHERE id = 0), 0)")
    fun forceGlobalFlow(): Flow<Boolean>

    @Query("INSERT OR REPLACE INTO ConfigurationPolicy (id, forceGlobal) VALUES (0, :value)")
    suspend fun setForceGlobal(value: Boolean)

    @Query(EFFECTIVE_DETECTION_QUERY)
    fun resolveDetection(packageName: String, userId: Int, appId: Int, methodName: String): Boolean

    @Query(
        "INSERT OR IGNORE INTO PackageInfo (packageName, userId, appId) VALUES (:packageName, :userId, :appId)",
    )
    suspend fun insertPackageInfo(packageName: String, userId: Int, appId: Int)

    @Query(
        "DELETE FROM PackageInfo WHERE packageName = :packageName AND userId = :userId AND appId = :appId",
    )
    suspend fun deletePackageInfo(packageName: String, userId: Int, appId: Int)

    @Query("SELECT * FROM PackageInfo WHERE userId = :userId")
    fun getPackageInfoFlow(userId: Int): Flow<List<PackageInfo>>

    @Query(REPLACE_STALE_INSTALL)
    suspend fun deleteStaleInstall(packageName: String, userId: Int, appId: Int)

    @Query(
        "INSERT OR REPLACE INTO Detection (packageName, userId, methodName, enabled) VALUES (:packageName, :userId, :methodName, :enabled)",
    )
    suspend fun insertDetection(
        packageName: String,
        userId: Int,
        methodName: String,
        enabled: Boolean,
    )

    @Query(OVERRIDE_QUERY)
    fun getOverrideFlow(
        packageName: String,
        userId: Int,
        appId: Int,
        methodName: String,
    ): Flow<Boolean?>

    @Query(
        "DELETE FROM Detection WHERE packageName = :packageName AND userId = :userId AND methodName = :methodName AND EXISTS (SELECT 1 FROM PackageInfo WHERE packageName = :packageName AND userId = :userId AND appId = :appId)",
    )
    suspend fun deleteDetection(packageName: String, userId: Int, appId: Int, methodName: String)

    @Query(
        "DELETE FROM PackageInfo WHERE packageName = :packageName AND userId = :userId AND appId = :appId AND NOT EXISTS (SELECT 1 FROM Detection WHERE packageName = :packageName AND userId = :userId)",
    )
    suspend fun deleteEmptyPackage(packageName: String, userId: Int, appId: Int)

    @Transaction
    suspend fun setOverride(packageInfo: PackageInfo, methodName: String, value: Boolean?) {
        val [name, user, app] = packageInfo
        if (value == null) {
            deleteDetection(name, user, app, methodName)
            deleteEmptyPackage(name, user, app)
        } else {
            deleteStaleInstall(name, user, app)
            insertPackageInfo(name, user, app)
            insertDetection(name, user, methodName, value)
        }
    }

    @Query(
        "INSERT OR REPLACE INTO GlobalDetection (methodName, enabled) VALUES (:methodName, :enabled)",
    )
    suspend fun insertGlobalDetection(methodName: String, enabled: Boolean)

    @Query(
        "SELECT COALESCE((SELECT enabled FROM GlobalDetection WHERE methodName = :methodName), 1)",
    )
    fun isGlobalDetectionEnabledFlow(methodName: String): Flow<Boolean>
}

internal const val REPLACE_STALE_INSTALL =
    "DELETE FROM PackageInfo WHERE packageName = :packageName AND userId = :userId AND appId != :appId"
