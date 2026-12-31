package top.ltfan.notdeveloper.configuration

/**
 * Effective Java Settings policy; the database implements the same precedence in a single query.
 */
object ConfigurationPolicy {
    fun resolve(global: Boolean, override: Boolean?, forceGlobal: Boolean): Boolean =
        if (forceGlobal) global else override ?: global
}
