package com.guchidevstudio.hydra.bridge

import java.lang.reflect.Modifier
import java.util.IdentityHashMap

/**
 * Serializador JSON por reflexión para los modelos de Hydra (data classes
 * y sealed classes de Kotlin, sin @Serializable). Cada objeto lleva "type"
 * con el nombre simple de su clase para distinguir variantes de una sealed.
 * Sin R8 en el puente: los nombres de campo son los nombres Kotlin reales.
 */
internal object Json {
    private const val MAX_DEPTH = 24
    private val fieldCache = HashMap<Class<*>, List<java.lang.reflect.Field>>()

    fun encode(value: Any?): String = StringBuilder(4096).also { write(it, value, 0, IdentityHashMap()) }.toString()

    private fun fieldsOf(type: Class<*>): List<java.lang.reflect.Field> = synchronized(fieldCache) {
        fieldCache.getOrPut(type) {
            generateSequence<Class<*>>(type) { it.superclass }
                .takeWhile { it != Any::class.java }
                .toList().asReversed()
                .flatMap { it.declaredFields.asList() }
                .filter {
                    !Modifier.isStatic(it.modifiers) && !Modifier.isTransient(it.modifiers) &&
                        !it.isSynthetic && '$' !in it.name
                }
                .onEach { it.isAccessible = true }
        }
    }

    private fun write(sb: StringBuilder, v: Any?, depth: Int, seen: IdentityHashMap<Any, Unit>) {
        when (v) {
            null, Unit -> sb.append("null")
            is String -> str(sb, v)
            is Char -> str(sb, v.toString())
            is Boolean -> sb.append(v)
            is Double -> if (v.isFinite()) sb.append(v) else sb.append("null")
            is Float -> if (v.isFinite()) sb.append(v) else sb.append("null")
            is Number -> sb.append(v)
            is Enum<*> -> str(sb, v.name)
            is Map<*, *> -> obj(sb, depth, seen, v) {
                var first = true
                for ((k, value) in v) {
                    if (!first) sb.append(','); first = false
                    str(sb, k.toString()); sb.append(':'); write(sb, value, depth + 1, seen)
                }
            }
            is Iterable<*> -> arr(sb, depth, seen, v, v.iterator())
            is Array<*> -> arr(sb, depth, seen, v, v.iterator())
            is IntArray -> arr(sb, depth, seen, v, v.iterator())
            is LongArray -> arr(sb, depth, seen, v, v.iterator())
            is FloatArray -> arr(sb, depth, seen, v, v.iterator())
            is DoubleArray -> arr(sb, depth, seen, v, v.iterator())
            is BooleanArray -> arr(sb, depth, seen, v, v.iterator())
            is ByteArray -> str(sb, android.util.Base64.encodeToString(v, android.util.Base64.NO_WRAP))
            is CharSequence, is java.io.File, is java.net.URI, is java.net.URL, is android.net.Uri -> str(sb, v.toString())
            is Lazy<*> -> write(sb, v.value, depth, seen)
            is Throwable -> str(sb, v.message ?: v.javaClass.simpleName)
            else -> {
                val type = v.javaClass
                if (type.name.startsWith("java.") || (type.name.startsWith("kotlin.") && type.name != "kotlin.Pair" && type.name != "kotlin.Triple")) {
                    str(sb, v.toString()); return
                }
                obj(sb, depth, seen, v) {
                    str(sb, "type"); sb.append(':'); str(sb, type.simpleName.ifEmpty { type.name.substringAfterLast('.') })
                    for (f in fieldsOf(type)) {
                        sb.append(','); str(sb, f.name); sb.append(':')
                        write(sb, runCatching { f.get(v) }.getOrNull(), depth + 1, seen)
                    }
                }
            }
        }
    }

    private inline fun obj(sb: StringBuilder, depth: Int, seen: IdentityHashMap<Any, Unit>, v: Any, body: () -> Unit) {
        if (depth > MAX_DEPTH || seen.containsKey(v)) { sb.append("null"); return }
        seen[v] = Unit
        sb.append('{'); body(); sb.append('}')
        seen.remove(v)
    }

    private fun arr(sb: StringBuilder, depth: Int, seen: IdentityHashMap<Any, Unit>, v: Any, items: Iterator<*>) {
        if (depth > MAX_DEPTH || seen.containsKey(v)) { sb.append("null"); return }
        seen[v] = Unit
        sb.append('[')
        var first = true
        for (item in items) {
            if (!first) sb.append(','); first = false
            write(sb, item, depth + 1, seen)
        }
        sb.append(']')
        seen.remove(v)
    }

    private fun str(sb: StringBuilder, s: String) {
        sb.append('"')
        for (c in s) when (c) {
            '"' -> sb.append("\\\"")
            '\\' -> sb.append("\\\\")
            '\n' -> sb.append("\\n")
            '\r' -> sb.append("\\r")
            '\t' -> sb.append("\\t")
            '\b' -> sb.append("\\b")
            '\u000C' -> sb.append("\\f")
            else -> if (c < ' ' || c == ' ' || c == ' ') sb.append("\\u%04x".format(c.code)) else sb.append(c)
        }
        sb.append('"')
    }
}
