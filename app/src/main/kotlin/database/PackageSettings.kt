package top.ltfan.notdeveloper.database

import android.app.Application
import android.os.Parcelable
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import kotlinx.parcelize.Parcelize
import kotlinx.parcelize.parcelableCreator
import top.ltfan.notdeveloper.detection.DetectionCategory
import top.ltfan.notdeveloper.detection.DetectionMethod

@Database(
    entities =
        [PackageInfo::class, Detection::class, GlobalDetection::class, ConfigurationPolicy::class],
    version = 1,
    exportSchema = false,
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

@Entity(primaryKeys = ["packageName", "userId"])
data class PackageInfo(
    val packageName: String,
    val userId: Int,
    val appId: Int,
)

@Parcelize
data class ParcelablePackageInfo(
    var packageName: String,
    var userId: Int,
    var appId: Int,
) : Parcelable {
    companion object {
        val CREATOR = parcelableCreator<ParcelablePackageInfo>()
    }

    constructor(
        packageInfo: PackageInfo,
    ) : this(
        packageName = packageInfo.packageName,
        userId = packageInfo.userId,
        appId = packageInfo.appId,
    )

    fun restore() =
        PackageInfo(
            packageName = packageName,
            userId = userId,
            appId = appId,
        )
}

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

internal const val EFFECTIVE_DETECTION_QUERY =
    """
SELECT CASE WHEN COALESCE((SELECT forceGlobal FROM ConfigurationPolicy WHERE id = 0), 0)
THEN COALESCE((SELECT enabled FROM GlobalDetection WHERE methodName = :methodName), 1)
ELSE COALESCE((SELECT enabled FROM Detection WHERE packageName = :packageName AND userId = :userId AND methodName = :methodName), (SELECT enabled FROM GlobalDetection WHERE methodName = :methodName), 1) END
"""

@Dao
interface PackageSettingsDao {
    @Query("SELECT COALESCE((SELECT forceGlobal FROM ConfigurationPolicy WHERE id = 0), 0)")
    fun forceGlobalFlow(): Flow<Boolean>

    @Query("INSERT OR REPLACE INTO ConfigurationPolicy (id, forceGlobal) VALUES (0, :value)")
    suspend fun setForceGlobal(value: Boolean)

    @Query(EFFECTIVE_DETECTION_QUERY)
    fun resolveDetection(packageName: String, userId: Int, methodName: String): Boolean

    @Query(
        "INSERT OR IGNORE INTO PackageInfo (packageName, userId, appId) VALUES (:packageName, :userId, :appId)",
    )
    suspend fun insertPackageInfo(packageName: String, userId: Int, appId: Int)

    @Query("DELETE FROM PackageInfo WHERE packageName = :packageName AND userId = :userId")
    suspend fun deletePackageInfo(packageName: String, userId: Int)

    @Query("SELECT * FROM PackageInfo WHERE packageName = :packageName")
    suspend fun getPackageInfo(packageName: String): List<PackageInfo>

    @Query("SELECT * FROM PackageInfo WHERE packageName = :packageName")
    fun getPackageInfoFlow(packageName: String): Flow<List<PackageInfo>>

    @Query("SELECT * FROM PackageInfo WHERE userId = :userId")
    suspend fun getPackageInfo(userId: Int): List<PackageInfo>

    @Query("SELECT * FROM PackageInfo WHERE userId = :userId")
    fun getPackageInfoFlow(userId: Int): Flow<List<PackageInfo>>

    @Query("SELECT * FROM PackageInfo") fun getPackageInfoFlow(): Flow<List<PackageInfo>>

    @Query(
        "SELECT EXISTS(SELECT 1 FROM PackageInfo WHERE packageName = :packageName AND userId = :userId)",
    )
    suspend fun isPackageExists(packageName: String, userId: Int): Boolean

    @Query(
        "SELECT EXISTS(SELECT 1 FROM PackageInfo WHERE packageName = :packageName AND userId = :userId)",
    )
    fun isPackageExistsFlow(packageName: String, userId: Int): Flow<Boolean>

    @Query(
        "INSERT OR REPLACE INTO Detection (packageName, userId, methodName, enabled) VALUES (:packageName, :userId, :methodName, :enabled)",
    )
    suspend fun insertDetection(
        packageName: String,
        userId: Int,
        methodName: String,
        enabled: Boolean,
    )

    @Transaction
    suspend fun insertDetection(
        packageInfo: PackageInfo,
        method: DetectionMethod,
        enabled: Boolean,
    ) {
        insertDetection(packageInfo.packageName, packageInfo.userId, method.name, enabled)
    }

    @Query(
        "SELECT EXISTS(SELECT 1 FROM Detection WHERE packageName = :packageName AND userId = :userId AND methodName = :methodName)",
    )
    suspend fun isDetectionSet(packageName: String, userId: Int, methodName: String): Boolean

    @Query("SELECT * FROM Detection") fun getAllDetectionsFlow(): Flow<List<Detection>>

    @Query("SELECT * FROM GlobalDetection")
    fun getGlobalDetectionsFlow(): Flow<List<GlobalDetection>>

    @Query(
        "SELECT enabled FROM Detection WHERE packageName = :packageName AND userId = :userId AND methodName = :methodName",
    )
    fun getOverrideFlow(packageName: String, userId: Int, methodName: String): Flow<Boolean?>

    @Query(
        "DELETE FROM Detection WHERE packageName = :packageName AND userId = :userId AND methodName = :methodName",
    )
    suspend fun deleteDetection(packageName: String, userId: Int, methodName: String)

    @Query(
        "UPDATE PackageInfo SET appId = :appId WHERE packageName = :packageName AND userId = :userId",
    )
    suspend fun updateAppId(packageName: String, userId: Int, appId: Int)

    @Query(
        "DELETE FROM PackageInfo WHERE packageName = :packageName AND userId = :userId AND NOT EXISTS (SELECT 1 FROM Detection WHERE packageName = :packageName AND userId = :userId)",
    )
    suspend fun deleteEmptyPackage(packageName: String, userId: Int)

    @Transaction
    suspend fun setOverride(packageInfo: PackageInfo, methodName: String, value: Boolean?) {
        if (value == null) {
            deleteDetection(packageInfo.packageName, packageInfo.userId, methodName)
            deleteEmptyPackage(packageInfo.packageName, packageInfo.userId)
        } else {
            insertPackageInfo(packageInfo.packageName, packageInfo.userId, packageInfo.appId)
            updateAppId(packageInfo.packageName, packageInfo.userId, packageInfo.appId)
            insertDetection(packageInfo.packageName, packageInfo.userId, methodName, value)
        }
    }

    @Query(EFFECTIVE_DETECTION_QUERY)
    suspend fun isDetectionEnabled(packageName: String, userId: Int, methodName: String): Boolean

    @Query(EFFECTIVE_DETECTION_QUERY)
    fun isDetectionEnabledFlow(packageName: String, userId: Int, methodName: String): Flow<Boolean>

    fun isDetectionEnabledFlow(packageInfo: PackageInfo, method: DetectionMethod): Flow<Boolean> {
        return isDetectionEnabledFlow(packageInfo.packageName, packageInfo.userId, method.name)
    }

    @Query("DELETE FROM PackageInfo") suspend fun clearAllPackages()

    @Query(
        "INSERT OR REPLACE INTO GlobalDetection (methodName, enabled) VALUES (:methodName, :enabled)",
    )
    suspend fun insertGlobalDetection(methodName: String, enabled: Boolean)

    @Transaction
    suspend fun insertGlobalDetection(method: DetectionMethod, enabled: Boolean) {
        insertGlobalDetection(method.name, enabled)
    }

    @Query(
        "SELECT COALESCE((SELECT enabled FROM GlobalDetection WHERE methodName = :methodName), 1)",
    )
    suspend fun isGlobalDetectionEnabled(methodName: String): Boolean

    @Query(
        "SELECT COALESCE((SELECT enabled FROM GlobalDetection WHERE methodName = :methodName), 1)",
    )
    fun isGlobalDetectionEnabledFlow(methodName: String): Flow<Boolean>

    fun isGlobalDetectionEnabledFlow(method: DetectionMethod): Flow<Boolean> {
        return isGlobalDetectionEnabledFlow(method.name)
    }

    @Transaction
    suspend fun toggleDetectionEnabled(packageName: String, userId: Int, methodName: String) {
        val currentEnabled = isDetectionEnabled(packageName, userId, methodName)
        insertDetection(packageName, userId, methodName, !currentEnabled)
    }

    @Transaction
    suspend fun enableAllDetectionsForPackage(packageName: String, userId: Int) {
        DetectionCategory.allMethods.forEach { method ->
            insertDetection(packageName, userId, method.name, true)
        }
    }

    @Transaction
    suspend fun disableAllDetectionsForPackage(packageName: String, userId: Int) {
        DetectionCategory.allMethods.forEach { method ->
            insertDetection(packageName, userId, method.name, false)
        }
    }

    @Transaction
    suspend fun initializePackage(packageName: String, userId: Int, appId: Int) {
        insertPackageInfo(packageName, userId, appId)
    }

    @Transaction
    suspend fun toggleGlobalDetectionEnabled(methodName: String) {
        val currentEnabled = isGlobalDetectionEnabled(methodName)
        if (currentEnabled) {
            insertGlobalDetection(methodName, false)
        } else {
            insertGlobalDetection(methodName, true)
        }
    }
}
