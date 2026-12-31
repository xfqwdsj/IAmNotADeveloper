package top.ltfan.notdeveloper.xposed

import top.ltfan.notdeveloper.ModuleService

/**
 * Whether the module is activated in the framework, which signals this by connecting to the module
 * app through the module service.
 */
val statusIsModuleActivated
    get() = ModuleService.isActivated
