package top.ltfan.notdeveloper.ui.util

import top.ltfan.m3x.backdrop.BackdropRamp
import top.ltfan.m3x.material.backdrop.BackdropPresets
import top.ltfan.m3x.material.backdrop.theme.M3xBackdropTheme

fun appBarBackdropTheme(progressive: Boolean): M3xBackdropTheme {
    val glass = BackdropPresets.liquidGlass()
    if (progressive) return glass
    return glass.copy(scrollEdge = glass.scrollEdge.copy(ramp = BackdropRamp(from = 1f)))
}
