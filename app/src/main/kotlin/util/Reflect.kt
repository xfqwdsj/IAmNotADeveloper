package top.ltfan.notdeveloper.util

import android.annotation.SuppressLint
import android.app.Application
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * Reflection helpers used by the system-server side of the module, replacing the legacy
 * `XposedHelpers` API.
 */
object Reflect {
    fun findClass(name: String, classLoader: ClassLoader): Class<*> =
        Class.forName(name, false, classLoader)

    @SuppressLint("PrivateApi")
    fun currentApplication(): Application =
        Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null)
            as Application

    fun callMethod(obj: Any, name: String, vararg args: Any?): Any? {
        val call =
            bindMethod(obj, name, *args)
                ?: error("Method $name(${args.size} args) not found on ${obj.javaClass.name}")
        return call()
    }

    /** Resolves one signature without invoking it, so callers can fall back on lookup failure. */
    fun bindMethod(obj: Any, name: String, vararg args: Any?): (() -> Any?)? {
        val method =
            candidates(obj.javaClass, name)
                .firstOrNull { it.parameterCount == args.size && it.parameterTypes.matches(args) }
                ?.apply { isAccessible = true }
                ?: return null
        return { method.invoke(obj, *args) }
    }

    fun callStaticMethod(clazz: Class<*>, name: String, vararg args: Any?): Any? =
        lookupStatic(clazz, name, args).invoke(null, *args)

    fun newInstance(clazz: Class<*>, vararg args: Any?): Any =
        constructor(clazz, args).newInstance(*args)

    fun getObjectField(obj: Any, name: String): Any? = field(obj.javaClass, name).get(obj)

    fun setObjectField(obj: Any, name: String, value: Any?) =
        field(obj.javaClass, name).set(obj, value)

    private fun candidates(clazz: Class<*>, name: String): Sequence<Method> = sequence {
        var current: Class<*>? = clazz
        while (current != null && current != Any::class.java) {
            current.declaredMethods.filter { it.name == name }.forEach { yield(it) }
            current = current.superclass
        }
        yieldAll(clazz.methods.filter { it.name == name })
    }

    private fun lookupStatic(clazz: Class<*>, name: String, args: Array<out Any?>): Method =
        candidates(clazz, name)
            .filter { Modifier.isStatic(it.modifiers) && it.parameterCount == args.size }
            .firstOrNull { method -> method.parameterTypes.matches(args) }
            ?.apply { isAccessible = true }
            ?: error("Static method $name(${args.size} args) not found on ${clazz.name}")

    private fun constructor(clazz: Class<*>, args: Array<out Any?>) =
        clazz.constructors
            .filter { it.parameterCount == args.size }
            .firstOrNull { ctor -> ctor.parameterTypes.matches(args) }
            ?.apply { isAccessible = true }
            ?: error("Constructor(${args.size} args) not found on ${clazz.name}")

    private fun field(clazz: Class<*>, name: String): Field {
        var current: Class<*>? = clazz
        while (current != null) {
            current.declaredFields
                .firstOrNull { it.name == name }
                ?.let {
                    return it.apply { isAccessible = true }
                }
            current = current.superclass
        }
        error("Field $name not found on ${clazz.name}")
    }

    private fun Array<Class<*>>.matches(args: Array<out Any?>): Boolean = indices.all { index ->
        val type = this[index]
        val arg = args[index]
        if (arg == null) !type.isPrimitive else type.isInstance(arg) || type.boxed() == arg.javaClass
    }

    private fun Class<*>.boxed(): Class<*> =
        when (this) {
            Boolean::class.javaPrimitiveType -> Boolean::class.javaObjectType
            Byte::class.javaPrimitiveType -> Byte::class.javaObjectType
            Char::class.javaPrimitiveType -> Char::class.javaObjectType
            Short::class.javaPrimitiveType -> Short::class.javaObjectType
            Int::class.javaPrimitiveType -> Int::class.javaObjectType
            Long::class.javaPrimitiveType -> Long::class.javaObjectType
            Float::class.javaPrimitiveType -> Float::class.javaObjectType
            Double::class.javaPrimitiveType -> Double::class.javaObjectType
            else -> this
        }
}
