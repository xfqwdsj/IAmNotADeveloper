package top.ltfan.notdeveloper.data

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import top.ltfan.notdeveloper.datastore.AppFilter
import top.ltfan.notdeveloper.datastore.AppSort

internal fun List<PackageInfoWrapper>.processed(
    manager: PackageManager,
    sort: AppSort,
    excluded: Set<AppFilter>,
): List<PackageInfoWrapper> {
    if (AppFilter.All in excluded) return emptyList()
    val visible =
        if (AppFilter.System in excluded) {
            filter {
                val flags = requireNotNull(it.info.applicationInfo).flags
                flags and
                    (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
            }
        } else this
    // Loading a label can involve resource and package manager calls. Do it once per sort key.
    val labels = mutableMapOf<PackageInfoWrapper, String>()
    val label =
        compareBy<PackageInfoWrapper> { item ->
            labels.getOrPut(item) {
                requireNotNull(item.info.applicationInfo).loadLabel(manager).toString()
            }
        }
    val name = compareBy<PackageInfoWrapper> { it.info.packageName }
    val updated = compareByDescending<PackageInfoWrapper> { it.info.lastUpdateTime }
    return visible.sortedWith(
        when (sort) {
            AppSort.Label -> label then name then updated
            AppSort.Package -> name then label then updated
            AppSort.Updated -> updated then name then label
        },
    )
}
