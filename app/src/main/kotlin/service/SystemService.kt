package top.ltfan.notdeveloper.service

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.pm.PackageInfo
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.Parcel
import android.os.Parcelable
import android.os.UserHandle
import android.os.UserManager
import android.provider.Settings
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import com.github.kr328.kaidl.BinderInterface
import kotlinx.parcelize.Parcelize
import top.ltfan.notdeveloper.BuildConfig
import top.ltfan.notdeveloper.data.PackageInfoWrapper
import top.ltfan.notdeveloper.data.UserInfo
import top.ltfan.notdeveloper.data.UserInfoName
import top.ltfan.notdeveloper.data.wrapped
import top.ltfan.notdeveloper.database.PackageInfo as DatabasePackageInfo
import top.ltfan.notdeveloper.database.ParcelablePackageInfo
import top.ltfan.notdeveloper.detection.DetectionMethod
import top.ltfan.notdeveloper.log.Log
import top.ltfan.notdeveloper.log.callingPackageNotFoundWhen
import top.ltfan.notdeveloper.log.invalidPackage
import top.ltfan.notdeveloper.provider.SystemServiceProvider
import top.ltfan.notdeveloper.provider.getInterfaceOrNull
import top.ltfan.notdeveloper.util.Reflect
import top.ltfan.notdeveloper.util.clearBinderCallingIdentity

const val CallMethodNotify = "NOTIFY"
const val BundleExtraType = "type"

/**
 * Cross-process contract served from system server, which can enumerate every user and their
 * packages on behalf of the module app.
 */
@BinderInterface
interface SystemServiceTransport {
    fun queryUsers(userIds: List<Int> = emptyList()): List<UserInfo>

    fun openAppsByUserId(userIds: List<Int>): PackageListSnapshot

    fun openAppsByInfo(databaseList: List<ParcelablePackageInfo>): PackageListSnapshot

    fun notifySettingChange(name: String, type: Int)
}

@Parcelize data class PackageListSnapshot(val pages: IBinder, val size: Int) : Parcelable

@BinderInterface
interface PackageListPages {
    fun readPage(offset: Int): List<PackageInfoWrapper>
}

private const val PackagePageSize = 32
private const val PackagePageBytes = 128 * 1024

private fun List<PackageInfoWrapper>.openSnapshot(): PackageListSnapshot {
    val callerUid = Binder.getCallingUid()
    val pages =
        object : PackageListPages {
            override fun readPage(offset: Int): List<PackageInfoWrapper> {
                check(Binder.getCallingUid() == callerUid) {
                    "Package snapshot belongs to a different UID"
                }
                require(offset in indices)
                val parcel = Parcel.obtain()
                try {
                    var end = offset
                    val limit = minOf(offset + PackagePageSize, size)
                    while (end < limit) {
                        this@openSnapshot[end].writeToParcel(parcel, 0)
                        if (parcel.dataSize() > PackagePageBytes) break
                        end++
                    }
                    check(end > offset) { "Package info exceeds the transport page limit" }
                    return subList(offset, end)
                } finally {
                    parcel.recycle()
                }
            }
        }
    return PackageListSnapshot(pages.wrap(), size)
}

private fun PackageListSnapshot.readAll(): List<PackageInfoWrapper> =
    buildList(size) {
        val reader = pages.unwrap(PackageListPages::class)
        while (this.size < this@readAll.size) {
            val page = reader.readPage(this.size)
            check(page.isNotEmpty() && page.size <= this@readAll.size - this.size) {
                "Invalid package snapshot page"
            }
            addAll(page)
        }
    }

class SystemService(private val classLoader: ClassLoader) : SystemServiceTransport {
    override fun queryUsers(userIds: List<Int>): List<UserInfo> {
        val identity =
            "${SystemService::class.qualifiedName}.${::queryUsers.name}(${userIds.joinToString()})"
        val application = callingApplication(identity) ?: return emptyList()

        return clearBinderCallingIdentity {
            val userManager =
                application.getSystemService<UserManager>()
                    ?: return@clearBinderCallingIdentity emptyList()
            (Reflect.callMethod(userManager, "getUsers") as List<*>)
                .map { user ->
                    UserInfo(
                        Reflect.getObjectField(user!!, "id") as Int,
                        Reflect.getObjectField(user, "name") as String?,
                        Reflect.getObjectField(user, "flags") as Int,
                    )
                }
                .let { list ->
                    if (userIds.isNotEmpty()) list.filter { it.id in userIds } else list
                }
        }
    }

    override fun openAppsByUserId(userIds: List<Int>): PackageListSnapshot =
        queryAppsByUserId(userIds).openSnapshot()

    private fun queryAppsByUserId(userIds: List<Int>): List<PackageInfoWrapper> {
        val identity =
            "${SystemService::class.qualifiedName}.${::queryAppsByUserId.name}(${userIds.joinToString()})"
        callingApplication(identity) ?: return emptyList()

        val packageManager = packageManager()
        val requestedIds = userIds.ifEmpty { queryUsers().map { it.id } }

        return requestedIds
            .asSequence()
            .flatMap { userId ->
                clearBinderCallingIdentity {
                    // IPackageManager uses long flags from Android 13 onward.
                    val getInstalledPackages =
                        Reflect.bindMethod(packageManager, "getInstalledPackages", 0L, userId)
                            ?: Reflect.bindMethod(packageManager, "getInstalledPackages", 0, userId)
                            ?: error("No supported getInstalledPackages signature")
                    val slice = getInstalledPackages()
                    @Suppress("UNCHECKED_CAST")
                    Reflect.getObjectField(slice!!, "mList") as List<PackageInfo>
                }
            }
            .filter {
                val result = it.applicationInfo != null
                if (!result) {
                    Log.w("Application info for package ${it.packageName} is null, skipping")
                }
                result
            }
            .map { it.wrapped() }
            .toList()
    }

    override fun openAppsByInfo(databaseList: List<ParcelablePackageInfo>): PackageListSnapshot =
        queryAppsByInfo(databaseList).openSnapshot()

    private fun queryAppsByInfo(
        databaseList: List<ParcelablePackageInfo>,
    ): List<PackageInfoWrapper> {
        val identity =
            "${SystemService::class.qualifiedName}.${::queryAppsByInfo.name}(${databaseList.joinToString()})"
        callingApplication(identity) ?: return emptyList()

        val packageManager = packageManager()

        return buildList {
            databaseList.forEach { (packageName, userId, appId) ->
                val info = clearBinderCallingIdentity {
                    val getPackageInfo =
                        Reflect.bindMethod(
                            packageManager,
                            "getPackageInfo",
                            packageName,
                            0L,
                            userId,
                        )
                            ?: Reflect.bindMethod(
                                packageManager,
                                "getPackageInfo",
                                packageName,
                                0,
                                userId,
                            )
                            ?: error("No supported getPackageInfo signature")
                    getPackageInfo() as? PackageInfo ?: return@forEach
                }

                if (info.applicationInfo == null) {
                    Log.w("Application info for $packageName is null, skipping")
                    return@forEach
                }

                val queriedAppId =
                    Reflect.callStaticMethod(
                        UserHandle::class.java,
                        "getAppId",
                        info.applicationInfo?.uid,
                    ) as? Int ?: return@forEach

                if (appId != queriedAppId) {
                    Log.i(
                        "App ID mismatch for package $packageName: expected $appId, got $queriedAppId",
                    )
                    return@forEach
                }

                add(info.wrapped())
            }
        }
    }

    override fun notifySettingChange(name: String, type: Int) {
        val identity =
            "${SystemService::class.qualifiedName}.${::notifySettingChange.name}($name, $type)"
        val application = callingApplication(identity) ?: return

        Log.d("Received notification request for $name")

        val uid = Binder.getCallingUid()
        val userId = Reflect.callStaticMethod(UserHandle::class.java, "getUserId", uid) as Int

        val bundle =
            Bundle().apply {
                putInt(BundleExtraType, type)
                putInt("_user", userId)
            }

        clearBinderCallingIdentity {
            application.contentResolver.call(
                "content://settings".toUri(),
                CallMethodNotify,
                name,
                bundle,
            )
        }

        Log.d("Requested notification for $name with type $type, user ID: $userId")
    }

    private fun callingApplication(identity: String): Application? {
        val application = Reflect.currentApplication()
        val uid = Binder.getCallingUid()
        val packageName =
            application.packageManager.getPackagesForUid(uid)?.takeIf { it.size == 1 }?.first()
                ?: run {
                    Log callingPackageNotFoundWhen identity
                    return null
                }

        if (packageName != BuildConfig.APPLICATION_ID) {
            Log invalidPackage packageName skipping identity
            return null
        }
        return application
    }

    private fun packageManager(): Any {
        val serviceManagerClass = Reflect.findClass("android.os.ServiceManager", classLoader)
        val packageManagerService =
            Reflect.callStaticMethod(serviceManagerClass, "getService", "package")
        val stubClass =
            Reflect.findClass(
                $$"android.content.pm.IPackageManager$Stub",
                classLoader,
            )
        return Reflect.callStaticMethod(stubClass, "asInterface", packageManagerService)!!
    }
}

val SystemServiceTransport.client
    get() = SystemServiceClient(this)

interface SystemServiceClient {
    fun queryUsers(userIds: List<Int>): List<UserInfo>

    fun queryAppsByUserId(userIds: List<Int>): List<PackageInfoWrapper>

    fun queryAppsByInfo(databaseList: List<ParcelablePackageInfo>): List<PackageInfoWrapper>

    fun notifySettingChange(name: String, type: Int)

    fun queryUsers(vararg userId: Int) = queryUsers(userId.toList())

    fun queryUser(userId: Int) = queryUsers(listOf(userId)).firstOrNull()

    fun queryApps(vararg userId: Int) = queryAppsByUserId(userId.toList())

    fun queryApps(databaseList: List<DatabasePackageInfo>) =
        queryAppsByInfo(databaseList.map { ParcelablePackageInfo(it) })

    fun notifySettingChange(method: DetectionMethod.SettingsMethod) {
        notifySettingChange(
            method.settingKey,
            when (method.settingsClass) {
                Settings.Global::class.java -> 0
                Settings.System::class.java -> 1
                Settings.Secure::class.java -> 2
                else -> error("Unknown settings class: ${method.settingsClass}")
            },
        )
    }
}

private fun SystemServiceClient(service: SystemServiceTransport): SystemServiceClient =
    object : SystemServiceClient {
        override fun queryUsers(userIds: List<Int>) = service.queryUsers(userIds)

        override fun queryAppsByUserId(userIds: List<Int>) =
            service.openAppsByUserId(userIds).readAll()

        override fun queryAppsByInfo(databaseList: List<ParcelablePackageInfo>) =
            databaseList.chunked(PackagePageSize).flatMap { service.openAppsByInfo(it).readAll() }

        override fun notifySettingChange(name: String, type: Int) =
            service.notifySettingChange(name, type)
    }

/**
 * In-process fallback used while the system server service is not reachable. It serves the current
 * user and its installed packages.
 */
class LocalSystemService(private val context: Context) : SystemServiceClient {
    private val currentUserId: Int
        get() = context.applicationInfo.uid / 100_000

    override fun queryUsers(userIds: List<Int>): List<UserInfo> {
        val user = UserInfo(currentUserId, UserInfoName.Current, 0)
        return if (userIds.isEmpty() || user.id in userIds) listOf(user) else emptyList()
    }

    @SuppressLint("QueryPermissionsNeeded")
    override fun queryAppsByUserId(userIds: List<Int>): List<PackageInfoWrapper> {
        if (userIds.isNotEmpty() && currentUserId !in userIds) return emptyList()
        return runCatching {
            context.packageManager.getInstalledPackages(0).mapNotNull { info ->
                info.applicationInfo?.let { info.wrapped() }
            }
        }
            .getOrElse {
                Log.Android.e("Failed to query installed packages: ${it.message}", it)
                emptyList()
            }
    }

    override fun queryAppsByInfo(
        databaseList: List<ParcelablePackageInfo>,
    ): List<PackageInfoWrapper> = databaseList.mapNotNull { entry ->
        if (entry.userId != currentUserId) return@mapNotNull null
        runCatching { context.packageManager.getPackageInfo(entry.packageName, 0) }
            .getOrNull()
            ?.takeIf { it.applicationInfo?.uid?.rem(100_000) == entry.appId }
            ?.wrapped()
    }

    override fun notifySettingChange(name: String, type: Int) {
        Log.d("Settings change for $name (type $type) is applied in-process")
    }
}

val Context.remoteSystemService: SystemServiceClient?
    get() = runCatching {
        contentResolver.getInterfaceOrNull(SystemServiceProvider) { binder ->
            if (binder.isBinderAlive) binder.unwrap(SystemServiceTransport::class).client else null
        }
    }
        .onFailure { Log.Android.e("Failed to get SystemService: ${it.message}", it) }
        .getOrNull()
