package top.ltfan.notdeveloper.ui.page

import androidx.annotation.DrawableRes
import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
sealed class Main : NavKey {
    abstract val navigationLabel: Int

    @get:DrawableRes abstract val navigationIcon: Int

    companion object {
        val pages by lazy { listOf(Overview, Apps, Settings) }
    }
}
