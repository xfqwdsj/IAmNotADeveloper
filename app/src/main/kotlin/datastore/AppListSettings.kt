package top.ltfan.notdeveloper.datastore

import android.os.Parcelable
import androidx.annotation.StringRes
import kotlinx.parcelize.Parcelize
import kotlinx.serialization.Serializable
import top.ltfan.m3x.datastore.annotation.Store
import top.ltfan.notdeveloper.R
import top.ltfan.notdeveloper.data.UserInfo

@Parcelize
@Serializable
@Store(codec = AppCodec::class)
data class AppListSettings(
    val selectedUser: UserInfo = UserInfo.current,
    val sort: AppSort = AppSort.Label,
    val filtered: Set<AppFilter> = setOf(AppFilter.System),
) : Parcelable

enum class AppSort(@param:StringRes val labelRes: Int) {
    Label(R.string.item_apps_bottom_sheet_filter_sort_label),
    Package(R.string.item_apps_bottom_sheet_filter_sort_package),
    Updated(R.string.item_apps_bottom_sheet_filter_sort_updated),
}

enum class AppFilter(@param:StringRes val labelRes: Int) {
    All(R.string.item_apps_bottom_sheet_filter_all),
    Configured(R.string.item_apps_bottom_sheet_filter_configured),
    Unconfigured(R.string.item_apps_bottom_sheet_filter_unconfigured),
    System(R.string.item_apps_bottom_sheet_filter_system);

    companion object {
        val toggleableEntries = entries.drop(1).toSet()
        val groupingEntries = setOf(Configured, Unconfigured)
    }
}
