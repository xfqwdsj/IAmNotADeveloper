package top.ltfan.notdeveloper.service

import com.github.kr328.kaidl.BinderInterface
import top.ltfan.notdeveloper.database.PackageSettingsDao

/** Read-only endpoint acquired by the settings provider. Configuration writes stay in the app. */
@BinderInterface
interface DatabaseServiceInterface {
    fun resolveDetection(packageName: String, userId: Int, appId: Int, methodName: String): Boolean
}

class DatabaseService(private val dao: PackageSettingsDao) : DatabaseServiceInterface {
    override fun resolveDetection(
        packageName: String,
        userId: Int,
        appId: Int,
        methodName: String,
    ): Boolean = dao.resolveDetection(packageName, userId, appId, methodName)
}
